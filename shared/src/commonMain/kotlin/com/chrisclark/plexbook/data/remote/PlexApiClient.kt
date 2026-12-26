package com.chrisclark.plexbook.data.remote

import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.domain.model.GitHubRelease
import com.chrisclark.plexbook.domain.model.PlexConnection
import com.chrisclark.plexbook.domain.model.PlexLibrarySection
import com.chrisclark.plexbook.domain.model.PlexPin
import com.chrisclark.plexbook.domain.model.PlexServer
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class ByteRangeResult(
    val bytes: ByteArray,
    val totalSize: Long?
)

class PlexApiClient(
    private val httpClient: HttpClient,
    private val preferencesRepository: PreferencesRepository
) {
    companion object {
        private const val PLEX_PRODUCT = "PlexBook"
        private const val PLEX_VERSION = "2.3.0"
        const val GITHUB_ISSUES_URL = "https://github.com/cclark31415/plexbook/issues"
        private const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/cclark31415/plexbook/releases/latest"
    }

    private suspend fun HttpRequestBuilder.applyPlexHeaders(token: String? = null) {
        val clientId = preferencesRepository.getOrCreateClientId()
        header(HttpHeaders.Accept, "application/json")
        header("X-Plex-Product", PLEX_PRODUCT)
        header("X-Plex-Version", PLEX_VERSION)
        header("X-Plex-Client-Identifier", clientId)
        header("X-Plex-Platform", platformName)
        if (!token.isNullOrBlank()) {
            header("X-Plex-Token", token)
        }
    }

    suspend fun createPin(): PlexPin {
        val response = httpClient.post("https://plex.tv/api/v2/pins?strong=true") {
            applyPlexHeaders()
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to create Plex PIN (${response.status.value})")
        }
        val dto: PlexPinDto = response.body()
        return PlexPin(id = dto.id, code = dto.code)
    }

    suspend fun buildAuthUrl(code: String): String {
        val clientId = preferencesRepository.getOrCreateClientId()
        val params = listOf(
            "clientID" to clientId,
            "code" to code,
            "context[device][product]" to PLEX_PRODUCT,
            "context[device][version]" to PLEX_VERSION,
            "context[device][platform]" to platformName
        ).joinToString("&") { (k, v) ->
            "${k.encodeURLParameter()}=${v.encodeURLParameter()}"
        }
        return "https://app.plex.tv/auth#?$params"
    }

    suspend fun checkPin(pinId: Long, code: String? = null): String? {
        val url = if (!code.isNullOrBlank()) {
            "https://plex.tv/api/v2/pins/$pinId?code=${code.encodeURLParameter()}"
        } else {
            "https://plex.tv/api/v2/pins/$pinId"
        }
        val response = httpClient.get(url) {
            applyPlexHeaders()
            timeout {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 8_000
                socketTimeoutMillis = 8_000
            }
        }
        if (!response.status.isSuccess()) return null
        val dto: PlexPinDto = response.body()
        return dto.authToken?.takeIf { it.isNotBlank() }
    }

    suspend fun getServers(token: String): List<PlexServer> {
        val response = httpClient.get("https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1") {
            applyPlexHeaders(token)
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to fetch Plex servers (${response.status.value})")
        }
        val resources: List<PlexResourceDto> = response.body()
        return resources
            .filter { it.provides.split(",").any { p -> p.trim() == "server" } }
            .map { res ->
                PlexServer(
                    name = res.name,
                    clientIdentifier = res.clientIdentifier,
                    accessToken = res.accessToken,
                    connections = res.connections.map { conn ->
                        PlexConnection(
                            uri = conn.uri.trimEnd('/'),
                            local = conn.local,
                            relay = conn.relay,
                            protocol = conn.protocol
                        )
                    }
                )
            }
    }

    /**
     * Probes candidate connections concurrently and picks the highest-priority reachable endpoint:
     * local direct -> remote HTTPS -> remote HTTP -> relay.
     */
    suspend fun resolveReachableServerUrl(server: PlexServer, token: String): String = coroutineScope {
        val sorted = server.connections
            .distinctBy { it.uri }
            .sortedWith(
                compareBy<PlexConnection> { it.relay }
                    .thenByDescending { it.local }
                    .thenByDescending { it.protocol.equals("https", ignoreCase = true) }
            )
        if (sorted.isEmpty()) {
            throw IllegalStateException("No connections available for server ${server.name}")
        }

        val probeResults = sorted.map { conn ->
            async {
                val reachable = runCatching {
                    val resp = httpClient.get("${conn.uri}/library/sections") {
                        applyPlexHeaders(token)
                        timeout {
                            connectTimeoutMillis = 3_500
                            requestTimeoutMillis = 4_500
                            socketTimeoutMillis = 4_500
                        }
                    }
                    resp.status.isSuccess()
                }.getOrDefault(false)
                conn to reachable
            }
        }.awaitAll()

        probeResults.firstOrNull { it.second }?.first?.uri
            ?: sorted.firstOrNull { !it.local && !it.relay }?.uri
            ?: sorted.first().uri
    }

    suspend fun getMusicLibraries(serverUrl: String, token: String): List<PlexLibrarySection> {
        val response = httpClient.get("${serverUrl.trimEnd('/')}/library/sections") {
            applyPlexHeaders(token)
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to fetch Plex libraries (${response.status.value})")
        }
        val body: PlexSectionsResponseDto = response.body()
        val allSections = body.mediaContainer.directory.map {
            PlexLibrarySection(key = it.key, title = it.title, type = it.type)
        }
        val musicSections = allSections.filter { it.type == "artist" }
        return musicSections.ifEmpty { allSections }
    }

    suspend fun getAudiobooks(serverUrl: String, sectionKey: String, token: String): List<PlexMetadataDto> {
        val response = httpClient.get("${serverUrl.trimEnd('/')}/library/sections/$sectionKey/all?type=9") {
            applyPlexHeaders(token)
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to fetch audiobooks (${response.status.value})")
        }
        val body: PlexMetadataResponseDto = response.body()
        return body.mediaContainer.metadata
    }

    suspend fun getAudioPlaylists(serverUrl: String, token: String): List<PlexMetadataDto> {
        val response = httpClient.get("${serverUrl.trimEnd('/')}/playlists?playlistType=audio") {
            applyPlexHeaders(token)
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to fetch playlists (${response.status.value})")
        }
        val body: PlexMetadataResponseDto = response.body()
        return body.mediaContainer.metadata.filter {
            it.playlistType.isNullOrBlank() || it.playlistType.equals("audio", ignoreCase = true)
        }
    }

    suspend fun getPlaylistItems(serverUrl: String, ratingKey: String, token: String): List<PlexMetadataDto> {
        val response = httpClient.get("${serverUrl.trimEnd('/')}/playlists/$ratingKey/items") {
            applyPlexHeaders(token)
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to fetch playlist items (${response.status.value})")
        }
        val body: PlexMetadataResponseDto = response.body()
        return body.mediaContainer.metadata
    }

    suspend fun getAlbumTracks(serverUrl: String, ratingKey: String, token: String): List<PlexMetadataDto> =
        coroutineScope {
            val cleanBase = serverUrl.trimEnd('/')
            val response = httpClient.get("$cleanBase/library/metadata/$ratingKey/children?includeChapters=1") {
                applyPlexHeaders(token)
            }
            if (!response.status.isSuccess()) {
                throw IllegalStateException("Failed to fetch tracks (${response.status.value})")
            }
            val body: PlexMetadataResponseDto = response.body()
            val tracks = body.mediaContainer.metadata
            tracks.map { track ->
                async {
                    if (track.chapters.isNotEmpty() || track.ratingKey.isBlank()) {
                        track
                    } else {
                        val fallbackChapters = runCatching {
                            getTrackChapters(cleanBase, track.ratingKey, token)
                        }.getOrDefault(emptyList())
                        if (fallbackChapters.isNotEmpty()) {
                            track.copy(chapters = fallbackChapters)
                        } else {
                            track
                        }
                    }
                }
            }.awaitAll()
        }

    private suspend fun getTrackChapters(
        serverUrl: String,
        trackRatingKey: String,
        token: String
    ): List<PlexChapterDto> {
        val response = httpClient.get("$serverUrl/library/metadata/$trackRatingKey?includeChapters=1") {
            applyPlexHeaders(token)
        }
        if (!response.status.isSuccess()) return emptyList()
        val body: PlexMetadataResponseDto = response.body()
        return body.mediaContainer.metadata.firstOrNull()?.chapters.orEmpty()
    }

    fun getStreamUrl(serverUrl: String, partKey: String, token: String): String {
        val base = serverUrl.trimEnd('/')
        val key = if (partKey.startsWith("/")) partKey else "/$partKey"
        return "$base$key?X-Plex-Token=${token.encodeURLParameter()}"
    }

    fun getThumbUrl(serverUrl: String, thumbPath: String?, token: String): String? {
        if (thumbPath.isNullOrBlank()) return null
        val base = serverUrl.trimEnd('/')
        val path = if (thumbPath.startsWith("/")) thumbPath else "/$thumbPath"
        return "$base$path?X-Plex-Token=${token.encodeURLParameter()}"
    }

    suspend fun fetchByteRange(url: String, startByte: Long, endByte: Long): ByteRangeResult? {
        return runCatching {
            val response = httpClient.get(url) {
                header(HttpHeaders.Range, "bytes=$startByte-$endByte")
                timeout {
                    connectTimeoutMillis = 8_000
                    requestTimeoutMillis = 15_000
                    socketTimeoutMillis = 15_000
                }
            }
            if (response.status != HttpStatusCode.OK && response.status != HttpStatusCode.PartialContent) {
                return@runCatching null
            }
            val contentRange = response.headers[HttpHeaders.ContentRange]
            val totalSize = contentRange
                ?.substringAfter("/", "")
                ?.toLongOrNull()
            ByteRangeResult(
                bytes = response.readRawBytes(),
                totalSize = totalSize
            )
        }.getOrNull()
    }

    suspend fun fetchLatestGitHubRelease(): GitHubRelease? {
        return runCatching {
            val response = httpClient.get(GITHUB_LATEST_RELEASE_URL) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "PlexBook-Android")
                timeout {
                    connectTimeoutMillis = 5_000
                    requestTimeoutMillis = 8_000
                }
            }
            if (!response.status.isSuccess()) return@runCatching null
            val dto: GitHubReleaseDto = response.body()
            if (dto.tagName.isBlank()) return@runCatching null
            GitHubRelease(
                tagName = dto.tagName,
                name = dto.name.ifBlank { dto.tagName },
                htmlUrl = dto.htmlUrl.ifBlank { "https://github.com/cclark31415/plexbook/releases" }
            )
        }.getOrNull()
    }
}
