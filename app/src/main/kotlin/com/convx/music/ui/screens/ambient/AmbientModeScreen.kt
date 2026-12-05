/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.ambient

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.ui.component.LocalAppBackdrop
import com.convx.music.ui.component.backdrop.backdrops.layerBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.player.InlineLyricsView
import kotlin.math.abs

@Composable
fun AmbientModeScreen(navController: NavController) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        val window = activity?.window
        var windowInsetsController: WindowInsetsControllerCompat? = null
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            windowInsetsController = WindowInsetsControllerCompat(window, window.decorView)
            windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            activity?.requestedOrientation = originalOrientation
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                windowInsetsController?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler {
        navController.popBackStack()
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    val volumeStepPx = remember(density) { with(density) { 48.dp.toPx() } }
    val axisLockSlopPx = remember(density) { with(density) { 16.dp.toPx() } }
    val horizontalSkipPx = remember(density) { with(density) { 72.dp.toPx() } }
    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
    }
    val castHandler = remember(playerConnection) {
        runCatching { playerConnection.service.castConnectionHandler }.getOrNull()
    }
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castVolume by castHandler?.castVolume?.collectAsState() ?: remember { mutableFloatStateOf(1f) }
    val currentIsCasting by rememberUpdatedState(isCasting)
    val currentCastVolume by rememberUpdatedState(castVolume)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(castHandler) {
                var totalX = 0f
                var totalY = 0f
                var volumeAccumY = 0f
                var lockedAxis = 0 // 0 = none, 1 = horizontal, 2 = vertical
                var dragCastVolume = 1f
                fun resetGesture() {
                    totalX = 0f
                    totalY = 0f
                    volumeAccumY = 0f
                    lockedAxis = 0
                    dragCastVolume = currentCastVolume
                }
                detectDragGestures(
                    onDragStart = { resetGesture() },
                    onDragCancel = { resetGesture() },
                    onDragEnd = {
                        if (lockedAxis == 1 && abs(totalX) > horizontalSkipPx) {
                            if (totalX > 0) {
                                playerConnection.seekToPrevious()
                            } else {
                                playerConnection.seekToNext()
                            }
                        }
                        resetGesture()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalX += dragAmount.x
                        totalY += dragAmount.y

                        if (lockedAxis == 0 && (abs(totalX) > axisLockSlopPx || abs(totalY) > axisLockSlopPx)) {
                            lockedAxis = if (abs(totalX) > abs(totalY)) 1 else 2
                            if (lockedAxis == 2) {
                                dragCastVolume = currentCastVolume
                            }
                        }

                        if (lockedAxis == 2) {
                            volumeAccumY += dragAmount.y
                            while (abs(volumeAccumY) >= volumeStepPx) {
                                if (currentIsCasting && castHandler != null) {
                                    if (volumeAccumY < 0f) {
                                        dragCastVolume = (dragCastVolume + 0.05f).coerceIn(0f, 1f)
                                        castHandler.setVolume(dragCastVolume)
                                        volumeAccumY += volumeStepPx
                                    } else {
                                        dragCastVolume = (dragCastVolume - 0.05f).coerceIn(0f, 1f)
                                        castHandler.setVolume(dragCastVolume)
                                        volumeAccumY -= volumeStepPx
                                    }
                                } else {
                                    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    if (volumeAccumY < 0f) {
                                        if (currentVolume < maxVolume) {
                                            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                                        }
                                        volumeAccumY += volumeStepPx
                                    } else {
                                        if (currentVolume > 0) {
                                            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                                        }
                                        volumeAccumY -= volumeStepPx
                                    }
                                }
                            }
                        }
                    }
                )
            }
    ) {
        val ambientBackdrop = rememberLayerBackdrop()
        AmbientGlowBackground(
            mediaMetadata = mediaMetadata,
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(ambientBackdrop)
        )
        CompositionLocalProvider(LocalAppBackdrop provides ambientBackdrop) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Side: Album Art
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = mediaMetadata?.thumbnailUrl,
                        contentDescription = "Album Art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxHeight(0.85f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        playerConnection.togglePlayPause()
                                    }
                                )
                            }
                    )
                }

                // Right Side: Lyrics
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 16.dp, end = 32.dp, top = 32.dp, bottom = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    InlineLyricsView(
                        mediaMetadata = mediaMetadata,
                        showLyrics = true,
                        sliderPositionProvider = { null },
                        showProviderAndMenu = false,
                    )
                }
            }

            // Back Button Overlay
            IconButton(
                onClick = { navController.popBackStack() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .safeDrawingPadding()
                    .padding(16.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
        }
    }
}
