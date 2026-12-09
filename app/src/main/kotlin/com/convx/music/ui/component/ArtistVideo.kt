package com.convx.music.ui.component

import android.view.TextureView
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.convx.music.ui.player.CanvasDecoderArbitrator
import com.convx.music.ui.player.CanvasDecoderPriority
import com.convx.music.ui.player.SharedCanvasHttpClient
import java.util.Locale

@Composable
fun ArtistVideo(
    videoUrl: String,
    modifier: Modifier = Modifier,
    priority: CanvasDecoderPriority = CanvasDecoderPriority.FOREGROUND_SCREEN,
    onClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var inForeground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> inForeground = true
                Lifecycle.Event.ON_STOP -> inForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isVideoReady by remember(videoUrl) { mutableStateOf(false) }

    val pausedByOverlay = LocalHomeVideoBackgroundPaused.current
    val decoderOwnerId = remember { CanvasDecoderArbitrator.nextOwnerId() }
    val activeDecoderOwnerId by CanvasDecoderArbitrator.activeOwnerId.collectAsState()
    val wantsPlayback = inForeground && !pausedByOverlay && videoUrl.isNotBlank()
    DisposableEffect(decoderOwnerId, priority, wantsPlayback) {
        if (wantsPlayback) {
            CanvasDecoderArbitrator.acquire(decoderOwnerId, priority)
        } else {
            CanvasDecoderArbitrator.release(decoderOwnerId)
        }
        onDispose {
            CanvasDecoderArbitrator.release(decoderOwnerId)
        }
    }
    val hasLease = wantsPlayback && activeDecoderOwnerId == decoderOwnerId
    val currentHasLease by rememberUpdatedState(hasLease)

    val okHttpClient = remember { SharedCanvasHttpClient.get() }
    val mediaSourceFactory =
        remember(okHttpClient) {
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(
                    context,
                    OkHttpDataSource.Factory(okHttpClient),
                ),
            )
        }
    val exoPlayer =
        remember(videoUrl) {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .build()
                .apply {
                    trackSelectionParameters = trackSelectionParameters
                        .buildUpon()
                        .setMaxVideoFrameRate(30)
                        .setMaxVideoBitrate(2_500_000)
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .build()
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build(),
                        false,
                    )
                    volume = 0f
                    repeatMode = Player.REPEAT_MODE_ONE
                    playWhenReady = false
                }
        }

    DisposableEffect(exoPlayer, videoUrl) {
        val listener =
            object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    if (currentHasLease) {
                        isVideoReady = true
                    }
                }
            }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(videoUrl, exoPlayer, hasLease) {
        if (!hasLease) {
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            isVideoReady = false
            return@LaunchedEffect
        }
        val normalized = videoUrl.trim()
        if (normalized.isBlank()) {
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            isVideoReady = false
            return@LaunchedEffect
        }
        val mimeType =
            when {
                normalized.lowercase(Locale.ROOT).contains("m3u8") -> MimeTypes.APPLICATION_M3U8
                normalized.lowercase(Locale.ROOT).contains("mp4") -> MimeTypes.VIDEO_MP4
                else -> MimeTypes.APPLICATION_M3U8
            }

        val mediaItem =
            MediaItem.Builder()
                .setUri(normalized)
                .setMimeType(mimeType)
                .build()

        exoPlayer.stop()
        isVideoReady = false
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(exoPlayer) {
        textureViewRef?.let { tv ->
            exoPlayer.setVideoTextureView(tv)
            tv.tag = exoPlayer
        }
        onDispose {
            textureViewRef?.let { tv ->
                if (tv.tag === exoPlayer) {
                    exoPlayer.clearVideoTextureView(tv)
                    tv.tag = null
                }
            }
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (isVideoReady) 1f else 0f,
        animationSpec = tween(durationMillis = 400),
        label = "videoAlpha"
    )

    Box(modifier = modifier) {
        AndroidView(
            factory = { viewContext ->
                AspectRatioFrameLayout(viewContext).apply {
                    layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM

                    val textureView = TextureView(viewContext).apply {
                        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
                    }
                    addView(textureView)
                    textureViewRef = textureView
                    exoPlayer.setVideoTextureView(textureView)
                    textureView.tag = exoPlayer
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                }
            },
            update = { view ->
                val tv = (view.getChildAt(0) as? TextureView) ?: return@AndroidView
                if (textureViewRef !== tv) {
                    textureViewRef = tv
                }
                if (tv.tag !== exoPlayer) {
                    exoPlayer.setVideoTextureView(tv)
                    tv.tag = exoPlayer
                }
            },
            onRelease = { view ->
                val tv = view.getChildAt(0) as? TextureView
                if (tv != null) {
                    if (tv.tag === exoPlayer) {
                        runCatching { exoPlayer.clearVideoTextureView(tv) }
                    }
                    tv.tag = null
                    if (textureViewRef === tv) {
                        textureViewRef = null
                    }
                }
            },
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = videoAlpha },
        )
    }
}
