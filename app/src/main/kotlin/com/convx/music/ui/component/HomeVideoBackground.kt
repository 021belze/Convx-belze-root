/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import java.io.File
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.convx.music.ui.player.CanvasDecoderArbitrator
import com.convx.music.ui.player.CanvasDecoderPriority

/**
 * Looping, muted, no-controls video loop for the Home background — the video
 * counterpart to [HomeImageBackground]. Renders through a [TextureView] (not
 * PlayerView/SurfaceView): a TextureView is a normal View Compose can apply
 * [Modifier.blur] and alpha to correctly, same reasoning as the player's own
 * [com.convx.music.ui.player.BackgroundVideoView].
 *
 * Local file only — the background video is copied into app storage the same
 * way the image is (see HomeBackgroundControls), so this needs none of the
 * streaming cache/track-selector machinery the player's canvas video does.
 */
val LocalHomeVideoBackgroundPaused = staticCompositionLocalOf { false }

@Composable
fun BoxScope.HomeVideoBackground(
    path: String,
    blur: Float,
    dim: Float,
    withGradient: Boolean = false,
    priority: CanvasDecoderPriority = CanvasDecoderPriority.HOME_BACKGROUND,
) {
    if (path.isBlank() || !remember(path) { File(path).exists() }) return

    val context = LocalContext.current
    var isReady by remember(path) { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var inForeground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> inForeground = true
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_PAUSE -> inForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val trackSelector = remember {
        DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setMaxVideoSize(1920, 1920)
                .setMaxVideoFrameRate(30)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
        }
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setTargetBufferBytes(2 * 1024 * 1024)
                    .build()
            )
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    false,
                )
                repeatMode = Player.REPEAT_MODE_ONE
                volume = 0f
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                playWhenReady = false
            }
    }

    val aspectRatioFrameLayout = remember {
        AspectRatioFrameLayout(context).apply {
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isEnabled = false
            isClickable = false
            isFocusable = false
        }
    }

    val videoPaused = LocalHomeVideoBackgroundPaused.current
    val decoderOwnerId = remember { CanvasDecoderArbitrator.nextOwnerId() }
    val activeDecoderOwnerId by CanvasDecoderArbitrator.activeOwnerId.collectAsState()
    val wantsPlayback = inForeground && !videoPaused && path.isNotBlank()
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

    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    aspectRatioFrameLayout.setAspectRatio(videoSize.width.toFloat() / videoSize.height)
                }
            }

            override fun onRenderedFirstFrame() {
                if (currentHasLease) {
                    isReady = true
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!currentHasLease) return
                isReady = false
            }
        }
        exoPlayer.addListener(listener)
        textureViewRef?.let { tv ->
            exoPlayer.setVideoTextureView(tv)
            tv.tag = exoPlayer
        }
        onDispose {
            CanvasDecoderArbitrator.release(decoderOwnerId)
            exoPlayer.removeListener(listener)
            textureViewRef?.let { tv ->
                if (tv.tag === exoPlayer) {
                    runCatching { exoPlayer.clearVideoTextureView(tv) }
                    tv.tag = null
                }
            }
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    // Only keep a hardware video decoder prepared while this screen is actually in the foreground
    // and holds the single-slot decoder lease; covered or preempted screens release their codec immediately.
    LaunchedEffect(path, hasLease) {
        if (!hasLease) {
            isReady = false
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
            return@LaunchedEffect
        }
        val file = File(path)
        if (!file.exists()) {
            isReady = false
            exoPlayer.stop()
            return@LaunchedEffect
        }
        isReady = false
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    val alpha by animateFloatAsState(targetValue = if (isReady) 1f else 0f, animationSpec = tween(600), label = "homeVideoAlpha")

    AndroidView(
        factory = { ctx ->
            aspectRatioFrameLayout.apply {
                if (childCount == 0) {
                    val tv = TextureView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        isEnabled = false
                        isClickable = false
                        isFocusable = false
                    }
                    addView(tv)
                    textureViewRef = tv
                    exoPlayer.setVideoTextureView(tv)
                    tv.tag = exoPlayer
                }
            }
        },
        update = { view ->
            val tv = view.getChildAt(0) as? TextureView ?: return@AndroidView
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
            .graphicsLayer { this.alpha = alpha }
            .blur(blur.dp),
    )
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = dim)),
    )
    if (withGradient) {
        val primary = MaterialTheme.colorScheme.primary
        val isDarkTheme = MaterialTheme.colorScheme.background.luminance() <= 0.5f
        val bottomBrush = remember(primary, isDarkTheme) {
            Brush.verticalGradient(
                0.55f to Color.Transparent,
                1f to primary.copy(alpha = if (isDarkTheme) 0.55f else 0.14f),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(bottomBrush),
        )
    }
}
