/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
// Apple Music player UI ported from vivizzz007/vivi-music (https://github.com/vivizzz007/vivi-music), GPL-3.0.

package com.convx.music.ui.player

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import androidx.media3.common.C
import com.convx.music.LocalPlayerConnection
import com.convx.music.constants.PlayerBackgroundStyle
import com.convx.music.constants.PlayerBackgroundStyleKey
import com.convx.music.constants.PlayerGradientStopsKey
import com.convx.music.constants.PlayerArtworkStyle
import com.convx.music.constants.PlayerArtworkStyleKey
import com.convx.music.constants.SliderStyle
import com.convx.music.constants.SliderStyleKey
import com.convx.music.constants.ShowPlayerThumbnailShadowKey
import com.convx.music.constants.PlayerThumbnailShadowElevationKey
import com.convx.music.constants.EnableGoogleCastKey
import com.convx.music.constants.HideVolumeBarKey
import com.convx.music.constants.ShowAudioQualityBadgeKey
import com.convx.music.constants.SwipeThumbnailKey
import com.convx.music.constants.HidePlayerThumbnailKey
import com.convx.music.constants.CompactPlayerInTabViewKey
import com.convx.music.constants.CompactPlayerMaxWidth
import com.convx.music.constants.CropAlbumArtKey
import com.convx.music.constants.ThumbnailCornerRadiusKey
import com.convx.music.models.MediaMetadata
import com.convx.music.ui.component.BottomSheetState
import com.convx.music.ui.component.PlayerSliderTrack
import com.convx.music.ui.component.WavySlider
import com.convx.music.ui.component.ScrollingWaveformSeekBar
import com.convx.music.ui.component.rememberPlaybackFraction
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.theme.PlayerSliderColors
import com.convx.music.ui.theme.decodeGradientStops
import com.convx.music.ui.theme.isGradientLight
import com.convx.music.utils.makeTimeString
import com.convx.music.utils.rememberEnumPreference
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToInt
import com.convx.music.extensions.togglePlayPause
import com.convx.music.ui.component.Lyrics
import com.convx.music.ui.component.rememberBottomSheetState
import com.convx.music.ui.component.expandedAnchor
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import com.convx.music.ui.component.LocalAppBackdrop
import com.convx.music.ui.component.LocalBottomSheetPageState
import com.convx.music.ui.component.LocalDialogDarkGlass
import com.convx.music.ui.component.LocalMenuState
import com.convx.music.ui.component.backdrop.backdrops.layerBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberCombinedBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.menu.AddToPlaylistDialog
import com.convx.music.ui.menu.ListenTogetherDialog
import com.convx.music.ui.menu.LyricsEditDialog
import com.convx.music.ui.menu.LyricsMenu
import com.convx.music.ui.menu.LyricsSearchDialogs
import com.convx.music.ui.menu.PlayerMenu
import com.convx.music.ui.menu.TempoPitchDialog
import com.convx.music.ui.utils.ShowMediaInfo
import com.convx.music.ui.utils.ShowOffsetDialog
import com.convx.music.ui.utils.FluidMotion
import com.convx.music.ui.utils.fullResArtworkDiskCacheKey
import com.convx.music.ui.utils.resize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size as CoilSize
import com.convx.music.extensions.SwipeGesture
import com.convx.music.vivimusic.AudioDeviceBottomSheet
import com.convx.music.vivimusic.getConnectedBluetoothDeviceName
import com.convx.music.ui.component.CastButton
import com.convx.music.BuildConfig
import com.convx.music.R
import com.convx.music.utils.rememberPreference
import com.convx.music.constants.AppTextColorKey
import com.convx.music.constants.PlayerStaticColorKey
import com.convx.music.constants.ShowUpNextKey
import com.convx.music.ui.player.customize.DiyStickerLayer
import com.convx.music.ui.player.customize.PlayerGlyph
import com.convx.music.ui.player.customize.PlayerIconSlot
import com.convx.music.ui.player.customize.rememberDiyLayout
import com.convx.music.ui.player.customize.DiyOrientation
import com.convx.music.ui.player.customize.DiyDesignCanvas
import com.convx.music.LocalDatabase
import com.convx.music.LocalPlayerConnection
import com.convx.music.ui.component.LocalPlayerPopoverHost
import com.convx.music.ui.component.PlayerPopoverHostState
import com.convx.music.ui.component.PlayerPopoverOverlay
import com.convx.music.ui.component.PopoverAnchorRect
import com.convx.music.ui.component.captureAnchorBounds
import com.convx.music.ui.menu.AddToPlaylistDialog
import com.music.innertube.YouTube
import android.widget.Toast
import kotlinx.coroutines.launch

enum class PlayerInternalState { COVER, LYRICS, QUEUE }

private fun Modifier.customSoftShadow(elevation: androidx.compose.ui.unit.Dp, cornerRadius: androidx.compose.ui.unit.Dp, enabled: Boolean): Modifier =
    if (enabled) shadow(elevation, RoundedCornerShape(cornerRadius)) else this

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun PlayerV2(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    isPreviewOnly: Boolean = false,
    onShowingOverlayChange: (Boolean) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val (compactPlayerInTabView) = rememberPreference(CompactPlayerInTabViewKey, false)
    val forceStackedPlayerLayout = com.convx.music.LocalTabView.current && compactPlayerInTabView
    val isLandscape = !forceStackedPlayerLayout &&
        LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val error by playerConnection.error.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val currentLyrics by playerConnection.currentLyrics.collectAsState(initial = null)
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val database = LocalDatabase.current
    val librarySong by remember(mediaMetadata?.id) {
        database.song(mediaMetadata?.id)
    }.collectAsState(initial = null)
    val isInLibrary = librarySong?.song?.inLibrary != null
    val popoverHostState = remember { PlayerPopoverHostState() }
    var queueControlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(isLandscape) {
        popoverHostState.dismiss()
        queueControlsVisible = true
    }
    val popoverScope = rememberCoroutineScope()
    var showAddToPlaylistDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showSleepTimerDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showPitchTempoDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showListenTogetherDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showLyricsSearchDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showLyricsEditDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var playerState by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(PlayerInternalState.COVER) }
    var isLyricsFocus by remember { mutableStateOf(false) }
    val focusActive = playerState == PlayerInternalState.LYRICS && isLyricsFocus

    val castHandler by playerConnection.service.castConnectionHandlerFlow.collectAsState()
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castVolume by castHandler?.castVolume?.collectAsState() ?: remember { mutableFloatStateOf(1f) }

    LaunchedEffect(playerConnection, isPreviewOnly) {
        if (isPreviewOnly) return@LaunchedEffect
        launch {
            playerConnection.requestShowLyrics.collect { shouldShow ->
                if (shouldShow) {
                    playerState = PlayerInternalState.LYRICS
                    playerConnection.requestShowLyrics.value = false
                }
            }
        }
        launch {
            playerConnection.requestShowQueue.collect { shouldShow ->
                if (shouldShow) {
                    playerState = PlayerInternalState.QUEUE
                    playerConnection.requestShowQueue.value = false
                }
            }
        }
    }

    LaunchedEffect(state.isCollapsed, playerState, mediaMetadata?.id) {
        if (state.isCollapsed || popoverHostState.isVisible) {
            popoverHostState.dismiss()
        }
    }

    LaunchedEffect(playerState) {
        if (playerState != PlayerInternalState.LYRICS && isLyricsFocus) {
            isLyricsFocus = false
        }
        queueControlsVisible = true
    }
    
    val listenTogetherManager = com.convx.music.LocalListenTogetherManager.current
    val canControlTogether = listenTogetherManager?.canControl?.collectAsState(initial = true)
    val isListenTogetherGuest = canControlTogether?.value == false
    val isMuted by playerConnection.isMuted.collectAsState()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    
    androidx.activity.compose.BackHandler(enabled = !isPreviewOnly && state.isExpanded && playerState != PlayerInternalState.COVER) {
        if (isLyricsFocus) {
            isLyricsFocus = false
        } else {
            playerState = PlayerInternalState.COVER
        }
    }

    LaunchedEffect(playerState) {
        onShowingOverlayChange(playerState != PlayerInternalState.COVER)
    }
    DisposableEffect(Unit) {
        onDispose { onShowingOverlayChange(false) }
    }
    
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    val latestPlayerState by rememberUpdatedState(playerState)
    val latestIsLyricsFocus by rememberUpdatedState(isLyricsFocus)

    LaunchedEffect(playerState, interactionNonce, isLyricsFocus) {
        if (playerState == PlayerInternalState.LYRICS && !isLyricsFocus) {
            delay(3000)
            controlsVisible = false
        } else {
            controlsVisible = true
        }
    }
    val effectiveControlsVisible = if (playerState == PlayerInternalState.QUEUE) queueControlsVisible else controlsVisible

    // Held as State object (not delegated) so PlayerV2 does not recompose on seek drags;
    // Lyrics reads sliderPositionState.value inside its lambda and PlayerV2SeekSection owns playback polling.
    val sliderPositionState = remember { mutableStateOf<Long?>(null) }

    val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val maxSystemVolume = remember { audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() }
    
    // Custom volume state implementation with decoupled drag state for silky smooth sliding
    var systemVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / maxSystemVolume) }
    var dragVolume by remember { mutableFloatStateOf(systemVolume) }
    var isUserAdjustingVolume by remember { mutableStateOf(false) }
    val volumeScope = rememberCoroutineScope()
    val volumeDispatchChannel = remember {
        kotlinx.coroutines.channels.Channel<Int>(kotlinx.coroutines.channels.Channel.CONFLATED)
    }
    LaunchedEffect(audioManager) {
        for (step in volumeDispatchChannel) {
            kotlinx.coroutines.withContext(Dispatchers.Default) {
                try {
                    audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, step, 0)
                } catch (_: Exception) {}
            }
        }
    }
    var lastDispatchedVolumeStep by remember {
        mutableIntStateOf(audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
    }

    LaunchedEffect(systemVolume, castVolume, isCasting) {
        if (!isUserAdjustingVolume) {
            dragVolume = if (isCasting) castVolume else systemVolume
            if (!isCasting) {
                lastDispatchedVolumeStep = (systemVolume * maxSystemVolume).roundToInt()
            }
        }
    }

    val animatedVolume by androidx.compose.animation.core.animateFloatAsState(
        targetValue = systemVolume,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 150,
            easing = androidx.compose.animation.core.FastOutLinearInEasing
        ),
        label = "volumeAnimation"
    )
    // Same staleness fix as Player.kt: VOLUME_CHANGED_ACTION is undocumented and is not
    // reliably delivered while backgrounded, so the slider could sit on a number the
    // system had long since moved off. Re-read on every resume as well.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(context, lifecycleOwner, isPreviewOnly) {
        if (isPreviewOnly) return@DisposableEffect onDispose {}
        fun refresh() {
            if (!isUserAdjustingVolume) {
                val currentVol = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                systemVolume = currentVol.toFloat() / maxSystemVolume
                lastDispatchedVolumeStep = currentVol
            }
        }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") refresh()
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        refresh()
        onDispose {
            context.unregisterReceiver(receiver)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val storedPlayerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = PlayerBackgroundStyle.APPLE_MUSIC
    )
    val playerBackground = storedPlayerBackground

    val (artworkStyle) = rememberEnumPreference(
        PlayerArtworkStyleKey,
        defaultValue = PlayerArtworkStyle.CARD
    )
    val (sliderStyle) = rememberEnumPreference(
        SliderStyleKey,
        defaultValue = SliderStyle.SLIM
    )
    val rotatingThumbnail = artworkStyle != PlayerArtworkStyle.CARD
    val thumbnailCornerRadius by rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 3f)
    val cardCornerRadiusDp = thumbnailCornerRadius.coerceIn(0f, 50f).dp
    val thumbnailRotation: State<Float> = if (isPlaying && rotatingThumbnail && !state.isCollapsed) {
        val infiniteTransition = rememberInfiniteTransition(label = "V2ThumbnailRotation")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(20000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "V2Rotation"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    val artworkShape = when (artworkStyle) {
        PlayerArtworkStyle.VINYL -> CircleShape
        PlayerArtworkStyle.CLOVER -> MaterialShapes.Clover8Leaf.toShape()
        PlayerArtworkStyle.CARD -> remember(cardCornerRadiusDp) { ContinuousRoundedRectangle(cardCornerRadiusDp) }
    }
    val rawCoverUrl = mediaMetadata?.thumbnailUrl?.resize(1200, 1200)
    var resolvedCoverUrl by remember(rawCoverUrl) { mutableStateOf(rawCoverUrl) }
    val coverImageRequest = remember(context, resolvedCoverUrl) {
        ImageRequest.Builder(context)
            .data(resolvedCoverUrl)
            .size(CoilSize.ORIGINAL)
            .diskCacheKey(fullResArtworkDiskCacheKey(resolvedCoverUrl))
            .crossfade(true)
            .build()
    }
    val miniHeaderCoverRequest = remember(context, resolvedCoverUrl) {
        ImageRequest.Builder(context)
            .data(resolvedCoverUrl)
            .diskCacheKey(fullResArtworkDiskCacheKey(resolvedCoverUrl))
            .crossfade(false)
            .build()
    }
    
    val showPlayerThumbnailShadow by rememberPreference(ShowPlayerThumbnailShadowKey, defaultValue = false)
    val playerThumbnailShadowElevation by rememberPreference(PlayerThumbnailShadowElevationKey, defaultValue = 8f)
    val hideVolumeBar by rememberPreference(HideVolumeBarKey, defaultValue = false)
    val showAudioQualityBadge by rememberPreference(ShowAudioQualityBadgeKey, defaultValue = true)
    val swipeThumbnail by rememberPreference(SwipeThumbnailKey, defaultValue = true)
    val hidePlayerThumbnail by rememberPreference(HidePlayerThumbnailKey, defaultValue = false)
    val cropAlbumArt by rememberPreference(CropAlbumArtKey, defaultValue = false)
    val enableGoogleCast by rememberPreference(EnableGoogleCastKey, defaultValue = true)
    val (appTextColorInt) = rememberPreference(AppTextColorKey, defaultValue = 0)
    val (showUpNext) = rememberPreference(ShowUpNextKey, defaultValue = false)

    var showAudioDeviceBottomSheet by remember { mutableStateOf(false) }
    
    val bluetoothDeviceName by produceState<String?>(initialValue = if (isPreviewOnly) null else getConnectedBluetoothDeviceName(context), isPreviewOnly) {
        if (isPreviewOnly) return@produceState
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        val scope = this
        val updateDeviceState: () -> Unit = {
            scope.value = getConnectedBluetoothDeviceName(context)
            scope.launch {
                kotlinx.coroutines.delay(500)
                scope.value = getConnectedBluetoothDeviceName(context)
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: Intent) {
                updateDeviceState()
            }
        }
        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    updateDeviceState()
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    updateDeviceState()
                }
            }
        } else null

        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction("android.bluetooth.adapter.action.STATE_CHANGED")
            addAction("android.bluetooth.device.action.ACL_CONNECTED")
            addAction("android.bluetooth.device.action.ACL_DISCONNECTED")
            addAction("android.media.AUDIO_BECOMING_NOISY")
        }
        
        context.registerReceiver(receiver, filter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && callback != null) {
            am.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
        
        awaitDispose {
            context.unregisterReceiver(receiver)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && callback != null) {
                am.unregisterAudioDeviceCallback(callback)
            }
        }
    }

    val staticColor by rememberPreference(PlayerStaticColorKey, defaultValue = 0xFF1A1A1A.toInt())
    val staticColorLuminance = remember(staticColor) {
        val c = android.graphics.Color.valueOf(staticColor)
        0.2126f * c.red() + 0.7152f * c.green() + 0.0722f * c.blue()
    }
    val gradientStopsRaw by rememberPreference(PlayerGradientStopsKey, defaultValue = "")
    val customGradientIsLight = remember(gradientStopsRaw) {
        isGradientLight(decodeGradientStops(gradientStopsRaw))
    }

    val adaptivePrimary by animateColorAsState(
        targetValue = when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT ->
                if (appTextColorInt != 0) Color(appTextColorInt) else MaterialTheme.colorScheme.onSurface
            PlayerBackgroundStyle.BLUR,
            PlayerBackgroundStyle.GRADIENT,
            PlayerBackgroundStyle.GLOW_ANIMATED,
            PlayerBackgroundStyle.APPLE_MUSIC,
            PlayerBackgroundStyle.LIVE_MESH -> Color.White
            PlayerBackgroundStyle.CUSTOM_GRADIENT ->
                if (customGradientIsLight) Color(0xFF1C1C1E) else Color.White
            PlayerBackgroundStyle.STATIC ->
                if (staticColorLuminance > 0.4f) Color(0xFF1C1C1E) else Color.White
        },
        label = "adaptivePrimary"
    )
    val adaptiveSecondary by animateColorAsState(
        targetValue = when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT ->
                if (appTextColorInt != 0) Color(appTextColorInt).copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
            PlayerBackgroundStyle.BLUR,
            PlayerBackgroundStyle.GRADIENT,
            PlayerBackgroundStyle.GLOW_ANIMATED,
            PlayerBackgroundStyle.APPLE_MUSIC,
            PlayerBackgroundStyle.LIVE_MESH -> Color.White.copy(alpha = 0.7f)
            PlayerBackgroundStyle.CUSTOM_GRADIENT ->
                if (customGradientIsLight) Color(0xFF1C1C1E).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.7f)
            PlayerBackgroundStyle.STATIC ->
                if (staticColorLuminance > 0.4f) Color(0xFF1C1C1E).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.7f)
        },
        label = "adaptiveSecondary"
    )
    val adaptiveSurface by animateColorAsState(
        targetValue = when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.surfaceVariant
            PlayerBackgroundStyle.BLUR,
            PlayerBackgroundStyle.GRADIENT,
            PlayerBackgroundStyle.GLOW_ANIMATED,
            PlayerBackgroundStyle.APPLE_MUSIC,
            PlayerBackgroundStyle.LIVE_MESH -> Color.White.copy(alpha = 0.2f)
            PlayerBackgroundStyle.CUSTOM_GRADIENT ->
                if (customGradientIsLight) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f)
            PlayerBackgroundStyle.STATIC ->
                if (staticColorLuminance > 0.4f) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f)
        },
        label = "adaptiveSurface"
    )

    val openFullPlayerMenu: () -> Unit = {
        menuState.show {
            PlayerMenu(
                mediaMetadata = mediaMetadata,
                navController = navController,
                playerBottomSheetState = state,
                onShowDetailsDialog = {
                    mediaMetadata?.id?.let {
                        bottomSheetPageState.show {
                            ShowMediaInfo(it)
                        }
                    }
                },
                onDismiss = menuState::dismiss
            )
        }
    }

    val openAudioDevicePopover: (PopoverAnchorRect) -> Unit = { anchor ->
        popoverHostState.show(anchor) { dismiss ->
            AudioDevicePopoverContent(
                onDismiss = dismiss,
            )
        }
    }

    val openPlayerPopover: (PopoverAnchorRect, Boolean) -> Unit = { anchor, centerBalance ->
        val meta = mediaMetadata
        if (meta != null) {
            val firstArtistId = meta.artists.firstOrNull()?.id
            val albumId = meta.album?.id
            popoverHostState.show(anchor, preferCenterBalance = centerBalance) { dismiss ->
                PlayerQuickPopoverContent(
                    mediaMetadata = meta,
                    navController = navController,
                    isLiked = currentSong?.song?.liked == true,
                    isInLibrary = isInLibrary,
                    isListenTogetherGuest = isListenTogetherGuest,
                    onCollapsePlayer = { state.collapseSoft() },
                    onToggleLibrary = playerConnection::toggleLibrary,
                    onToggleLike = playerConnection::toggleLike,
                    onAddToPlaylist = { showAddToPlaylistDialog = true },
                    onCreateStation = {
                        Toast.makeText(context, context.getString(R.string.starting_radio), Toast.LENGTH_SHORT).show()
                        playerConnection.startRadioSeamlessly()
                    },
                    onOpenArtist = firstArtistId?.let { artistId ->
                        {
                            state.collapseSoft()
                            navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                        }
                    },
                    onSelectArtist = { artistId ->
                        state.collapseSoft()
                        navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                    },
                    onOpenAlbum = albumId?.let { id ->
                        {
                            state.collapseSoft()
                            navController.navigate("album/${android.net.Uri.encode(id)}")
                        }
                    },
                    onViewDetails = {
                        meta.id.let { id ->
                            bottomSheetPageState.show {
                                ShowMediaInfo(id)
                            }
                        }
                    },
                    onOpenLyrics = if (playerState != PlayerInternalState.LYRICS) {
                        { playerState = PlayerInternalState.LYRICS }
                    } else null,
                    onOpenSleepTimer = {
                        popoverHostState.pushPage { timerDismiss ->
                            SleepTimerPopoverContent(
                                onOpenCustomDialog = { showSleepTimerDialog = true },
                                onBack = { popoverHostState.popPage() },
                                onDismiss = timerDismiss,
                            )
                        }
                    },
                    onOpenAudioDevices = {
                        popoverHostState.pushPage { deviceDismiss ->
                            AudioDevicePopoverContent(
                                onBack = { popoverHostState.popPage() },
                                onDismiss = deviceDismiss,
                            )
                        }
                    },
                    onOpenPitchTempo = { showPitchTempoDialog = true },
                    onOpenListenTogether = { showListenTogetherDialog = true },
                    onOpenSleepTimerCustomDialog = { showSleepTimerDialog = true },
                    onDismiss = dismiss,
                )
            }
        } else {
            openFullPlayerMenu()
        }
    }

    val openLyricsPopover: (PopoverAnchorRect) -> Unit = { anchor ->
        val meta = mediaMetadata
        if (meta != null) {
            popoverHostState.show(anchor) { dismiss ->
                LyricsQuickPopoverContent(
                    mediaMetadata = meta,
                    lyricsEntity = currentLyrics,
                    songEntity = currentSong?.song,
                    lyricsOffset = currentSong?.song?.lyricsOffset ?: 0,
                    onShowOffsetDialog = {
                        bottomSheetPageState.show {
                            ShowOffsetDialog(songProvider = { currentSong?.song })
                        }
                    },
                    onSearchLyrics = { showLyricsSearchDialog = true },
                    onEditLyrics = { showLyricsEditDialog = true },
                    onDismiss = dismiss,
                )
            }
        }
    }

    val openQualityPopover: (PopoverAnchorRect) -> Unit = { anchor ->
        popoverHostState.show(anchor) { _ ->
            AudioQualityPopoverContent()
        }
    }

    val playerPopoverForceDark = when (playerBackground) {
        PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.surface.luminance() <= 0.5f
        PlayerBackgroundStyle.STATIC -> staticColorLuminance <= 0.4f
        PlayerBackgroundStyle.CUSTOM_GRADIENT -> !customGradientIsLight
        else -> true
    }

    CompositionLocalProvider(LocalDialogDarkGlass provides playerPopoverForceDark) {
        if (showAddToPlaylistDialog && mediaMetadata != null) {
            val selectedMeta = mediaMetadata!!
            AddToPlaylistDialog(
                isVisible = true,
                onGetSong = {
                    database.withTransaction {
                        insert(selectedMeta)
                    }
                    listOf(selectedMeta.id)
                },
                onDismiss = { showAddToPlaylistDialog = false },
            )
        }

        ListenTogetherDialog(
            visible = showListenTogetherDialog,
            mediaMetadata = mediaMetadata,
            onDismiss = { showListenTogetherDialog = false },
        )

        if (showLyricsSearchDialog && mediaMetadata != null) {
            LyricsSearchDialogs(
                mediaMetadata = mediaMetadata!!,
                onDismiss = { showLyricsSearchDialog = false },
            )
        }

        if (showLyricsEditDialog && mediaMetadata != null) {
            LyricsEditDialog(
                mediaMetadata = mediaMetadata!!,
                initialLyrics = currentLyrics?.lyrics.orEmpty(),
                onDismiss = { showLyricsEditDialog = false },
            )
        }

        if (showSleepTimerDialog) {
            com.convx.music.ui.component.SleepTimerDialog(
                onDismiss = { showSleepTimerDialog = false },
            )
        }

        if (showPitchTempoDialog) {
            TempoPitchDialog(
                onDismiss = { showPitchTempoDialog = false },
            )
        }
    }

    CompositionLocalProvider(LocalPlayerPopoverHost provides popoverHostState) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent) 
            .pointerInput(Unit) {
                var lastBumpMs = 0L
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (latestPlayerState == PlayerInternalState.LYRICS && !latestIsLyricsFocus) {
                            if (event.changes.any { it.pressed }) {
                                if (!controlsVisible) controlsVisible = true
                                val now = System.currentTimeMillis()
                                if (now - lastBumpMs >= 500L) {
                                    lastBumpMs = now
                                    interactionNonce++
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // Capture foreground cover/controls/lyrics ONLY while a Player popover is open
        // (zero idle GraphicsLayer cost; strict sibling DAG so no RenderNode cycle).
        val popoverActive by remember(popoverHostState) {
            derivedStateOf { popoverHostState.currentPage != null }
        }
        val playerContentBackdrop = if (popoverActive) rememberLayerBackdrop() else null

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (playerContentBackdrop != null) {
                        Modifier
                            .graphicsLayer()
                            .layerBackdrop(playerContentBackdrop)
                    } else {
                        Modifier
                    }
                )
        ) {
        if (!isLandscape) {
            Column(
                modifier = Modifier
                    .then(
                        if (forceStackedPlayerLayout) {
                            Modifier
                                .align(Alignment.Center)
                                .widthIn(max = CompactPlayerMaxWidth)
                                .fillMaxSize()
                        } else {
                            Modifier.fillMaxSize()
                        }
                    )
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            ) {
            // Minimal drag handle header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(adaptivePrimary.copy(alpha = 0.3f))
                        .clickable { state.collapseSoft() }
                )
            }

            // Morphing Content Area (Cover vs Lyrics vs Queue)
            androidx.compose.animation.SharedTransitionLayout(
                    modifier = Modifier.weight(1f)
                ) {
                    AnimatedContent(
                        targetState = playerState,
                        transitionSpec = {
                            if (targetState == PlayerInternalState.LYRICS || targetState == PlayerInternalState.QUEUE) {
                                // Pure crossfade: lets Shared Elements smoothly morph top-left while lyrics fade in calmly
                                fadeIn(animationSpec = tween(600, easing = FastOutSlowInEasing)) togetherWith 
                                fadeOut(animationSpec = tween(600, easing = FastOutSlowInEasing))
                            } else {
                                fadeIn(animationSpec = tween(600, easing = FastOutSlowInEasing)) togetherWith 
                                fadeOut(animationSpec = tween(600, easing = FastOutSlowInEasing))
                            }.using(
                                // Ensure the Lyrics pane is drawn OVER the Cover pane during transition
                                androidx.compose.animation.SizeTransform(clip = false)
                            ).apply {
                                targetContentZIndex = if (targetState == PlayerInternalState.LYRICS || targetState == PlayerInternalState.QUEUE) 1f else 0f
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "InternalWindow"
                    ) { targetState ->
                        if (targetState == PlayerInternalState.COVER) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp)
                            ) {
                                Spacer(modifier = Modifier.weight(1f))

                                // Massive Apple Music Style Artwork
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                if (!hidePlayerThumbnail) {
                                Box(
                                    modifier = Modifier
                                        .sharedElement(
                                            rememberSharedContentState(key = "coverArt"),
                                            animatedVisibilityScope = this@AnimatedContent
                                        )
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        // Target end of the mini-to-full artwork morph.
                                        .then(
                                            if (!isPreviewOnly) {
                                                Modifier.fullArtworkMorphTarget(
                                                    cornerRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                                                        if (artworkStyle == PlayerArtworkStyle.CARD) cardCornerRadiusDp.toPx() else 180.dp.toPx()
                                                    },
                                                    travels = artworkStyle == PlayerArtworkStyle.CARD,
                                                )
                                            } else Modifier
                                        )
                                        .then(if (!isPreviewOnly && artworkStyle == PlayerArtworkStyle.CARD) Modifier.hideWhileMorphing() else Modifier)
                                        .customSoftShadow(
                                            elevation = playerThumbnailShadowElevation.dp, 
                                            cornerRadius = if (artworkStyle == PlayerArtworkStyle.CARD) cardCornerRadiusDp else 180.dp, 
                                            enabled = showPlayerThumbnailShadow
                                        )
                                        .graphicsLayer {
                                            if (artworkStyle == PlayerArtworkStyle.CLOVER) {
                                                rotationZ = thumbnailRotation.value
                                            }
                                        }
                                        .background(adaptiveSurface, artworkShape)
                                        .clip(artworkShape)
                                        .SwipeGesture(
                                            enabled = (swipeThumbnail && playerState == PlayerInternalState.COVER && !isListenTogetherGuest),
                                            onSwipeLeft = { if (canSkipNext) playerConnection.seekToNext() },
                                            onSwipeRight = { if (canSkipPrevious) playerConnection.seekToPrevious() }
                                        )
                                ) {
                                    AsyncImage(
                                        model = coverImageRequest,
                                        onError = {
                                            nextThumbnailFallback(resolvedCoverUrl)?.let { fallback ->
                                                resolvedCoverUrl = fallback
                                            }
                                        },
                                        contentDescription = "Cover Art",
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                rotationZ = when (artworkStyle) {
                                                    PlayerArtworkStyle.VINYL -> thumbnailRotation.value
                                                    PlayerArtworkStyle.CLOVER -> -thumbnailRotation.value
                                                    PlayerArtworkStyle.CARD -> 0f
                                                }
                                            },
                                        contentScale = if (cropAlbumArt) ContentScale.Crop else ContentScale.Fit
                                    )
                                    if (artworkStyle == PlayerArtworkStyle.VINYL) {
                                        Canvas(Modifier.fillMaxSize()) {
                                            val r = size.minDimension / 2f
                                            val c = Offset(size.width / 2f, size.height / 2f)
                                            drawCircle(
                                                color = Color.Black.copy(alpha = 0.82f),
                                                radius = r * 0.67f,
                                                center = c,
                                                style = Stroke(width = r * 0.66f),
                                            )
                                            for (i in 1..7) {
                                                drawCircle(
                                                    color = Color.White.copy(alpha = 0.05f),
                                                    radius = r * (0.40f + i * 0.083f),
                                                    center = c,
                                                    style = Stroke(width = 1.dp.toPx()),
                                                )
                                            }
                                            drawCircle(Color.Black, radius = r * 0.055f, center = c)
                                        }
                                    }
                                }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(1.dp)
                                            .then(
                                                if (!isPreviewOnly) Modifier.fullArtworkMorphTarget(cornerRadiusPx = 0f, travels = false)
                                                else Modifier
                                            )
                                    )
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = error != null,
                                    enter = fadeIn(),
                                    exit = fadeOut(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                ) {
                                    error?.let { playbackError ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            PlaybackError(
                                                error = playbackError,
                                                retry = playerConnection::retryCurrentStream,
                                            )
                                        }
                                    }
                                }
                                }
                                
                                Spacer(modifier = Modifier.weight(1f)) // Allows the content to lock down

                                // Track Meta Info (Left Aligned)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            mediaMetadata?.title ?: "Unknown",
                                            style = MaterialTheme.typography.headlineSmall, 
                                            color = adaptivePrimary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.sharedBounds(
                                                rememberSharedContentState(key = "title"),
                                                animatedVisibilityScope = this@AnimatedContent
                                            ).clickable {
                                                mediaMetadata?.album?.id?.let { albumId ->
                                                    state.collapseSoft()
                                                    navController.navigate("album/${android.net.Uri.encode(albumId)}")
                                                }
                                            }
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            mediaMetadata?.artists?.joinToString { it.name }.takeIf { !it.isNullOrBlank() } ?: "Unknown",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = adaptiveSecondary,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.sharedBounds(
                                                rememberSharedContentState(key = "artist"),
                                                animatedVisibilityScope = this@AnimatedContent
                                            ).clickable {
                                                mediaMetadata?.artists?.firstOrNull()?.id?.let { artistId ->
                                                    state.collapseSoft()
                                                    navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                                                }
                                            }
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.sharedBounds(
                                            rememberSharedContentState(key = "actionButtons"),
                                            animatedVisibilityScope = this@AnimatedContent
                                        )
                                    ) {
                                        val isLiked = currentSong?.song?.liked == true
        
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(adaptivePrimary.copy(alpha = 0.1f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                        IconButton(
                                            onClick = playerConnection::toggleLike
                                        ) {
                                            PlayerGlyph(
                                                slot = if (isLiked) PlayerIconSlot.V2_LIKED else PlayerIconSlot.V2_LIKE,
                                                fallback = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                                                tint = adaptivePrimary,
                                                contentDescription = "Like",
                                            )
                                        }
                                        }
                                        
                                        Spacer(modifier = Modifier.width(8.dp))
                                        
                                        var coverMoreAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .captureAnchorBounds { coverMoreAnchor = it }
                                                .background(adaptivePrimary.copy(alpha = 0.1f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                        IconButton(
                                            onClick = {
                                                val anchor = coverMoreAnchor
                                                if (anchor != null) {
                                                    openPlayerPopover(anchor, true)
                                                } else {
                                                    openFullPlayerMenu()
                                                }
                                            }
                                        ) {
                                            PlayerGlyph(
                                                slot = PlayerIconSlot.V2_MORE,
                                                fallback = R.drawable.more_horiz,
                                                tint = adaptivePrimary,
                                                contentDescription = "Options",
                                            )
                                        }
                                        }
                                    }
                                    }
                                }
                        } else if (targetState == PlayerInternalState.LYRICS || targetState == PlayerInternalState.QUEUE) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Apple Music Morphing Mini Header
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .sharedElement(
                                                rememberSharedContentState(key = "coverArt"),
                                                animatedVisibilityScope = this@AnimatedContent
                                            )
                                            .size(64.dp)
                                            .customSoftShadow(
                                                elevation = playerThumbnailShadowElevation.dp / 2f, 
                                                cornerRadius = 8.dp, 
                                                enabled = showPlayerThumbnailShadow
                                            )
                                            .background(adaptiveSurface, RoundedCornerShape(8.dp))
                                            .clip(RoundedCornerShape(8.dp))
                                    ) {
                                        AsyncImage(
                                            model = miniHeaderCoverRequest,
                                            onError = {
                                                nextThumbnailFallback(resolvedCoverUrl)?.let { fallback ->
                                                    resolvedCoverUrl = fallback
                                                }
                                            },
                                            contentDescription = "Cover Art",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = if (cropAlbumArt) ContentScale.Crop else ContentScale.Fit
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            mediaMetadata?.title ?: "Unknown",
                                            style = MaterialTheme.typography.titleMedium, 
                                            color = adaptivePrimary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.sharedBounds(
                                                rememberSharedContentState(key = "title"),
                                                animatedVisibilityScope = this@AnimatedContent
                                            )
                                        )
                                        Text(
                                            mediaMetadata?.artists?.joinToString { it.name }.takeIf { !it.isNullOrBlank() } ?: "Unknown",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = adaptiveSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.sharedBounds(
                                                rememberSharedContentState(key = "artist"),
                                                animatedVisibilityScope = this@AnimatedContent
                                            )
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.sharedBounds(
                                            rememberSharedContentState(key = "actionButtons"),
                                            animatedVisibilityScope = this@AnimatedContent
                                        )
                                    ) {
                                        val isLiked = currentSong?.song?.liked == true
                                        
                                        IconButton(
                                            onClick = playerConnection::toggleLike
                                        ) {
                                            PlayerGlyph(
                                                slot = if (isLiked) PlayerIconSlot.V2_LIKED else PlayerIconSlot.V2_LIKE,
                                                fallback = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                                                tint = adaptivePrimary,
                                                contentDescription = "Like",
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                        
                                        var headerMoreAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }
                                        IconButton(
                                            modifier = Modifier.captureAnchorBounds { headerMoreAnchor = it },
                                            onClick = {
                                                val anchor = headerMoreAnchor
                                                if (targetState == PlayerInternalState.LYRICS) {
                                                    if (anchor != null) {
                                                        openLyricsPopover(anchor)
                                                    } else {
                                                        mediaMetadata?.let { meta ->
                                                            menuState.show {
                                                                LyricsMenu(
                                                                    lyricsProvider = { currentLyrics },
                                                                    songProvider = { currentSong?.song },
                                                                    mediaMetadataProvider = { meta },
                                                                    onDismiss = menuState::dismiss,
                                                                    onShowOffsetDialog = {
                                                                        bottomSheetPageState.show {
                                                                            ShowOffsetDialog(
                                                                                songProvider = { currentSong?.song }
                                                                            )
                                                                        }
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    if (anchor != null) {
                                                        openPlayerPopover(anchor, false)
                                                    } else {
                                                        openFullPlayerMenu()
                                                    }
                                                }
                                            }
                                        ) {
                                            PlayerGlyph(
                                                slot = PlayerIconSlot.V2_MORE,
                                                fallback = R.drawable.more_horiz,
                                                tint = adaptivePrimary,
                                                contentDescription = "Options",
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    }
                                }
                                
                                // Dynamic Engine Block
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .animateEnterExit(
                                            enter = slideInVertically(animationSpec = tween(600, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(600)),
                                            exit = fadeOut(animationSpec = tween(400)) + slideOutVertically(animationSpec = tween(400, easing = FastOutSlowInEasing)) { it }
                                        )
                                ) {
                                    if (targetState == PlayerInternalState.LYRICS) {
                                        Lyrics(
                                            sliderPositionProvider = { sliderPositionState.value },
                                            showLyrics = !state.isCollapsed,
                                            isLyricsExpanded = isLyricsFocus,
                                            onToggleLyricsExpanded = { isLyricsFocus = !isLyricsFocus },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        QueuePage(
                                            playerBottomSheetState = state,
                                            navController = navController,
                                            background = Color.Transparent,
                                            onBackgroundColor = adaptivePrimary,
                                            TextBackgroundColor = adaptivePrimary,
                                            textButtonColor = adaptivePrimary,
                                            iconButtonColor = adaptivePrimary,
                                            pureBlack = false,
                                            showInlineLyrics = false,
                                            playerBackground = playerBackground,
                                            controlsVisible = queueControlsVisible,
                                            onControlsVisibilityChange = { queueControlsVisible = it },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                }
            }

            // Persistent Controls Array (Always at the bottom)
            AnimatedVisibility(
                    visible = effectiveControlsVisible,
                    enter = fadeIn(animationSpec = tween(500, easing = LinearOutSlowInEasing)) +
                            slideInVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing)) { it / 2 } +
                            androidx.compose.animation.expandVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween(500, easing = LinearOutSlowInEasing)) +
                           slideOutVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing)) { it / 2 } +
                           androidx.compose.animation.shrinkVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                            .padding(horizontal = 24.dp)
                    ) {
                    // Apple Music Timeline Slider (isolated leaf composable so 200ms ticks don't recompose PlayerV2)
                    PlayerV2SeekSection(
                        playerConnection = playerConnection,
                        state = state,
                        castHandler = castHandler,
                        isCasting = isCasting,
                        isPlaying = isPlaying,
                        mediaMetadata = mediaMetadata,
                        sliderStyle = sliderStyle,
                        isListenTogetherGuest = isListenTogetherGuest,
                        focusActive = focusActive,
                        showAudioQualityBadge = showAudioQualityBadge,
                        adaptivePrimary = adaptivePrimary,
                        adaptiveSecondary = adaptiveSecondary,
                        sliderPositionState = sliderPositionState,
                        activeTrackHeight = 12.dp,
                        idleTrackHeight = 6.dp,
                        trackHeightLabel = "trackScale",
                        openQualityPopover = openQualityPopover,
                    )

                    if (showUpNext && !focusActive) {
                        UpNextSong(
                            playerConnection = playerConnection,
                            titleColor = adaptivePrimary,
                            subtitleColor = adaptiveSecondary,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                        )
                    }

                    val portraitTransportTopSpacer by animateDpAsState(
                        targetValue = if (focusActive) 4.dp else 16.dp,
                        animationSpec = tween(260, easing = FluidMotion.BodySoft),
                        label = "portraitTransportTopSpacer",
                    )
                    val portraitSkipBoxSize by animateDpAsState(
                        targetValue = if (focusActive) 46.dp else 64.dp,
                        animationSpec = tween(260, easing = FluidMotion.BodySoft),
                        label = "portraitSkipBoxSize",
                    )
                    val portraitSkipIconSize by animateDpAsState(
                        targetValue = if (focusActive) 32.dp else 48.dp,
                        animationSpec = tween(260, easing = FluidMotion.BodySoft),
                        label = "portraitSkipIconSize",
                    )
                    val portraitPlayBoxSize by animateDpAsState(
                        targetValue = if (focusActive) 56.dp else 88.dp,
                        animationSpec = tween(260, easing = FluidMotion.BodySoft),
                        label = "portraitPlayBoxSize",
                    )
                    val portraitPlayIconSize by animateDpAsState(
                        targetValue = if (focusActive) 44.dp else 80.dp,
                        animationSpec = tween(260, easing = FluidMotion.BodySoft),
                        label = "portraitPlayIconSize",
                    )
                    val portraitMuteIconSize by animateDpAsState(
                        targetValue = if (focusActive) 38.dp else 64.dp,
                        animationSpec = tween(260, easing = FluidMotion.BodySoft),
                        label = "portraitMuteIconSize",
                    )
                
                    Spacer(modifier = Modifier.height(portraitTransportTopSpacer))
                
                    // Naked Transparent Playback Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (!isListenTogetherGuest && canSkipPrevious) playerConnection.seekToPrevious() },
                            enabled = !isListenTogetherGuest && canSkipPrevious,
                            modifier = Modifier
                                .size(portraitSkipBoxSize)
                                .alpha(if (isListenTogetherGuest || !canSkipPrevious) 0.4f else 1f)
                        ) {
                            PlayerGlyph(
                                slot = PlayerIconSlot.V2_PREVIOUS,
                                fallback = R.drawable.apple_skip_previous,
                                tint = adaptivePrimary,
                                modifier = Modifier.size(portraitSkipIconSize),
                                contentDescription = "Previous",
                            )
                        }
                
                        IconButton(
                            onClick = {
                                if (isListenTogetherGuest) {
                                    playerConnection.toggleMute()
                                } else {
                                    playerConnection.togglePlayPause()
                                }
                            },
                            modifier = Modifier.size(portraitPlayBoxSize)
                        ) {
                            if (isListenTogetherGuest) {
                                Icon(
                                    imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                    contentDescription = if (isMuted) "Unmute" else "Mute",
                                    modifier = Modifier.size(portraitMuteIconSize),
                                    tint = adaptivePrimary
                                )
                            } else {
                                PlayerGlyph(
                                    slot = if (isPlaying) PlayerIconSlot.V2_PAUSE else PlayerIconSlot.V2_PLAY,
                                    fallback = if (isPlaying) R.drawable.pause_applemusic else R.drawable.play_applemusic,
                                    tint = adaptivePrimary,
                                    modifier = Modifier.size(portraitPlayIconSize),
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                )
                            }
                        }
                
                        IconButton(
                            onClick = { if (!isListenTogetherGuest && canSkipNext) playerConnection.seekToNext() },
                            enabled = !isListenTogetherGuest && canSkipNext,
                            modifier = Modifier
                                .size(portraitSkipBoxSize)
                                .alpha(if (isListenTogetherGuest || !canSkipNext) 0.4f else 1f)
                        ) {
                            PlayerGlyph(
                                slot = PlayerIconSlot.V2_NEXT,
                                fallback = R.drawable.apple_skip_next,
                                tint = adaptivePrimary,
                                modifier = Modifier.size(portraitSkipIconSize),
                                contentDescription = "Next",
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = !focusActive && !hideVolumeBar,
                        enter = androidx.compose.animation.expandVertically(tween(260)) + fadeIn(tween(220)),
                        exit = androidx.compose.animation.shrinkVertically(tween(220)) + fadeOut(tween(160)),
                    ) {
                        Column {
                    Spacer(modifier = Modifier.height(24.dp))
                    
                    // Audio Volume Component
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.VolumeMute, contentDescription = "Volume Down", tint = adaptiveSecondary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        
                        val volumeInteractionSource = remember { MutableInteractionSource() }
                        val isVolDragged by volumeInteractionSource.collectIsDraggedAsState()
                        val isVolPressed by volumeInteractionSource.collectIsPressedAsState()
                        val isVolActive = isVolDragged || isVolPressed

                        LaunchedEffect(isVolActive) {
                            isUserAdjustingVolume = isVolActive
                        }

                        DisposableEffect(Unit) {
                            onDispose { isUserAdjustingVolume = false }
                        }
                        
                        val volHeight by animateDpAsState(
                            targetValue = if (isVolActive) 12.dp else 6.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                            label = "volHeight"
                        )
                        
                        Slider(
                            value = if (isVolActive) dragVolume else if (isCasting) castVolume else animatedVolume,
                            onValueChange = { newValue ->
                                dragVolume = newValue
                                if (isCasting) {
                                    castHandler?.setVolume(newValue)
                                } else {
                                    val targetStep = (newValue * maxSystemVolume).roundToInt().coerceIn(0, maxSystemVolume.toInt())
                                    if (targetStep != lastDispatchedVolumeStep) {
                                        lastDispatchedVolumeStep = targetStep
                                        volumeDispatchChannel.trySend(targetStep)
                                    }
                                }
                            },
                            onValueChangeFinished = {
                                if (isCasting) {
                                    castHandler?.setVolume(dragVolume)
                                } else {
                                    val targetStep = (dragVolume * maxSystemVolume).roundToInt().coerceIn(0, maxSystemVolume.toInt())
                                    if (targetStep != lastDispatchedVolumeStep) {
                                        lastDispatchedVolumeStep = targetStep
                                        volumeDispatchChannel.trySend(targetStep)
                                    }
                                    systemVolume = dragVolume
                                }
                            },
                            interactionSource = volumeInteractionSource,
                            thumb = { Spacer(modifier = Modifier.size(0.dp)) },
                            track = { sliderState ->
                                PlayerSliderTrack(
                                    sliderState = sliderState,
                                    trackHeight = volHeight, 
                                    colors = PlayerSliderColors.getSliderColors(
                                        activeColor = adaptivePrimary.copy(alpha = 0.8f)
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f).height(24.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                            Icon(Icons.Default.VolumeUp, contentDescription = "Volume Up", tint = adaptiveSecondary, modifier = Modifier.size(24.dp))
                        }
                        }
                    }

                    val focusBottomPad by animateDpAsState(
                        targetValue = if (focusActive) 12.dp else 0.dp,
                        animationSpec = tween(240),
                        label = "focusBottomPad",
                    )
                    Spacer(modifier = Modifier.height(focusBottomPad))
                    }
                }
            // (Controls AnimatedVisibility closed above)

            // Bottom Utility Action Bar
            AnimatedVisibility(
                visible = effectiveControlsVisible && !focusActive,
                enter = fadeIn(animationSpec = tween(500, easing = LinearOutSlowInEasing)) +
                        slideInVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing)) { it / 2 } +
                        androidx.compose.animation.expandVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(500, easing = LinearOutSlowInEasing)) +
                       slideOutVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing)) { it / 2 } +
                       androidx.compose.animation.shrinkVertically(animationSpec = tween(500, easing = LinearOutSlowInEasing))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(horizontal = 16.dp, vertical = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                val isLyricsActive = playerState == PlayerInternalState.LYRICS
                IconButton(
                    onClick = { playerState = if (isLyricsActive) PlayerInternalState.COVER else PlayerInternalState.LYRICS }
                ) {
                    PlayerGlyph(
                        slot = PlayerIconSlot.V2_LYRICS,
                        fallback = R.drawable.apple_lyrics,
                        tint = if (isLyricsActive) adaptivePrimary else adaptiveSecondary,
                        modifier = Modifier.size(28.dp),
                        contentDescription = "Lyrics",
                    )
                }

                var audioDeviceAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }
                Box(
                    modifier = Modifier.captureAnchorBounds { audioDeviceAnchor = it },
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = {
                            val anchor = audioDeviceAnchor
                            if (anchor != null) {
                                openAudioDevicePopover(anchor)
                            } else {
                                showAudioDeviceBottomSheet = true
                            }
                        },
                        modifier = Modifier.background(Color.Transparent, RoundedCornerShape(12.dp))
                    ) {
                        when {
                            isCasting -> {
                                Icon(
                                    painter = painterResource(R.drawable.cast_connected),
                                    contentDescription = "Audio Device",
                                    tint = adaptivePrimary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            bluetoothDeviceName != null -> {
                                Icon(
                                    Icons.Default.Bluetooth,
                                    contentDescription = "Audio Device",
                                    tint = adaptiveSecondary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            else -> {
                                PlayerGlyph(
                                    slot = PlayerIconSlot.V2_VOLUME_DOWN,
                                    fallback = R.drawable.speaker_apple,
                                    tint = adaptiveSecondary,
                                    modifier = Modifier.size(28.dp),
                                    contentDescription = "Audio Device",
                                )
                            }
                        }
                    }
                    if (!isCasting && bluetoothDeviceName != null) {
                        Text(
                            text = bluetoothDeviceName!!,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = adaptiveSecondary.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier
                                .absoluteOffset(y = 30.dp)
                                .widthIn(max = 84.dp)
                        )
                    }
                }
                
                val isQueueActive = playerState == PlayerInternalState.QUEUE
                IconButton(
                    onClick = { playerState = if (isQueueActive) PlayerInternalState.COVER else PlayerInternalState.QUEUE }
                ) {
                    PlayerGlyph(
                        slot = PlayerIconSlot.V2_QUEUE,
                        fallback = R.drawable.apple_queue,
                        tint = if (isQueueActive) adaptivePrimary else adaptiveSecondary,
                        modifier = Modifier.size(28.dp),
                        contentDescription = "Queue",
                    )
                }
                }
            }
        }
        } else {
            val landscapeLeftWeight by animateFloatAsState(
                targetValue = if (focusActive) 1.45f else 1f,
                animationSpec = tween(260, easing = FluidMotion.BodySoft),
                label = "landscapeLeftWeight",
            )
            val landscapeRightWeight by animateFloatAsState(
                targetValue = if (focusActive) 0.9f else 1.15f,
                animationSpec = tween(260, easing = FluidMotion.BodySoft),
                label = "landscapeRightWeight",
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                // Left pane: Cover, Lyrics, or Queue
                androidx.compose.animation.SharedTransitionLayout(
                    modifier = Modifier
                        .weight(landscapeLeftWeight)
                        .fillMaxHeight()
                ) {
                    AnimatedContent(
                        targetState = playerState,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(600, easing = FastOutSlowInEasing)) togetherWith 
                            fadeOut(animationSpec = tween(600, easing = FastOutSlowInEasing))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "LandscapeInternalWindow"
                    ) { targetState ->
                        when (targetState) {
                            PlayerInternalState.COVER -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                if (!hidePlayerThumbnail) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight(0.92f)
                                            .aspectRatio(1f)
                                            .then(
                                                if (!isPreviewOnly) {
                                                    Modifier.fullArtworkMorphTarget(
                                                        cornerRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                                                            if (artworkStyle == PlayerArtworkStyle.CARD) cardCornerRadiusDp.toPx() else 180.dp.toPx()
                                                        },
                                                        travels = artworkStyle == PlayerArtworkStyle.CARD,
                                                    )
                                                } else Modifier
                                            )
                                            .then(if (!isPreviewOnly && artworkStyle == PlayerArtworkStyle.CARD) Modifier.hideWhileMorphing() else Modifier)
                                            .customSoftShadow(
                                                elevation = playerThumbnailShadowElevation.dp, 
                                                cornerRadius = if (artworkStyle == PlayerArtworkStyle.CARD) cardCornerRadiusDp else 180.dp, 
                                                enabled = showPlayerThumbnailShadow
                                            )
                                            .graphicsLayer {
                                                if (artworkStyle == PlayerArtworkStyle.CLOVER) {
                                                    rotationZ = thumbnailRotation.value
                                                }
                                            }
                                            .background(adaptiveSurface, artworkShape)
                                            .clip(artworkShape)
                                            .SwipeGesture(
                                                enabled = (swipeThumbnail && playerState == PlayerInternalState.COVER && !isListenTogetherGuest),
                                                onSwipeLeft = { if (canSkipNext) playerConnection.seekToNext() },
                                                onSwipeRight = { if (canSkipPrevious) playerConnection.seekToPrevious() }
                                            )
                                    ) {
                                        AsyncImage(
                                            model = coverImageRequest,
                                            onError = {
                                                nextThumbnailFallback(resolvedCoverUrl)?.let { fallback ->
                                                    resolvedCoverUrl = fallback
                                                }
                                            },
                                            contentDescription = "Cover Art",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    rotationZ = when (artworkStyle) {
                                                        PlayerArtworkStyle.VINYL -> thumbnailRotation.value
                                                        PlayerArtworkStyle.CLOVER -> -thumbnailRotation.value
                                                        PlayerArtworkStyle.CARD -> 0f
                                                    }
                                                },
                                            contentScale = if (cropAlbumArt) ContentScale.Crop else ContentScale.Fit
                                        )
                                        if (artworkStyle == PlayerArtworkStyle.VINYL) {
                                            Canvas(Modifier.fillMaxSize()) {
                                                val r = size.minDimension / 2f
                                                val c = Offset(size.width / 2f, size.height / 2f)
                                                drawCircle(
                                                    color = Color.Black.copy(alpha = 0.82f),
                                                    radius = r * 0.67f,
                                                    center = c,
                                                    style = Stroke(width = r * 0.66f),
                                                )
                                                for (i in 1..7) {
                                                    drawCircle(
                                                        color = Color.White.copy(alpha = 0.05f),
                                                        radius = r * (0.40f + i * 0.083f),
                                                        center = c,
                                                        style = Stroke(width = 1.dp.toPx()),
                                                    )
                                                }
                                                drawCircle(Color.Black, radius = r * 0.055f, center = c)
                                            }
                                        }
                                    }
                                }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(1.dp)
                                            .then(
                                                if (!isPreviewOnly) Modifier.fullArtworkMorphTarget(cornerRadiusPx = 0f, travels = false)
                                                else Modifier
                                            )
                                    )
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = error != null,
                                    enter = fadeIn(),
                                    exit = fadeOut(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                ) {
                                    error?.let { playbackError ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            PlaybackError(
                                                error = playbackError,
                                                retry = playerConnection::retryCurrentStream,
                                            )
                                        }
                                    }
                                }
                                }
                            }
                            PlayerInternalState.LYRICS -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Lyrics(
                                        sliderPositionProvider = { sliderPositionState.value },
                                        showLyrics = !state.isCollapsed,
                                        isLyricsExpanded = isLyricsFocus,
                                        onToggleLyricsExpanded = { isLyricsFocus = !isLyricsFocus },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            PlayerInternalState.QUEUE -> {
                                QueuePage(
                                    playerBottomSheetState = state,
                                    navController = navController,
                                    background = Color.Transparent,
                                    onBackgroundColor = adaptivePrimary,
                                    TextBackgroundColor = adaptivePrimary,
                                    textButtonColor = adaptivePrimary,
                                    iconButtonColor = adaptivePrimary,
                                    pureBlack = false,
                                    showInlineLyrics = false,
                                    playerBackground = playerBackground,
                                    controlsVisible = queueControlsVisible,
                                    onControlsVisibilityChange = { queueControlsVisible = it },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                // Right pane: Meta, Controls, Slider, Volume
                Column(
                    modifier = Modifier
                        .weight(landscapeRightWeight)
                        .fillMaxHeight()
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    // Header Row: Collapse handle + Lyrics toggle + Queue toggle + Cast/Bluetooth + Options
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(adaptivePrimary.copy(alpha = 0.35f))
                                .clickable { state.collapseSoft() }
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val isLyricsActive = playerState == PlayerInternalState.LYRICS
                            IconButton(
                                onClick = { playerState = if (isLyricsActive) PlayerInternalState.COVER else PlayerInternalState.LYRICS }
                            ) {
                                PlayerGlyph(
                                    slot = PlayerIconSlot.V2_LYRICS,
                                    fallback = R.drawable.apple_lyrics,
                                    tint = if (isLyricsActive) adaptivePrimary else adaptiveSecondary,
                                    modifier = Modifier.size(24.dp),
                                    contentDescription = "Lyrics",
                                )
                            }

                            val isQueueActive = playerState == PlayerInternalState.QUEUE
                            IconButton(
                                onClick = { playerState = if (isQueueActive) PlayerInternalState.COVER else PlayerInternalState.QUEUE }
                            ) {
                                PlayerGlyph(
                                    slot = PlayerIconSlot.V2_QUEUE,
                                    fallback = R.drawable.apple_queue,
                                    tint = if (isQueueActive) adaptivePrimary else adaptiveSecondary,
                                    modifier = Modifier.size(24.dp),
                                    contentDescription = "Queue",
                                )
                            }

                            var landscapeAudioAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }
                            IconButton(
                                modifier = Modifier.captureAnchorBounds { landscapeAudioAnchor = it },
                                onClick = {
                                    val anchor = landscapeAudioAnchor
                                    if (anchor != null) {
                                        openAudioDevicePopover(anchor)
                                    } else {
                                        showAudioDeviceBottomSheet = true
                                    }
                                }
                            ) {
                                when {
                                    isCasting -> {
                                        Icon(
                                            painter = painterResource(R.drawable.cast_connected),
                                            contentDescription = "Audio Device",
                                            tint = adaptivePrimary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    bluetoothDeviceName != null -> {
                                        Icon(
                                            Icons.Default.Bluetooth,
                                            contentDescription = "Audio Device",
                                            tint = adaptiveSecondary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    else -> {
                                        PlayerGlyph(
                                            slot = PlayerIconSlot.V2_VOLUME_DOWN,
                                            fallback = R.drawable.speaker_apple,
                                            tint = adaptiveSecondary,
                                            modifier = Modifier.size(24.dp),
                                            contentDescription = "Audio Device",
                                        )
                                    }
                                }
                            }

                            var landscapeMoreAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }
                            IconButton(
                                modifier = Modifier.captureAnchorBounds { landscapeMoreAnchor = it },
                                onClick = {
                                    val anchor = landscapeMoreAnchor
                                    if (playerState == PlayerInternalState.LYRICS) {
                                        if (anchor != null) {
                                            openLyricsPopover(anchor)
                                        } else {
                                            mediaMetadata?.let { meta ->
                                                menuState.show {
                                                    LyricsMenu(
                                                        lyricsProvider = { currentLyrics },
                                                        songProvider = { currentSong?.song },
                                                        mediaMetadataProvider = { meta },
                                                        onDismiss = menuState::dismiss,
                                                        onShowOffsetDialog = {
                                                            bottomSheetPageState.show {
                                                                ShowOffsetDialog(
                                                                    songProvider = { currentSong?.song }
                                                                )
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    } else if (anchor != null) {
                                        openPlayerPopover(anchor, playerState == PlayerInternalState.COVER)
                                    } else {
                                        openFullPlayerMenu()
                                    }
                                }
                            ) {
                                PlayerGlyph(
                                    slot = PlayerIconSlot.V2_MORE,
                                    fallback = R.drawable.more_horiz,
                                    tint = adaptivePrimary,
                                    modifier = Modifier.size(24.dp),
                                    contentDescription = "Options",
                                )
                            }
                        }
                    }

                    // Track Meta Info
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                mediaMetadata?.title ?: "Unknown",
                                style = MaterialTheme.typography.titleLarge,
                                color = adaptivePrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    mediaMetadata?.album?.id?.let { albumId ->
                                        state.collapseSoft()
                                        navController.navigate("album/${android.net.Uri.encode(albumId)}")
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                mediaMetadata?.artists?.joinToString { it.name }.takeIf { !it.isNullOrBlank() } ?: "Unknown",
                                style = MaterialTheme.typography.titleMedium,
                                color = adaptiveSecondary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    mediaMetadata?.artists?.firstOrNull()?.id?.let { artistId ->
                                        state.collapseSoft()
                                        navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                                    }
                                }
                            )
                        }

                        val isLiked = currentSong?.song?.liked == true
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(adaptivePrimary.copy(alpha = 0.1f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            IconButton(onClick = playerConnection::toggleLike) {
                                PlayerGlyph(
                                    slot = if (isLiked) PlayerIconSlot.V2_LIKED else PlayerIconSlot.V2_LIKE,
                                    fallback = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
                                    tint = adaptivePrimary,
                                    contentDescription = "Like",
                                )
                            }
                        }
                    }

                    // Timeline Slider & Timestamps (isolated leaf composable)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        PlayerV2SeekSection(
                            playerConnection = playerConnection,
                            state = state,
                            castHandler = castHandler,
                            isCasting = isCasting,
                            isPlaying = isPlaying,
                            mediaMetadata = mediaMetadata,
                            sliderStyle = sliderStyle,
                            isListenTogetherGuest = isListenTogetherGuest,
                            focusActive = focusActive,
                            showAudioQualityBadge = showAudioQualityBadge,
                            adaptivePrimary = adaptivePrimary,
                            adaptiveSecondary = adaptiveSecondary,
                            sliderPositionState = sliderPositionState,
                            activeTrackHeight = 10.dp,
                            idleTrackHeight = 5.dp,
                            trackHeightLabel = "trackScaleLandscape",
                            openQualityPopover = openQualityPopover,
                        )
                    }

                    // Playback Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (!isListenTogetherGuest && canSkipPrevious) playerConnection.seekToPrevious() },
                            enabled = !isListenTogetherGuest && canSkipPrevious,
                            modifier = Modifier.size(48.dp).alpha(if (isListenTogetherGuest || !canSkipPrevious) 0.4f else 1f)
                        ) {
                            PlayerGlyph(
                                slot = PlayerIconSlot.V2_PREVIOUS,
                                fallback = R.drawable.apple_skip_previous,
                                tint = adaptivePrimary,
                                modifier = Modifier.size(36.dp),
                                contentDescription = "Previous",
                            )
                        }

                        IconButton(
                            onClick = {
                                if (isListenTogetherGuest) {
                                    playerConnection.toggleMute()
                                } else {
                                    playerConnection.togglePlayPause()
                                }
                            },
                            modifier = Modifier.size(60.dp)
                        ) {
                            if (isListenTogetherGuest) {
                                Icon(
                                    imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                    contentDescription = if (isMuted) "Unmute" else "Mute",
                                    modifier = Modifier.size(44.dp),
                                    tint = adaptivePrimary
                                )
                            } else {
                                PlayerGlyph(
                                    slot = if (isPlaying) PlayerIconSlot.V2_PAUSE else PlayerIconSlot.V2_PLAY,
                                    fallback = if (isPlaying) R.drawable.pause_applemusic else R.drawable.play_applemusic,
                                    tint = adaptivePrimary,
                                    modifier = Modifier.size(54.dp),
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                )
                            }
                        }

                        IconButton(
                            onClick = { if (!isListenTogetherGuest && canSkipNext) playerConnection.seekToNext() },
                            enabled = !isListenTogetherGuest && canSkipNext,
                            modifier = Modifier.size(48.dp).alpha(if (isListenTogetherGuest || !canSkipNext) 0.4f else 1f)
                        ) {
                            PlayerGlyph(
                                slot = PlayerIconSlot.V2_NEXT,
                                fallback = R.drawable.apple_skip_next,
                                tint = adaptivePrimary,
                                modifier = Modifier.size(36.dp),
                                contentDescription = "Next",
                            )
                        }
                    }

                    // Volume Slider
                    AnimatedVisibility(
                        visible = !focusActive && !hideVolumeBar,
                        enter = androidx.compose.animation.expandVertically(tween(260)) + fadeIn(tween(220)),
                        exit = androidx.compose.animation.shrinkVertically(tween(220)) + fadeOut(tween(160)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.VolumeMute, contentDescription = "Volume Down", tint = adaptiveSecondary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            val volumeInteractionSource = remember { MutableInteractionSource() }
                            val isVolDragged by volumeInteractionSource.collectIsDraggedAsState()
                            val isVolPressed by volumeInteractionSource.collectIsPressedAsState()
                            val isVolActive = isVolDragged || isVolPressed

                            LaunchedEffect(isVolActive) {
                                isUserAdjustingVolume = isVolActive
                            }

                            DisposableEffect(Unit) {
                                onDispose { isUserAdjustingVolume = false }
                            }

                            val volHeight by animateDpAsState(
                                targetValue = if (isVolActive) 10.dp else 5.dp,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                                label = "volHeightLandscape"
                            )
                            Slider(
                                value = if (isVolActive) dragVolume else if (isCasting) castVolume else animatedVolume,
                                onValueChange = { newValue ->
                                    dragVolume = newValue
                                    if (isCasting) {
                                        castHandler?.setVolume(newValue)
                                    } else {
                                        val targetStep = (newValue * maxSystemVolume).roundToInt().coerceIn(0, maxSystemVolume.toInt())
                                        if (targetStep != lastDispatchedVolumeStep) {
                                            lastDispatchedVolumeStep = targetStep
                                            volumeDispatchChannel.trySend(targetStep)
                                        }
                                    }
                                },
                                onValueChangeFinished = {
                                    if (isCasting) {
                                        castHandler?.setVolume(dragVolume)
                                    } else {
                                        val targetStep = (dragVolume * maxSystemVolume).roundToInt().coerceIn(0, maxSystemVolume.toInt())
                                        if (targetStep != lastDispatchedVolumeStep) {
                                            lastDispatchedVolumeStep = targetStep
                                            volumeDispatchChannel.trySend(targetStep)
                                        }
                                        systemVolume = dragVolume
                                    }
                                },
                                interactionSource = volumeInteractionSource,
                                thumb = { Spacer(modifier = Modifier.size(0.dp)) },
                                track = { sliderState ->
                                    PlayerSliderTrack(
                                        sliderState = sliderState,
                                        trackHeight = volHeight,
                                        colors = PlayerSliderColors.getSliderColors(
                                            activeColor = adaptivePrimary.copy(alpha = 0.8f)
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f).height(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.Default.VolumeUp, contentDescription = "Volume Up", tint = adaptiveSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        }
        
        val basePlayerBackdrop = LocalAppBackdrop.current
        val popoverBackdrop = if (playerContentBackdrop != null) {
            rememberCombinedBackdrop(basePlayerBackdrop, playerContentBackdrop)
        } else {
            basePlayerBackdrop
        }
        CompositionLocalProvider(LocalAppBackdrop provides popoverBackdrop) {
            PlayerPopoverOverlay(
                state = popoverHostState,
                forceDarkGlass = playerPopoverForceDark,
                forceLightGlass = !playerPopoverForceDark,
            )
        }

        if (showAudioDeviceBottomSheet) {
            AudioDeviceBottomSheet(onDismiss = { showAudioDeviceBottomSheet = false })
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerV2SeekSection(
    playerConnection: com.convx.music.playback.PlayerConnection,
    state: BottomSheetState,
    castHandler: com.convx.music.playback.CastConnectionHandler?,
    isCasting: Boolean,
    isPlaying: Boolean,
    mediaMetadata: MediaMetadata?,
    sliderStyle: SliderStyle,
    isListenTogetherGuest: Boolean,
    focusActive: Boolean,
    showAudioQualityBadge: Boolean,
    adaptivePrimary: Color,
    adaptiveSecondary: Color,
    sliderPositionState: androidx.compose.runtime.MutableState<Long?>,
    activeTrackHeight: androidx.compose.ui.unit.Dp,
    idleTrackHeight: androidx.compose.ui.unit.Dp,
    trackHeightLabel: String,
    openQualityPopover: (PopoverAnchorRect) -> Unit,
) {
    val castPosition by castHandler?.castPosition?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    val castDuration by castHandler?.castDuration?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    var lastManualSeekTime by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    val isEffectivelyVisible = !state.isCollapsed
    val activePlaying = isPlaying && isEffectivelyVisible

    LaunchedEffect(isPlaying, state.isCollapsed, isCasting) {
        if (!state.isCollapsed && !isCasting) {
            while (isActive) {
                if (sliderPositionState.value == null) {
                    val rawDuration = playerConnection.player.duration
                    position = playerConnection.player.currentPosition.coerceAtLeast(0L)
                    duration = if (rawDuration == C.TIME_UNSET || rawDuration < 0) 0L else rawDuration
                }
                delay(if (isPlaying) 200 else 500)
            }
        }
    }

    LaunchedEffect(isCasting, castPosition, castDuration) {
        if (isCasting && sliderPositionState.value == null && (System.currentTimeMillis() - lastManualSeekTime > 1500)) {
            position = castPosition.coerceAtLeast(0L)
            if (castDuration > 0L) duration = castDuration
        }
    }

    LaunchedEffect(mediaMetadata?.id, state.isCollapsed, isCasting) {
        if (!state.isCollapsed && sliderPositionState.value == null && !isCasting) {
            val rawDuration = playerConnection.player.duration
            position = playerConnection.player.currentPosition.coerceAtLeast(0L)
            duration = if (rawDuration == C.TIME_UNSET || rawDuration < 0) 0L else rawDuration
        }
    }

    val currentPos = sliderPositionState.value ?: position
    val trackInteractionSource = remember { MutableInteractionSource() }
    val isTrackDragged by trackInteractionSource.collectIsDraggedAsState()
    val isTrackPressed by trackInteractionSource.collectIsPressedAsState()
    val isTrackActive = isTrackDragged || isTrackPressed
    val trackHeight by animateDpAsState(
        targetValue = if (isTrackActive) activeTrackHeight else idleTrackHeight,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = trackHeightLabel,
    )

    when (sliderStyle) {
        SliderStyle.DEFAULT -> {
            Slider(
                value = currentPos.toFloat(),
                valueRange = 0f..(if (duration == androidx.media3.common.C.TIME_UNSET) 0f else duration.toFloat()),
                onValueChange = { value ->
                    if (!isListenTogetherGuest) sliderPositionState.value = value.toLong()
                },
                onValueChangeFinished = {
                    if (!isListenTogetherGuest) {
                        sliderPositionState.value?.let { pos ->
                            playerConnection.seekTo(pos)
                            position = pos
                            lastManualSeekTime = System.currentTimeMillis()
                            sliderPositionState.value = null
                        }
                    }
                },
                enabled = !isListenTogetherGuest,
                colors = SliderDefaults.colors(
                    activeTrackColor = adaptivePrimary,
                    inactiveTrackColor = adaptivePrimary.copy(alpha = 0.2f),
                    thumbColor = adaptivePrimary,
                ),
                modifier = Modifier.fillMaxWidth().height(24.dp),
            )
        }
        SliderStyle.WAVY -> {
            WavySlider(
                value = currentPos.toFloat(),
                valueRange = 0f..(if (duration == androidx.media3.common.C.TIME_UNSET) 0f else duration.toFloat()),
                onValueChange = { value ->
                    if (!isListenTogetherGuest) sliderPositionState.value = value.toLong()
                },
                onValueChangeFinished = {
                    if (!isListenTogetherGuest) {
                        sliderPositionState.value?.let { pos ->
                            playerConnection.seekTo(pos)
                            position = pos
                            lastManualSeekTime = System.currentTimeMillis()
                            sliderPositionState.value = null
                        }
                    }
                },
                isPlaying = activePlaying,
                enabled = !isListenTogetherGuest,
                colors = SliderDefaults.colors(
                    activeTrackColor = adaptivePrimary,
                    inactiveTrackColor = adaptivePrimary.copy(alpha = 0.2f),
                    thumbColor = adaptivePrimary,
                ),
                modifier = Modifier.fillMaxWidth().height(24.dp),
            )
        }
        SliderStyle.WAVEFORM -> {
            val waveFraction = rememberPlaybackFraction(playerConnection.player, activePlaying)
            ScrollingWaveformSeekBar(
                progress = {
                    val dragged = sliderPositionState.value
                    when {
                        dragged != null && duration > 0 -> (dragged.toFloat() / duration).coerceIn(0f, 1f)
                        isCasting && duration > 0 -> (position.toFloat() / duration).coerceIn(0f, 1f)
                        else -> waveFraction.value
                    }
                },
                onSeek = { frac ->
                    if (!isListenTogetherGuest && duration > 0) {
                        val targetMs = (frac * duration).toLong().coerceIn(0L, duration)
                        playerConnection.seekTo(targetMs)
                        position = targetMs
                        lastManualSeekTime = System.currentTimeMillis()
                    }
                },
                playedColor = adaptivePrimary,
                trackColor = adaptivePrimary.copy(alpha = 0.2f),
                seed = mediaMetadata?.id?.hashCode() ?: 0,
                modifier = Modifier.fillMaxWidth().height(24.dp),
            )
        }
        SliderStyle.SLIM -> {
            Slider(
                value = currentPos.toFloat(),
                valueRange = 0f..(if (duration == androidx.media3.common.C.TIME_UNSET) 0f else duration.toFloat()),
                onValueChange = { value ->
                    if (!isListenTogetherGuest) {
                        sliderPositionState.value = value.toLong()
                    }
                },
                onValueChangeFinished = {
                    if (!isListenTogetherGuest) {
                        sliderPositionState.value?.let { pos ->
                            playerConnection.seekTo(pos)
                            position = pos
                            lastManualSeekTime = System.currentTimeMillis()
                            sliderPositionState.value = null
                        }
                    }
                },
                enabled = !isListenTogetherGuest,
                interactionSource = trackInteractionSource,
                thumb = { Spacer(modifier = Modifier.size(0.dp)) },
                track = { sliderState ->
                    PlayerSliderTrack(
                        sliderState = sliderState,
                        trackHeight = trackHeight,
                        colors = PlayerSliderColors.getSliderColors(
                            activeColor = adaptivePrimary.copy(alpha = 0.8f),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            makeTimeString(currentPos),
            color = adaptiveSecondary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
        if (!focusActive && showAudioQualityBadge) {
            var qualityAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }
            AudioQualityBadge(
                playerConnection = playerConnection,
                tint = adaptivePrimary,
                isPlaying = activePlaying,
                modifier = Modifier
                    .captureAnchorBounds { qualityAnchor = it }
                    .clickable {
                        qualityAnchor?.let { openQualityPopover(it) }
                    },
            )
        }
        Text(
            "-" + makeTimeString(maxOf(0L, duration - currentPos)),
            color = adaptiveSecondary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

