/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.wrapped

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.convx.music.R
import com.convx.music.constants.AudioQuality
import com.convx.music.utils.YTPlayerUtils
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.music.innertube.models.YouTubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class WrappedAudioService(
    private val context: Context,
) {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setUserAgent(YouTubeClient.USER_AGENT_WEB)
    private var player: ExoPlayer? = null
    private var playbackJob: Job? = null

    private val hasBundledThemeAudio: Boolean by lazy {
        runCatching {
            context.resources.openRawResourceFd(R.raw.wrapped_theme)?.use { it.length > 0L } ?: false
        }.getOrDefault(false)
    }

    private val _isMuted = MutableStateFlow(true)
    val isMuted = _isMuted.asStateFlow()

    private fun initPlayer() {
        if (player == null) {
            val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
            player = ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        true,
                    )
                    volume = if (_isMuted.value) 0f else 1f
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            Timber.tag("WrappedAudioService").e(error, "Player error")
                            playbackJob?.cancel()
                        }
                    })
                }
        }
    }

    fun toggleMute() {
        _isMuted.value = !_isMuted.value
        player?.volume = if (_isMuted.value) 0f else 1f
    }

    suspend fun prepareTrack(songId: String?): Boolean {
        initPlayer()
        val resolved = resolveSongUri(songId)
        val songUri = resolved?.first
        if (songUri == null) {
            withContext(Dispatchers.Main) {
                player?.stop()
                player?.clearMediaItems()
            }
            return false
        }
        val ua = resolved.second
        if (!ua.isNullOrBlank()) {
            httpDataSourceFactory.setUserAgent(ua)
            if (ua.contains("Mozilla", ignoreCase = true)) {
                httpDataSourceFactory.setDefaultRequestProperties(
                    mapOf(
                        "Origin" to YouTubeClient.ORIGIN_YOUTUBE_MUSIC,
                        "Referer" to YouTubeClient.REFERER_YOUTUBE_MUSIC,
                    )
                )
            } else {
                httpDataSourceFactory.setDefaultRequestProperties(emptyMap())
            }
        }
        withContext(Dispatchers.Main) {
            val mediaItem = MediaItem.Builder()
                .setUri(songUri)
                .setMediaId(songId ?: "fallback")
                .build()
            player?.setMediaItem(mediaItem)
            player?.prepare()
        }
        return true
    }

    fun playTrack(songId: String?) {
        if (songId != null && player?.currentMediaItem?.mediaId == songId) {
            Timber.tag("WrappedAudioService").d("Track $songId is already loaded or playing.")
            if (player?.isPlaying == false) player?.play()
            return
        }
        playbackJob?.cancel()

        playbackJob = scope.launch {
            try {
                val prepared = prepareTrack(songId)
                if (!prepared) return@launch
                withContext(Dispatchers.Main) {
                    if (songId != null && songId != "2-p9DM2Xvsc") {
                        player?.seekTo(30_000)
                    } else {
                        player?.seekTo(0)
                    }
                    player?.play()
                    player?.volume = if (_isMuted.value) 0f else 1f
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("WrappedAudioService").e(e, "Error during playback preparation")
            }
        }
    }

    private suspend fun resolveSongUri(songId: String?): Pair<Uri, String?>? {
        val fallbackUri = if (hasBundledThemeAudio) {
            "android.resource://${context.packageName}/${R.raw.wrapped_theme}".toUri()
        } else {
            null
        }
        if (songId == null) {
            Timber.tag("WrappedAudio").i("No song ID provided; bundled fallback available=${fallbackUri != null}")
            return fallbackUri?.let { it to null }
        }

        return try {
            val playbackData = withContext(Dispatchers.IO) {
                val audioQuality = runCatching {
                    context.dataStore.get(com.convx.music.constants.AudioQualityKey)?.let {
                        AudioQuality.valueOf(it)
                    } ?: AudioQuality.AUTO
                }.getOrDefault(AudioQuality.AUTO)
                YTPlayerUtils.playerResponseForPlayback(
                    videoId = songId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                ).getOrNull()
            }
            val streamUrl = playbackData?.streamUrl
            if (streamUrl.isNullOrBlank()) {
                Timber.tag("WrappedAudio").w("Resolved URL for $songId is null or blank.")
                fallbackUri?.let { it to null }
            } else {
                streamUrl.toUri() to playbackData.clientUserAgent
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("WrappedAudio").e(e, "Failed to resolve URL for $songId.")
            fallbackUri?.let { it to null }
        }
    }

    fun pause() {
        player?.pause()
    }

    fun resume() {
        player?.play()
    }

    fun release() {
        playbackJob?.cancel()
        scope.cancel()
        player?.release()
        player = null
        Timber.tag("WrappedAudioService").d("Player released.")
    }
}
