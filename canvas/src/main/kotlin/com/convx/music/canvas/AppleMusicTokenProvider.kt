package com.convx.music.canvas

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Shared live JWT provider for unauthenticated Apple Music AMP API catalog reads.
 * Scrapes the current WebPlayKid JWT from music.apple.com's frontend bundle and
 * caches it until shortly before expiry (or refreshes immediately on HTTP 401).
 */
object AppleMusicTokenProvider {

    // Seed / last-resort fallback token; refreshed automatically before expiry or on 401.
    private const val FALLBACK_TOKEN =
        "eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IldlYlBsYXlLaWQifQ" +
        ".eyJpc3MiOiJBTVBXZWJQbGF5IiwiaWF0IjoxNzc0NDU2MzgyLCJleHAiOjE3ODE3" +
        "MTM5ODIsInJvb3RfaHR0cHNfb3JpZ2luIjpbImFwcGxlLmNvbSJdfQ" +
        ".4n8qYF4qa18sL1E0G9A3qX35cD8wQ-IJcS9Bh8ZT8JV_yLBtVq46B-9-2ZS3EvWHuw3yK9BYFYAhAdTaDm38vQ"

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val tokenClient by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 25_000
                socketTimeoutMillis = 25_000
            }
            install(ContentEncoding) {
                gzip()
                deflate()
            }
            expectSuccess = false
        }
    }

    private var cachedToken: String = FALLBACK_TOKEN
    private var cachedTokenExpEpochSec: Long = jwtExpEpochSeconds(FALLBACK_TOKEN) ?: 0L
    private val tokenMutex = Mutex()
    private val jwtPattern = Regex("eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}")

    private fun base64UrlDecode(segment: String): String {
        val padded = segment + "=".repeat((4 - segment.length % 4) % 4)
        return String(java.util.Base64.getUrlDecoder().decode(padded))
    }

    private fun jwtExpEpochSeconds(token: String): Long? = runCatching {
        val payload = token.split(".").getOrNull(1) ?: return null
        json.parseToJsonElement(base64UrlDecode(payload)).jsonObject["exp"]?.jsonPrimitive?.long
    }.getOrNull()

    private fun isWebPlayToken(token: String): Boolean = runCatching {
        val header = token.split(".").getOrNull(0) ?: return false
        base64UrlDecode(header).contains("WebPlayKid")
    }.getOrDefault(false)

    suspend fun getToken(forceRefresh: Boolean = false): String = tokenMutex.withLock {
        val nowSec = System.currentTimeMillis() / 1000
        if (!forceRefresh && cachedTokenExpEpochSec > nowSec + 3600) {
            return@withLock cachedToken
        }

        runCatching {
            val html = tokenClient.get("https://music.apple.com/us/browse") {
                header("User-Agent", USER_AGENT)
            }.bodyAsText()

            val bundlePath = Regex("<script[^>]+src=\"(/assets/index~[^\"]*\\.js)\"")
                .find(html)?.groupValues?.get(1)
                ?: Regex("<script[^>]+src=\"(/assets/index-[^\"]*\\.js)\"")
                    .find(html)?.groupValues?.get(1)

            if (bundlePath == null) {
                return@runCatching
            }

            val bundleJs = tokenClient.get("https://music.apple.com$bundlePath") {
                header("User-Agent", USER_AGENT)
            }.bodyAsText()

            val fresh = jwtPattern.findAll(bundleJs).map { it.value }.firstOrNull { isWebPlayToken(it) }
            val freshExp = fresh?.let { jwtExpEpochSeconds(it) }

            if (fresh != null && freshExp != null && freshExp > nowSec) {
                cachedToken = fresh
                cachedTokenExpEpochSec = freshExp
            }
        }.onFailure {
            if (it is CancellationException) throw it
        }

        cachedToken
    }

    suspend fun authorizedGet(
        client: HttpClient,
        url: String,
        block: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        suspend fun attempt(token: String): HttpResponse = client.get(url) {
            header("Authorization", "Bearer $token")
            header("Origin", "https://music.apple.com")
            header("Referer", "https://music.apple.com/")
            header("User-Agent", USER_AGENT)
            block()
        }

        val first = attempt(getToken())
        if (first.status != HttpStatusCode.Unauthorized) return first
        return attempt(getToken(forceRefresh = true))
    }
}
