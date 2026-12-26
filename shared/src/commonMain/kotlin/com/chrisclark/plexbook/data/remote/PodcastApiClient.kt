package com.chrisclark.plexbook.data.remote

import com.chrisclark.plexbook.data.parser.ParsedPodcastFeed
import com.chrisclark.plexbook.data.parser.PodcastChapterParser
import com.chrisclark.plexbook.data.parser.PodcastFeedParser
import com.chrisclark.plexbook.domain.model.ParsedChapter
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

object PodcastAuthHeader {
    /**
     * Builds an RFC 7617 HTTP Basic Authorization header value when credentials are supplied,
     * or returns null when both username and password are blank.
     */
    @OptIn(ExperimentalEncodingApi::class)
    fun buildBasicHeader(username: String?, password: String?): String? {
        val user = username?.trim().orEmpty()
        val pass = password.orEmpty()
        if (user.isEmpty() && pass.isEmpty()) return null
        val raw = "$user:$pass".encodeToByteArray()
        return "Basic ${Base64.encode(raw)}"
    }

    fun normalizeFeedUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
    }
}

class PodcastApiClient(
    private val httpClient: HttpClient
) {
    suspend fun fetchFeed(
        feedUrl: String,
        username: String? = null,
        password: String? = null
    ): ParsedPodcastFeed {
        val normalizedUrl = PodcastAuthHeader.normalizeFeedUrl(feedUrl)
        require(normalizedUrl.isNotBlank()) { "Please enter an RSS feed URL" }

        val authHeader = PodcastAuthHeader.buildBasicHeader(username, password)
        val response = httpClient.get(normalizedUrl) {
            timeout {
                requestTimeoutMillis = 25_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 25_000
            }
            header(HttpHeaders.Accept, "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            header(HttpHeaders.UserAgent, "PlexBook/2.4.0")
            if (authHeader != null) {
                header(HttpHeaders.Authorization, authHeader)
            }
        }

        if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
            throw IllegalStateException(
                "Authentication failed (${response.status.value}). Please verify your RSS username and password."
            )
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Failed to fetch RSS feed (HTTP ${response.status.value})")
        }

        val xml = response.bodyAsText()
        return withContext(Dispatchers.Default) {
            PodcastFeedParser.parse(xml)
        }
    }

    /**
     * Fetches and parses a Podcasting 2.0 JSON Chapters file (`application/json+chapters`).
     * Retries once without Basic Auth if an authenticated feed points to a public/signed CDN URL.
     */
    suspend fun fetchChaptersJson(
        chaptersUrl: String,
        username: String? = null,
        password: String? = null
    ): List<ParsedChapter> {
        val normalizedUrl = PodcastAuthHeader.normalizeFeedUrl(chaptersUrl)
        if (normalizedUrl.isBlank()) return emptyList()

        val authHeader = PodcastAuthHeader.buildBasicHeader(username, password)
        val bodyText = runCatching {
            suspend fun request(includeAuth: Boolean): Pair<HttpStatusCode, String> {
                val resp = httpClient.get(normalizedUrl) {
                    timeout {
                        requestTimeoutMillis = 15_000
                        connectTimeoutMillis = 10_000
                        socketTimeoutMillis = 15_000
                    }
                    header(HttpHeaders.Accept, "application/json+chapters, application/json, */*")
                    header(HttpHeaders.UserAgent, "PlexBook/2.4.0")
                    if (includeAuth && authHeader != null) {
                        header(HttpHeaders.Authorization, authHeader)
                    }
                }
                return resp.status to if (resp.status.isSuccess()) resp.bodyAsText() else ""
            }

            val first = request(includeAuth = authHeader != null)
            if (first.first.isSuccess()) {
                first.second
            } else if (authHeader != null &&
                (first.first == HttpStatusCode.BadRequest ||
                    first.first == HttpStatusCode.Unauthorized ||
                    first.first == HttpStatusCode.Forbidden)
            ) {
                val retry = request(includeAuth = false)
                if (retry.first.isSuccess()) retry.second else ""
            } else {
                ""
            }
        }.getOrDefault("")

        if (bodyText.isBlank()) return emptyList()
        return withContext(Dispatchers.Default) {
            PodcastChapterParser.parsePodcasting20Json(bodyText)
        }
    }

    /**
     * Fetches a byte range from a remote podcast media URL for parsing embedded MP4 or ID3v2 chapters.
     * Returns `Pair(bytes, totalLengthOrNull)` on success, or `null` if range requests fail.
     */
    suspend fun fetchRangeBytes(
        url: String,
        startByte: Long,
        endByte: Long,
        username: String? = null,
        password: String? = null
    ): Pair<ByteArray, Long?>? {
        val normalizedUrl = PodcastAuthHeader.normalizeFeedUrl(url)
        if (normalizedUrl.isBlank() || endByte < startByte) return null

        val authHeader = PodcastAuthHeader.buildBasicHeader(username, password)
        return runCatching {
            suspend fun request(includeAuth: Boolean): Pair<HttpStatusCode, Pair<ByteArray, Long?>?> {
                val resp = httpClient.get(normalizedUrl) {
                    timeout {
                        requestTimeoutMillis = 15_000
                        connectTimeoutMillis = 10_000
                        socketTimeoutMillis = 15_000
                    }
                    header(HttpHeaders.Range, "bytes=$startByte-$endByte")
                    header(HttpHeaders.UserAgent, "PlexBook/2.4.0")
                    if (includeAuth && authHeader != null) {
                        header(HttpHeaders.Authorization, authHeader)
                    }
                }
                if (!resp.status.isSuccess() && resp.status != HttpStatusCode.PartialContent) {
                    return resp.status to null
                }
                val contentRange = resp.headers[HttpHeaders.ContentRange]
                val totalSize = contentRange?.substringAfterLast('/')?.trim()?.toLongOrNull()
                    ?: resp.headers[HttpHeaders.ContentLength]?.trim()?.toLongOrNull()
                return resp.status to (resp.bodyAsBytes() to totalSize)
            }

            val first = request(includeAuth = authHeader != null)
            if (first.second != null) {
                first.second
            } else if (authHeader != null &&
                (first.first == HttpStatusCode.BadRequest ||
                    first.first == HttpStatusCode.Unauthorized ||
                    first.first == HttpStatusCode.Forbidden)
            ) {
                request(includeAuth = false).second
            } else {
                null
            }
        }.getOrNull()
    }
}
