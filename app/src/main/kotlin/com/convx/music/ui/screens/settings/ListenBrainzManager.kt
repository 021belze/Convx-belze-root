/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.settings

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

object ListenBrainzManager {
    private val logTag = "ListenBrainzManager"
    private val started = AtomicBoolean(false)
    private var scope: CoroutineScope? = null
    private var job: Job? = null
    private var lifecycleObserver: Any? = null
    private val httpClient = OkHttpClient()

    private val _lastSubmitTime = MutableStateFlow<Long?>(null)
    val lastSubmitTimeFlow = _lastSubmitTime.asStateFlow()

    suspend fun submitPlayingNow(context: Context, token: String, title: String, artistNames: String, releaseName: String, durationMs: Long, positionMs: Long): Boolean {
        if (token.isBlank()) return false
        if (title.isBlank()) return false
        return withContext(Dispatchers.IO) {
            try {
                val additionalInfo = JSONObject().apply {
                    put("duration_ms", durationMs)
                    put("position_ms", positionMs)
                    put("submission_client", "Convx Music")
                    put("submission_client_version", "1.5")
                }
                val trackMetadata = JSONObject().apply {
                    put("artist_name", artistNames)
                    put("track_name", title)
                    if (releaseName.isNotBlank()) {
                        put("release_name", releaseName)
                    }
                    put("additional_info", additionalInfo)
                }
                val payloadItem = JSONObject().apply {
                    put("track_metadata", trackMetadata)
                }
                val bodyJson = JSONObject().apply {
                    put("listen_type", "playing_now")
                    put("payload", JSONArray().put(payloadItem))
                }.toString()
                Timber.tag(logTag).d("submitPlayingNow JSON: %s", bodyJson)
                val mediaType = "application/json".toMediaType()
                val body = bodyJson.toRequestBody(mediaType)
                val request =
                    Request
                        .Builder()
                        .url("https://api.listenbrainz.org/1/submit-listens")
                        .post(body)
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Authorization", "Token $token")
                        .addHeader("User-Agent", "ConvxMusic/1.5")
                        .build()

                httpClient.newCall(request).execute().use { resp ->
                    val success = resp.isSuccessful
                    if (success) {
                        _lastSubmitTime.value = System.currentTimeMillis()
                        Timber.tag(logTag).d("playing_now submitted for %s", title)
                    } else {
                        val respBody =
                            try {
                                resp.body?.string() ?: ""
                            } catch (e: Exception) {
                                "<unable to read>"
                            }
                        Timber.tag(logTag).w("playing_now submit failed: %s - %s", resp.code, respBody)
                    }
                    success
                }
            } catch (ex: Exception) {
                Timber.tag(logTag).e(ex, "submitPlayingNow failed")
                false
            }
        }
    }

    suspend fun submitFinished(
        context: Context,
        token: String,
        title: String,
        artistNames: String,
        releaseName: String,
        durationMs: Long,
        startMs: Long,
        endMs: Long,
    ): Boolean {
        if (token.isBlank()) return false
        if (title.isBlank()) return false
        return withContext(Dispatchers.IO) {
            try {
                var listenedAtStart = (startMs / 1000L)
                val MIN_LISTEN_TS = 1033430400L
                if (listenedAtStart < MIN_LISTEN_TS) {
                    Timber.tag(logTag).w("listened_at %s looks too small, replacing with current epoch seconds", listenedAtStart)
                    listenedAtStart = System.currentTimeMillis() / 1000L
                }
                val additionalInfo = JSONObject().apply {
                    put("duration_ms", durationMs)
                    put("start_ms", startMs)
                    put("end_ms", endMs)
                    put("submission_client", "Convx Music")
                    put("submission_client_version", "1.5")
                }
                val trackMetadata = JSONObject().apply {
                    put("artist_name", artistNames)
                    put("track_name", title)
                    if (releaseName.isNotBlank()) {
                        put("release_name", releaseName)
                    }
                    put("additional_info", additionalInfo)
                }
                val payloadItem = JSONObject().apply {
                    put("listened_at", listenedAtStart)
                    put("track_metadata", trackMetadata)
                }
                val bodyJson = JSONObject().apply {
                    put("listen_type", "single")
                    put("payload", JSONArray().put(payloadItem))
                }.toString()
                Timber.tag(logTag).d("submitFinished JSON: %s", bodyJson)
                val mediaType = "application/json".toMediaType()
                val body = bodyJson.toRequestBody(mediaType)
                val request =
                    Request
                        .Builder()
                        .url("https://api.listenbrainz.org/1/submit-listens")
                        .post(body)
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Authorization", "Token $token")
                        .addHeader("User-Agent", "ConvxMusic/1.5")
                        .build()

                httpClient.newCall(request).execute().use { resp ->
                    val success = resp.isSuccessful
                    if (success) {
                        _lastSubmitTime.value = System.currentTimeMillis()
                        Timber.tag(logTag).d("finished listen submitted for %s", title)
                    } else {
                        val respBody =
                            try {
                                resp.body?.string() ?: ""
                            } catch (e: Exception) {
                                "<unable to read>"
                            }
                        Timber.tag(logTag).w("finished listen submit failed: %s - %s", resp.code, respBody)
                    }
                    success
                }
            } catch (ex: Exception) {
                Timber.tag(logTag).e(ex, "submitFinished failed")
                false
            }
        }
    }

    fun isRunning(): Boolean = started.get()
}
