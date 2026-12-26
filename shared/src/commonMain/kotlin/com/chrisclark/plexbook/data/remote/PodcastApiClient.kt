package com.chrisclark.plexbook.data.remote

import com.chrisclark.plexbook.data.parser.ParsedPodcastFeed
import com.chrisclark.plexbook.data.parser.PodcastFeedParser
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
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
}
