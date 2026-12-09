/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.player

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.navigation.NavController
import com.convx.music.LocalDatabase
import com.convx.music.LocalListenTogetherManager
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.constants.AutoDjMixingEnabledKey
import com.convx.music.constants.AutoLoadMoreKey
import com.convx.music.constants.ListItemHeight
import com.convx.music.constants.PlayerBackgroundStyle
import com.convx.music.constants.QueueEditLockKey
import com.convx.music.constants.ShowCommentButtonKey
import com.convx.music.constants.SimilarContent
import com.convx.music.constants.UseNewPlayerDesignKey
import com.convx.music.extensions.metadata
import com.convx.music.extensions.move
import com.convx.music.extensions.toMediaItem
import com.convx.music.extensions.toggleRepeatMode
import com.convx.music.listentogether.RoomRole
import com.convx.music.models.MediaMetadata
import com.convx.music.ui.component.ActionPromptDialog
import com.convx.music.ui.component.BottomSheet
import com.convx.music.ui.component.BottomSheetState
import com.convx.music.ui.component.GlassComponent
import com.convx.music.ui.component.LocalBottomSheetPageState
import com.convx.music.ui.component.LocalDialogDarkGlass
import com.convx.music.ui.component.LocalGlassEffectConfig
import com.convx.music.ui.component.LocalMenuState
import com.convx.music.ui.component.LocalPlayerPopoverHost
import com.convx.music.ui.component.MediaMetadataListItem
import com.convx.music.ui.component.PopoverAnchorRect
import com.convx.music.ui.component.SleepTimerDialog
import com.convx.music.ui.component.captureAnchorBounds
import com.convx.music.ui.component.isGlassAllowed
import com.convx.music.ui.component.liquidGlass
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.component.thumbnailPx
import com.convx.music.ui.menu.AddToPlaylistDialog
import com.convx.music.ui.menu.PlayerMenu
import com.convx.music.ui.menu.QueueMenu
import com.convx.music.ui.menu.SelectionMediaMetadataMenu
import com.convx.music.ui.screens.CommentSheet
import com.convx.music.ui.utils.ShowMediaInfo
import com.convx.music.ui.utils.fadingEdge
import com.convx.music.ui.utils.pressWobble
import com.convx.music.utils.listItemShape
import com.convx.music.utils.makeTimeString
import com.convx.music.utils.rememberPreference
import com.music.innertube.YouTube
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.bluetooth.BluetoothDevice
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.convx.music.vivimusic.isBluetoothHeadphoneConnected
import com.convx.music.vivimusic.AudioDeviceBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import android.widget.Toast
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size as CoilSize
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("UnrememberedMutableState")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun QueuePage(
    playerBottomSheetState: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
    onBackgroundColor: Color,
    TextBackgroundColor: Color,
    textButtonColor: Color,
    iconButtonColor: Color,
    pureBlack: Boolean = false,
    showInlineLyrics: Boolean = false,
    playerBackground: PlayerBackgroundStyle = PlayerBackgroundStyle.DEFAULT,
    onToggleLyrics: () -> Unit = {},
    controlsVisible: Boolean = true,
    onControlsVisibilityChange: ((Boolean) -> Unit)? = null,
) {
    Queue(
        state = null,
        playerBottomSheetState = playerBottomSheetState,
        navController = navController,
        modifier = modifier,
        background = background,
        onBackgroundColor = onBackgroundColor,
        TextBackgroundColor = TextBackgroundColor,
        textButtonColor = textButtonColor,
        iconButtonColor = iconButtonColor,
        pureBlack = pureBlack,
        showInlineLyrics = showInlineLyrics,
        playerBackground = playerBackground,
        onToggleLyrics = onToggleLyrics,
        isSheet = false,
        controlsVisible = controlsVisible,
        onControlsVisibilityChange = onControlsVisibilityChange,
    )
}

@SuppressLint("UnrememberedMutableState")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Queue(
    state: BottomSheetState? = null,
    playerBottomSheetState: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    background: Color,
    onBackgroundColor: Color,
    TextBackgroundColor: Color,
    textButtonColor: Color,
    iconButtonColor: Color,
    pureBlack: Boolean,
    showInlineLyrics: Boolean,
    playerBackground: PlayerBackgroundStyle = PlayerBackgroundStyle.DEFAULT,
    onToggleLyrics: () -> Unit = {},
    isSheet: Boolean = state != null,
    controlsVisible: Boolean = true,
    onControlsVisibilityChange: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboard.current
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    var showAudioDeviceBottomSheet by remember { mutableStateOf(false) }

    val isBluetoothConnected by produceState(initialValue = isBluetoothHeadphoneConnected(context)) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                value = isBluetoothHeadphoneConnected(context)
            }
        }

        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            object : android.media.AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    value = isBluetoothHeadphoneConnected(context)
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) {
                    value = isBluetoothHeadphoneConnected(context)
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
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }

        awaitDispose {
            context.unregisterReceiver(receiver)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && callback != null) {
                audioManager.unregisterAudioDeviceCallback(callback)
            }
        }
    }

    // Listen Together state (reactive)
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsState(initial = com.convx.music.listentogether.RoomRole.NONE)
    // See Player.kt: gated on control mode, not on role.
    val canControlTogether = listenTogetherManager?.canControl?.collectAsState(initial = true)
    val isListenTogetherGuest = canControlTogether?.value == false

    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val repeatMode by playerConnection.repeatMode.collectAsState()

    val currentWindowIndex by playerConnection.currentWindowIndex.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val shuffleModeEnabled by playerConnection.shuffleModeEnabled.collectAsState()

    val currentFormat by playerConnection.currentFormat.collectAsState(initial = null)

    val selectedSongs = remember { mutableStateListOf<MediaMetadata>() }
    val selectedItems = remember { mutableStateListOf<Timeline.Window>() }

    // Cast state - safely access castConnectionHandler to prevent crashes during service lifecycle changes
    val castHandler by playerConnection.service.castConnectionHandlerFlow.collectAsState()
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castIsPlaying by castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<Int>, Int>(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }
    if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    var locked by rememberPreference(QueueEditLockKey, defaultValue = true)

    val (useNewPlayerDesign, onUseNewPlayerDesignChange) = rememberPreference(
        UseNewPlayerDesignKey,
        defaultValue = false
    )
    val (showCommentButton) = rememberPreference(
        ShowCommentButtonKey,
        defaultValue = true
    )

    val snackbarHostState = remember { SnackbarHostState() }
    var dismissJob: Job? by remember { mutableStateOf(null) }

    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var sleepTimerValue by remember { mutableFloatStateOf(30f) }
    val sleepTimerEnabled = remember(
        playerConnection.service.sleepTimer.triggerTime,
        playerConnection.service.sleepTimer.pauseWhenSongEnd
    ) {
        playerConnection.service.sleepTimer.isActive
    }
    var sleepTimerTimeLeft by remember { mutableLongStateOf(0L) }
    var showCommentSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(
        sleepTimerEnabled,
        playerConnection.service.sleepTimer.triggerTime,
        playerConnection.service.sleepTimer.pauseWhenSongEnd,
    ) {
        if (sleepTimerEnabled) {
            while (isActive) {
                sleepTimerTimeLeft = playerConnection.service.sleepTimer.displayRemainingMs(
                    playerDurationMs = playerConnection.player.duration,
                    playerPositionMs = playerConnection.player.currentPosition,
                )
                delay(1000L)
            }
        } else {
            sleepTimerTimeLeft = 0L
        }
    }

    if (isSheet && state != null) {
        BottomSheet(
            state = state,
            modifier = modifier,
        background = {
            Box(Modifier.fillMaxSize().background(Color.Unspecified))
        },
        collapsedContent = {
            if (useNewPlayerDesign) {
                // New design
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 30.dp, vertical = 12.dp)
                        .windowInsetsPadding(
                            WindowInsets.systemBars.only(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                            ),
                        ),
                ) {
                    val buttonSize = 42.dp
                    val iconSize = 24.dp
                    val queueShape = RoundedCornerShape(
                        topStart = 50.dp, bottomStart = 50.dp,
                        topEnd = 3.dp, bottomEnd = 3.dp
                    )
                    val middleShape = RoundedCornerShape(3.dp)
                    val repeatShape = RoundedCornerShape(
                        topStart = 3.dp, bottomStart = 3.dp,
                        topEnd = 50.dp, bottomEnd = 50.dp
                    )

//                    Spacer(modifier = Modifier.weight(1f))

                    PlayerQueueButton(
                        icon = R.drawable.queue_music,
                        onClick = { state?.expandSoft() },
                        isActive = false,
                        shape = queueShape,
                        modifier = Modifier.size(buttonSize),
                        textButtonColor = textButtonColor,
                        iconButtonColor = iconButtonColor,
                        iconSize = iconSize,
                        textBackgroundColor = TextBackgroundColor,
                        playerBackground = playerBackground
                    )

                    PlayerQueueButton(
                        icon = R.drawable.bedtime,
                        onClick = {
                            showSleepTimerDialog = true
                        },
                        isActive = sleepTimerEnabled,
                        enabled = !isListenTogetherGuest,
                        shape = middleShape,
                        modifier = Modifier.size(buttonSize),
                        textButtonColor = textButtonColor,
                        iconButtonColor = iconButtonColor,
                        text = if (sleepTimerEnabled) makeTimeString(sleepTimerTimeLeft) else null,
                        iconSize = iconSize,
                        textBackgroundColor = TextBackgroundColor,
                        playerBackground = playerBackground
                    )

                    PlayerQueueButton(
                        icon = R.drawable.lyrics,
                        activeIcon = R.drawable.lyrics_active,
                        onClick = { onToggleLyrics() },
                        isActive = showInlineLyrics,
                        shape = middleShape,
                        modifier = Modifier.size(buttonSize),
                        textButtonColor = textButtonColor,
                        iconButtonColor = iconButtonColor,
                        iconSize = iconSize,
                        textBackgroundColor = TextBackgroundColor,
                        playerBackground = playerBackground
                    )

                    if (showCommentButton) {
                        PlayerQueueButton(
                            icon = R.drawable.chat_msg,
                            onClick = { showCommentSheet = true },
                            isActive = showCommentSheet,
                            shape = middleShape,
                            modifier = Modifier.size(buttonSize),
                            textButtonColor = textButtonColor,
                            iconButtonColor = iconButtonColor,
                            iconSize = iconSize,
                            textBackgroundColor = TextBackgroundColor,
                            playerBackground = playerBackground
                        )
                    }

                    val shuffleModeEnabledInside by playerConnection.shuffleModeEnabled.collectAsState()
                    PlayerQueueButton(
                        icon = R.drawable.shuffle,
                        onClick = {
                            val nextShuffle = !playerConnection.player.shuffleModeEnabled
                            val scrollTarget = (if (!nextShuffle) currentWindowIndex else 0).coerceAtLeast(0)
                            playerConnection.player.shuffleModeEnabled = nextShuffle
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(scrollTarget)
                            }
                        },
                        isActive = shuffleModeEnabledInside,
                        enabled = !isListenTogetherGuest,
                        shape = middleShape,
                        modifier = Modifier.size(buttonSize),
                        textButtonColor = textButtonColor,
                        iconButtonColor = iconButtonColor,
                        iconSize = iconSize,
                        textBackgroundColor = TextBackgroundColor,
                        playerBackground = playerBackground
                    )


                    PlayerQueueButton(
                        icon = when (repeatMode) {
                            Player.REPEAT_MODE_ALL -> R.drawable.repeat
                            Player.REPEAT_MODE_ONE -> R.drawable.repeat_one
                            else -> R.drawable.repeat
                        },
                        onClick = {
                            playerConnection.player.toggleRepeatMode()
                        },
                        isActive = repeatMode != Player.REPEAT_MODE_OFF,
                        enabled = !isListenTogetherGuest,
                        shape = repeatShape,
                        modifier = Modifier.size(buttonSize),
                        textButtonColor = textButtonColor,
                        iconButtonColor = iconButtonColor,
                        iconSize = iconSize,
                        textBackgroundColor = TextBackgroundColor,
                        playerBackground = playerBackground
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Box(
                        modifier = Modifier
                            .size(buttonSize)
                            .clip(CircleShape)
                            .background(textButtonColor)
                            .clickable {
                                menuState.show {
                                    PlayerMenu(
                                        mediaMetadata = mediaMetadata,
                                        navController = navController,
                                        playerBottomSheetState = playerBottomSheetState,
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
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.more_vert),
                            contentDescription = null,
                            modifier = Modifier.size(iconSize),
                            tint = iconButtonColor
                        )
                    }
                }
            } else {
                // Old design
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 30.dp, vertical = 12.dp)
                        .windowInsetsPadding(
                            WindowInsets.systemBars
                                .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        ),
                ) {
                    // Weighted so the flanking buttons' unequal widths (40dp queue
                    // icon vs 60dp lyrics icon) can't push the middle speaker/sleep
                    // timer pair off true row-center — SpaceBetween alone distributes
                    // equal gaps, not equal-width halves, so the asymmetry showed up
                    // as the middle pair reading visibly off-center.
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    TextButton(
                        onClick = { state?.expandSoft() },
                        modifier = Modifier.wrapContentWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.queue_music),
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                                tint = TextBackgroundColor
                            )
//                            Spacer(modifier = Modifier.width(6.dp))
//                            Text(
//                                text = stringResource(id = R.string.queue),
//                                color = TextBackgroundColor,
//                                maxLines = 1,
//                                overflow = TextOverflow.Ellipsis,
//                                textAlign = TextAlign.Center,
//                                modifier = Modifier.basicMarquee()
//                            )
                        }
                    }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        modifier = Modifier.width(120.dp)
                    ) {
                        ToggleButton(
                            checked = false,
                            onCheckedChange = {
                                showAudioDeviceBottomSheet = true
                            },
                            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                            modifier = Modifier
                                .height(56.dp)
                                .weight(1f),
                            colors = ToggleButtonDefaults.toggleButtonColors(
                                containerColor = TextBackgroundColor.copy(alpha = 0.2f),
                                contentColor = TextBackgroundColor,
                                checkedContainerColor = TextBackgroundColor.copy(alpha = 0.4f),
                                checkedContentColor = TextBackgroundColor
                            )
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isBluetoothConnected) R.drawable.headset_applemusic else R.drawable.speaker_apple
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        ToggleButton(
                            checked = sleepTimerEnabled,
                            onCheckedChange = {
                                if (!isListenTogetherGuest) {
                                    showSleepTimerDialog = true
                                }
                            },
                            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                            modifier = Modifier
                                .height(56.dp)
                                .weight(1f),
                            colors = ToggleButtonDefaults.toggleButtonColors(
                                containerColor = TextBackgroundColor.copy(alpha = 0.2f),
                                contentColor = TextBackgroundColor,
                                checkedContainerColor = TextBackgroundColor.copy(alpha = 0.4f),
                                checkedContentColor = TextBackgroundColor
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.timer),
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp)
                                )
                                if (sleepTimerEnabled) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = makeTimeString(sleepTimerTimeLeft),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextBackgroundColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    TextButton(
                        onClick = {
                            onToggleLyrics()
                        },
                        modifier = Modifier.wrapContentWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.lyrics),
                                contentDescription = null,
                                modifier = Modifier.size(60.dp),
                                tint = TextBackgroundColor
                            )
//                            Spacer(modifier = Modifier.width(6.dp))
//                            Text(
//                                text = stringResource(R.string.lyrics),
//                                color = TextBackgroundColor,
//                                maxLines = 1,
//                                overflow = TextOverflow.Ellipsis,
//                                textAlign = TextAlign.Center,
//                                modifier = Modifier.basicMarquee()
//                            )
                        }
                    }
                    }
                }
            }
            if (showAudioDeviceBottomSheet) {
                AudioDeviceBottomSheet(onDismiss = { showAudioDeviceBottomSheet = false })
            }

            if (showSleepTimerDialog) {
                SleepTimerDialog(
                    onDismiss = { showSleepTimerDialog = false }
                )
            }
        },
    ) {
        QueueMainContent(
            lazyListState = lazyListState,
            state = state,
            playerBottomSheetState = playerBottomSheetState,
            navController = navController,
            background = background,
            onBackgroundColor = onBackgroundColor,
            TextBackgroundColor = TextBackgroundColor,
            textButtonColor = textButtonColor,
            iconButtonColor = iconButtonColor,
            pureBlack = pureBlack,
            showInlineLyrics = showInlineLyrics,
            playerBackground = playerBackground,
            onToggleLyrics = onToggleLyrics,
            isSheet = true,
            controlsVisible = controlsVisible,
            onControlsVisibilityChange = onControlsVisibilityChange,
        )
    }
} else {
    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        QueueMainContent(
            lazyListState = lazyListState,
            state = null,
            playerBottomSheetState = playerBottomSheetState,
            navController = navController,
            background = background,
            onBackgroundColor = onBackgroundColor,
            TextBackgroundColor = TextBackgroundColor,
            textButtonColor = textButtonColor,
            iconButtonColor = iconButtonColor,
            pureBlack = pureBlack,
            showInlineLyrics = showInlineLyrics,
            playerBackground = playerBackground,
            onToggleLyrics = onToggleLyrics,
            isSheet = false,
            controlsVisible = controlsVisible,
            onControlsVisibilityChange = onControlsVisibilityChange,
        )
    }
}

    if (showCommentSheet) {
        CommentSheet(
            videoId = mediaMetadata?.id ?: "",
            onDismiss = { showCommentSheet = false }
        )
    }
}

@SuppressLint("UnrememberedMutableState")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.QueueMainContent(
    lazyListState: LazyListState,
    state: BottomSheetState?,
    playerBottomSheetState: BottomSheetState,
    navController: NavController,
    background: Color,
    onBackgroundColor: Color,
    TextBackgroundColor: Color,
    textButtonColor: Color,
    iconButtonColor: Color,
    pureBlack: Boolean,
    showInlineLyrics: Boolean,
    playerBackground: PlayerBackgroundStyle,
    onToggleLyrics: () -> Unit,
    isSheet: Boolean,
    controlsVisible: Boolean = true,
    onControlsVisibilityChange: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboard.current
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val popoverHost = LocalPlayerPopoverHost.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val repeatMode by playerConnection.repeatMode.collectAsState()
    val currentWindowIndex by playerConnection.currentWindowIndex.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val shuffleModeEnabled by playerConnection.shuffleModeEnabled.collectAsState()
    val currentFormat by playerConnection.currentFormat.collectAsState(initial = null)
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsState(initial = com.convx.music.listentogether.RoomRole.NONE)
    val canControlTogether = listenTogetherManager?.canControl?.collectAsState(initial = true)
    val isListenTogetherGuest = canControlTogether?.value == false
    var autoLoadMore by rememberPreference(AutoLoadMoreKey, defaultValue = true)
    var similarContent by rememberPreference(SimilarContent, defaultValue = true)
    var autoDjEnabled by rememberPreference(AutoDjMixingEnabledKey, defaultValue = false)
    var crossfadeEnabled by rememberPreference(com.convx.music.constants.CrossfadeEnabledKey, defaultValue = false)
    val isAutoplayEnabled = autoLoadMore || similarContent
    var queueItemForPlaylistDialog by remember { mutableStateOf<MediaMetadata?>(null) }

    queueItemForPlaylistDialog?.let { selectedMeta ->
        androidx.compose.runtime.CompositionLocalProvider(LocalDialogDarkGlass provides true) {
            AddToPlaylistDialog(
                isVisible = true,
                onGetSong = {
                    database.withTransaction {
                        insert(selectedMeta)
                    }
                    listOf(selectedMeta.id)
                },
                onDismiss = { queueItemForPlaylistDialog = null },
            )
        }
    }

    val latestControlsVisible by rememberUpdatedState(controlsVisible)
    val latestOnControlsVisibilityChange by rememberUpdatedState(onControlsVisibilityChange)

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            Triple(
                lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset == 0,
                lazyListState.canScrollForward,
                lazyListState.canScrollBackward,
            )
        }
            .distinctUntilChanged()
            .collect { (atTop, canForward, canBackward) ->
                if (atTop || (!canForward && !canBackward)) {
                    latestOnControlsVisibilityChange?.invoke(true)
                }
            }
    }
    val castHandler by playerConnection.service.castConnectionHandlerFlow.collectAsState()
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castIsPlaying by castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<Int>, Int>(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }
    if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    var locked by rememberPreference(QueueEditLockKey, defaultValue = true)
    val snackbarHostState = remember { SnackbarHostState() }
    var dismissJob: Job? by remember { mutableStateOf(null) }

    val queueTitle by playerConnection.queueTitle.collectAsState()
        val queueWindows by playerConnection.queueWindows.collectAsState()
        val automix by playerConnection.service.automixItems.collectAsState()
        val mutableQueueWindows = remember { mutableStateListOf<Timeline.Window>() }
        val queueLength =
            remember(queueWindows) {
                queueWindows.sumOf { it.mediaItem.metadata?.duration ?: 0 }
            }

        val headerItems = 1
        var dragInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }

        val currentPlayingUid = remember(currentWindowIndex, queueWindows) {
            if (currentWindowIndex in queueWindows.indices) {
                queueWindows[currentWindowIndex].uid
            } else null
        }

        val reorderableState = rememberReorderableLazyListState(
            lazyListState = lazyListState,
            scrollThresholdPadding = WindowInsets.systemBars.add(
                WindowInsets(
                    top = ListItemHeight,
                    bottom = ListItemHeight
                )
            ).asPaddingValues()
        ) { from, to ->
            if (mutableQueueWindows.isEmpty()) return@rememberReorderableLazyListState
            val currentDragInfo = dragInfo
            dragInfo = if (currentDragInfo == null) {
                from.index to to.index
            } else {
                currentDragInfo.first to to.index
            }

            val safeFrom = (from.index - headerItems).coerceIn(0, mutableQueueWindows.lastIndex)
            val safeTo = (to.index - headerItems).coerceIn(0, mutableQueueWindows.lastIndex)

            mutableQueueWindows.move(safeFrom, safeTo)
        }

        LaunchedEffect(reorderableState.isAnyItemDragging) {
            if (!reorderableState.isAnyItemDragging) {
                // Cleared up front, not after the commit below: if queueWindows
                // shrank between drag-start and drag-end (coerceIn on an empty
                // list throws) or the move otherwise fails, leaving dragInfo set
                // would make the NEXT drag's onMove silently reuse this stale
                // "from" index instead of the new gesture's real one — read as
                // the reorder getting stuck.
                val info = dragInfo
                dragInfo = null
                if (info != null && queueWindows.isNotEmpty()) {
                    val (from, to) = info
                    val safeFrom = (from - headerItems).coerceIn(0, queueWindows.lastIndex)
                    val safeTo = (to - headerItems).coerceIn(0, queueWindows.lastIndex)

                    if (!playerConnection.player.shuffleModeEnabled) {
                        playerConnection.player.moveMediaItem(safeFrom, safeTo)
                    } else {
                        playerConnection.player.setShuffleOrder(
                            DefaultShuffleOrder(
                                queueWindows.map { it.firstPeriodIndex }
                                    .toMutableList()
                                    .move(safeFrom, safeTo)
                                    .toIntArray(),
                                System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        }

        LaunchedEffect(queueWindows) {
            mutableQueueWindows.apply {
                clear()
                addAll(queueWindows)
            }
        }

        LaunchedEffect(mutableQueueWindows, currentWindowIndex) {
            if (currentWindowIndex != -1) {
                lazyListState.scrollToItem(currentWindowIndex)
            }
        }

        CompositionLocalProvider(
            LocalContentColor provides TextBackgroundColor
        ) {
            Column(
                modifier =
                Modifier
                    .fillMaxSize()
                    .background(background),
            ) {
            Column(
                modifier =
                Modifier
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { }
                    .then(
                        if (isSheet) {
                            Modifier.windowInsetsPadding(
                                WindowInsets.systemBars
                                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            )
                        } else {
                            Modifier.windowInsetsPadding(
                                WindowInsets.systemBars
                                    .only(WindowInsetsSides.Horizontal),
                            )
                        }
                    ),
            ) {
                if (isSheet) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val sheetThumbPx = thumbnailPx(48.dp)
                        val sheetThumbRequest = remember(context, mediaMetadata?.thumbnailUrl, sheetThumbPx) {
                            ImageRequest.Builder(context)
                                .data(mediaMetadata?.thumbnailUrl)
                                .size(CoilSize(sheetThumbPx, sheetThumbPx))
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = sheetThumbRequest,
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )

                        Spacer(Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mediaMetadata?.title.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                color = TextBackgroundColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = mediaMetadata?.artists?.joinToString { it.name }.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextBackgroundColor.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val likeDescription = if (currentSong?.song?.liked == true) stringResource(R.string.action_remove_like) else stringResource(R.string.action_like)
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                            tooltip = { PlainTooltip { Text(likeDescription) } },
                            state = rememberTooltipState(),
                        ) {
                            FilledTonalIconButton(
                                onClick = playerConnection::toggleLike,
                                modifier = Modifier.padding(end = 8.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = TextBackgroundColor.copy(alpha = 0.12f),
                                    contentColor = TextBackgroundColor
                                )
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (currentSong?.song?.liked == true) R.drawable.favorite
                                        else R.drawable.favorite_border
                                    ),
                                    contentDescription = likeDescription,
                                    tint = if (currentSong?.song?.liked == true) MaterialTheme.colorScheme.error else TextBackgroundColor
                                )
                            }
                        }

                        val moreDescription = stringResource(R.string.more_options)
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                            tooltip = { PlainTooltip { Text(moreDescription) } },
                            state = rememberTooltipState(),
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    menuState.show {
                                        PlayerMenu(
                                            mediaMetadata = mediaMetadata,
                                            navController = navController,
                                            playerBottomSheetState = playerBottomSheetState,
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
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = TextBackgroundColor.copy(alpha = 0.12f),
                                    contentColor = TextBackgroundColor
                                )
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.more_vert),
                                    contentDescription = moreDescription,
                                    tint = TextBackgroundColor
                                )
                            }
                        }
                    }
                }

                val glassConfig = LocalGlassEffectConfig.current
                val usePillGlass = !isSheet && isGlassAllowed() && glassConfig.isEnabledFor(GlassComponent.PLAYER)
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QueueModePill(
                        active = shuffleModeEnabled,
                        enabled = !isListenTogetherGuest,
                        useGlass = usePillGlass,
                        contentBaseColor = TextBackgroundColor,
                        onClick = {
                            val nextShuffle = !playerConnection.player.shuffleModeEnabled
                            val scrollTarget = (if (!nextShuffle) currentWindowIndex else 0).coerceAtLeast(0)
                            playerConnection.player.shuffleModeEnabled = nextShuffle
                            coroutineScope.launch {
                                lazyListState.animateScrollToItem(scrollTarget)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { tint ->
                        Icon(
                            painter = painterResource(R.drawable.shuffle),
                            contentDescription = stringResource(R.string.shuffle),
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    val repeatTooltip = when (repeatMode) {
                        Player.REPEAT_MODE_ALL -> stringResource(R.string.repeat_mode_all)
                        Player.REPEAT_MODE_ONE -> stringResource(R.string.repeat_mode_one)
                        else -> stringResource(R.string.repeat_mode_off)
                    }
                    QueueModePill(
                        active = repeatMode != Player.REPEAT_MODE_OFF,
                        enabled = !isListenTogetherGuest,
                        useGlass = usePillGlass,
                        contentBaseColor = TextBackgroundColor,
                        onClick = {
                            playerConnection.player.toggleRepeatMode()
                        },
                        modifier = Modifier.weight(1f),
                    ) { tint ->
                        Icon(
                            painter = painterResource(
                                when (repeatMode) {
                                    Player.REPEAT_MODE_ALL -> R.drawable.repeat
                                    Player.REPEAT_MODE_ONE -> R.drawable.repeat_one
                                    else -> R.drawable.repeat
                                }
                            ),
                            contentDescription = repeatTooltip,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    QueueModePill(
                        active = isAutoplayEnabled,
                        enabled = !isListenTogetherGuest,
                        useGlass = usePillGlass,
                        contentBaseColor = TextBackgroundColor,
                        onClick = {
                            val nextState = !isAutoplayEnabled
                            autoLoadMore = nextState
                            similarContent = nextState
                        },
                        modifier = Modifier.weight(1f),
                    ) { tint ->
                        Icon(
                            imageVector = Icons.Rounded.AllInclusive,
                            contentDescription = stringResource(R.string.auto_load_more),
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    val automixDesc = stringResource(R.string.popover_automix)
                    QueueModePill(
                        active = autoDjEnabled && crossfadeEnabled,
                        enabled = !isListenTogetherGuest,
                        useGlass = usePillGlass,
                        contentBaseColor = TextBackgroundColor,
                        onClick = {
                            val nextAutoMix = !(autoDjEnabled && crossfadeEnabled)
                            autoDjEnabled = nextAutoMix
                            if (nextAutoMix) {
                                crossfadeEnabled = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { tint ->
                        Icon(
                            painter = painterResource(R.drawable.ic_automix),
                            contentDescription = automixDesc,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }


                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.continue_playing),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextBackgroundColor
                        )
                        Text(
                            text = stringResource(R.string.next_in_queue),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBackgroundColor.copy(alpha = 0.7f)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val radioDescription = stringResource(R.string.start_an_radio)
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                            tooltip = { PlainTooltip { Text(radioDescription) } },
                            state = rememberTooltipState(),
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    Toast.makeText(context, context.getString(R.string.starting_radio), Toast.LENGTH_SHORT).show()
                                    playerConnection.startRadioSeamlessly()
                                },
                                enabled = !isListenTogetherGuest,
                                modifier = Modifier.size(38.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = TextBackgroundColor.copy(alpha = 0.14f),
                                    contentColor = TextBackgroundColor,
                                )
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.radio),
                                    contentDescription = radioDescription,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        val lockDescription = if (locked) stringResource(R.string.unlock_queue) else stringResource(R.string.lock_queue)
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                            tooltip = { PlainTooltip { Text(lockDescription) } },
                            state = rememberTooltipState(),
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    locked = !locked
                                },
                                modifier = Modifier.size(38.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (locked) {
                                        TextBackgroundColor.copy(alpha = 0.35f)
                                    } else {
                                        TextBackgroundColor.copy(alpha = 0.12f)
                                    },
                                    contentColor = TextBackgroundColor
                                )
                            ) {
                                AnimatedContent(
                                    targetState = locked,
                                    transitionSpec = {
                                        (scaleIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn()) togetherWith
                                                (scaleOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut())
                                    },
                                    label = "QueueLockAnimation"
                                ) { isLocked ->
                                    Icon(
                                        painter = painterResource(if (isLocked) R.drawable.lock else R.drawable.lock_open),
                                        contentDescription = lockDescription,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.n_song,
                                    queueWindows.size,
                                    queueWindows.size
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextBackgroundColor.copy(alpha = 0.7f)
                            )
                            Text(
                                text = makeTimeString(queueLength * 1000L),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextBackgroundColor.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = inSelectMode,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    val selectedSongs = remember(selection.toList(), mutableQueueWindows) {
                        mutableQueueWindows.filter { it.uid.hashCode() in selection }
                            .mapNotNull { it.mediaItem.metadata }
                    }
                    val selectedItems = remember(selection.toList(), mutableQueueWindows) {
                        mutableQueueWindows.filter { it.uid.hashCode() in selection }
                    }
                    val count = selection.size
                    Row(
                        modifier =
                        Modifier
                            .height(48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onExitSelectionMode,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = null,
                            )
                        }
                        Text(
                            text = pluralStringResource(R.plurals.n_selected, count, count),
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = count == mutableQueueWindows.size && count > 0,
                            onCheckedChange = {
                                if (count == mutableQueueWindows.size) {
                                    selection.clear()
                                } else {
                                    selection.clear()
                                    mutableQueueWindows.forEach {
                                        val uidKey = it.uid.hashCode()
                                        if (uidKey !in selection) {
                                            selection.add(uidKey)
                                        }
                                    }
                                }
                            }
                        )
                        IconButton(
                            enabled = count > 0,
                            onClick = {
                                menuState.show {
                                    SelectionMediaMetadataMenu(
                                        songSelection = selectedSongs,
                                        onDismiss = menuState::dismiss,
                                        clearAction = onExitSelectionMode,
                                        currentItems = selectedItems,
                                    )
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.more_vert),
                                contentDescription = null,
                                tint = LocalContentColor.current,
                            )
                        }
                    }
                }
            }

            val queueScrollConnection = remember(state, isSheet, onControlsVisibilityChange) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (
                            source == NestedScrollSource.UserInput &&
                            onControlsVisibilityChange != null &&
                            abs(available.y) > 0.5f
                        ) {
                            val next = resolveQueueControlsVisible(
                                currentlyVisible = latestControlsVisible,
                                canScrollForward = lazyListState.canScrollForward,
                                canScrollBackward = lazyListState.canScrollBackward,
                                firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                                firstVisibleItemScrollOffset = lazyListState.firstVisibleItemScrollOffset,
                                userScrollDeltaY = available.y,
                            )
                            if (next != latestControlsVisible) {
                                latestOnControlsVisibilityChange?.invoke(next)
                            }
                        }
                        return if (isSheet && state != null) {
                            state.preUpPostDownNestedScrollConnection.onPreScroll(available, source)
                        } else {
                            Offset.Zero
                        }
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset = if (isSheet && state != null) {
                        state.preUpPostDownNestedScrollConnection.onPostScroll(consumed, available, source)
                    } else {
                        Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity = if (isSheet && state != null) {
                        state.preUpPostDownNestedScrollConnection.onPreFling(available)
                    } else {
                        Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                        if (isSheet && state != null) {
                            state.preUpPostDownNestedScrollConnection.onPostFling(consumed, available)
                        } else {
                            Velocity.Zero
                        }
                }
            }

            Box(modifier = Modifier.weight(1f).clipToBounds()) {
                LazyColumn(
                    state = lazyListState,
                    contentPadding =
                        WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                            .add(
                                WindowInsets(
                                    top = 8.dp,
                                    bottom = if (isSheet) ListItemHeight + 8.dp else 40.dp,
                                ),
                            ).asPaddingValues(),
                    modifier = Modifier
                        .fillMaxSize()
                        .fadingEdge(top = 12.dp, bottom = 80.dp)
                        .nestedScroll(queueScrollConnection)
                ) {
                    item(key = "queue_top_spacer") {
                        Spacer(
                            modifier =
                                Modifier
                                    .animateContentSize()
                                    .height(if (inSelectMode) 48.dp else 0.dp),
                        )
                    }

                    itemsIndexed(
                        items = mutableQueueWindows,
                        key = { _, item -> item.uid.hashCode() },
                        contentType = { _, _ -> "queue_item" },
                    ) { index, window ->
                        ReorderableItem(
                            state = reorderableState,
                            key = window.uid.hashCode(),
                        ) {
                            val currentItem by rememberUpdatedState(window)
                            val isActive = window.uid == currentPlayingUid
                            val dismissBoxState =
                                rememberSwipeToDismissBoxState(
                                    positionalThreshold = { totalDistance -> totalDistance }
                                )

                            var processedDismiss by remember { mutableStateOf(false) }
                            LaunchedEffect(dismissBoxState.currentValue) {
                                val dv = dismissBoxState.currentValue
                                if (!processedDismiss && !isListenTogetherGuest && (
                                            dv == SwipeToDismissBoxValue.StartToEnd ||
                                                    dv == SwipeToDismissBoxValue.EndToStart
                                            )
                                ) {
                                    processedDismiss = true
                                    val removeIdx = currentItem.firstPeriodIndex
                                    if (isValidQueueIndex(removeIdx, playerConnection.player.mediaItemCount)) {
                                        playerConnection.player.removeMediaItem(removeIdx)
                                        dismissJob?.cancel()
                                        dismissJob = coroutineScope.launch {
                                            val snackbarResult = snackbarHostState.showSnackbar(
                                                message = context.getString(
                                                    R.string.removed_song_from_playlist,
                                                    currentItem.mediaItem.metadata?.title,

                                                ),
                                                actionLabel = context.getString(R.string.undo),
                                                duration = SnackbarDuration.Short,
                                            )
                                            if (snackbarResult == SnackbarResult.ActionPerformed) {
                                                playerConnection.player.addMediaItem(currentItem.mediaItem)
                                                val addedIndex = playerConnection.player.mediaItemCount - 1
                                                if (addedIndex >= 0) {
                                                    val targetIndex = removeIdx.coerceIn(0, addedIndex)
                                                    if (addedIndex != targetIndex) {
                                                        playerConnection.player.moveMediaItem(
                                                            addedIndex,
                                                            targetIndex,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (dv == SwipeToDismissBoxValue.Settled) {
                                    processedDismiss = false
                                }
                            }

                            val uidKey = window.uid.hashCode()
                            val onCheckedChange: (Boolean) -> Unit = {
                                if (it) {
                                    if (uidKey !in selection) selection.add(uidKey)
                                } else {
                                    selection.remove(uidKey)
                                }
                            }

                            val itemMetadata = window.mediaItem.metadata ?: return@ReorderableItem
                            val content: @Composable () -> Unit = {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.animateItem(),
                                ) {
                                    MediaMetadataListItem(
                                        mediaMetadata = itemMetadata,
                                        isSelected = false,
                                        isActive = isActive,
                                        isPlaying = isPlaying && isActive,
                                        shape = listItemShape(index, mutableQueueWindows.size),
                                        flat = true,
                                        titleColor = TextBackgroundColor,
                                        subtitleColor = TextBackgroundColor.copy(alpha = 0.7f),
                                        trailingContent = {
                                            if (inSelectMode) {
                                                Checkbox(
                                                    checked = uidKey in selection,
                                                    onCheckedChange = onCheckedChange
                                                )
                                            } else {
                                                if (!isListenTogetherGuest) {
                                                    val itemMenuAnchorRef = remember { arrayOfNulls<PopoverAnchorRect>(1) }
                                                    val openFullQueueMenu = {
                                                        menuState.show {
                                                            QueueMenu(
                                                                mediaMetadata = itemMetadata,
                                                                navController = navController,
                                                                playerBottomSheetState = playerBottomSheetState,
                                                                onShowDetailsDialog = {
                                                                    window.mediaItem.mediaId.let {
                                                                        bottomSheetPageState.show {
                                                                            ShowMediaInfo(it)
                                                                        }
                                                                    }
                                                                },
                                                                onDismiss = menuState::dismiss,
                                                            )
                                                        }
                                                    }
                                                    IconButton(
                                                        modifier = Modifier.captureAnchorBounds { itemMenuAnchorRef[0] = it },
                                                        onClick = {
                                                            val anchor = itemMenuAnchorRef[0]
                                                            val meta = window.mediaItem.metadata
                                                            if (popoverHost != null && anchor != null && meta != null) {
                                                                val firstArtistId = meta.artists.firstOrNull()?.id
                                                                val albumId = meta.album?.id
                                                                popoverHost.show(anchor) { dismiss ->
                                                                    QueueItemQuickPopoverContent(
                                                                        mediaMetadata = meta,
                                                                        canRemoveFromQueue = !locked,
                                                                        onPlayNext = {
                                                                            playerConnection.playNext(meta.toMediaItem())
                                                                        },
                                                                        onAddToPlaylist = {
                                                                            queueItemForPlaylistDialog = meta
                                                                        },
                                                                        onOpenArtist = firstArtistId?.let { artistId ->
                                                                            {
                                                                                navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                                                                                playerBottomSheetState.collapseSoft()
                                                                            }
                                                                        },
                                                                        onSelectArtist = { artistId ->
                                                                            navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                                                                            playerBottomSheetState.collapseSoft()
                                                                        },
                                                                        onOpenAlbum = albumId?.let { id ->
                                                                            {
                                                                                navController.navigate("album/${android.net.Uri.encode(id)}")
                                                                                playerBottomSheetState.collapseSoft()
                                                                            }
                                                                        },
                                                                        onShowDetails = {
                                                                            bottomSheetPageState.show {
                                                                                ShowMediaInfo(meta.id)
                                                                            }
                                                                        },
                                                                        onRemoveFromQueue = {
                                                                            val periodIdx = window.firstPeriodIndex
                                                                            if (periodIdx in 0 until playerConnection.player.mediaItemCount) {
                                                                                playerConnection.player.removeMediaItem(periodIdx)
                                                                            }
                                                                        },
                                                                        onDismiss = dismiss,
                                                                    )
                                                                }
                                                            } else {
                                                                openFullQueueMenu()
                                                            }
                                                        }
                                                    ) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.more_vert),
                                                            contentDescription = null,
                                                        )
                                                    }
                                                }
                                                if (!locked && !isListenTogetherGuest) {
                                                    IconButton(
                                                        onClick = { },
                                                        modifier = Modifier.draggableHandle()
                                                    ) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.drag_handle),
                                                            contentDescription = null,
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .background(background)
                                                .combinedClickable(
                                                    onClick = {
                                                        if (inSelectMode) {
                                                            onCheckedChange(uidKey !in selection)
                                                        } else if (!isListenTogetherGuest) {
                                                            if (index == currentWindowIndex) {
                                                                if (isCasting) {
                                                                    if (castIsPlaying) {
                                                                        castHandler?.pause()
                                                                    } else {
                                                                        castHandler?.play()
                                                                    }
                                                                } else {
                                                                    playerConnection.togglePlayPause()
                                                                }
                                                            } else {
                                                                val targetIndex = window.firstPeriodIndex
                                                                if (isCasting) {
                                                                    val mediaId =
                                                                        window.mediaItem.mediaId
                                                                    val navigated =
                                                                        castHandler?.navigateToMediaIfInQueue(
                                                                            mediaId
                                                                        ) ?: false
                                                                    if (!navigated && isValidQueueIndex(targetIndex, playerConnection.player.mediaItemCount)) {
                                                                        playerConnection.player.seekToDefaultPosition(
                                                                            targetIndex
                                                                        )
                                                                    }
                                                                } else if (isValidQueueIndex(targetIndex, playerConnection.player.mediaItemCount)) {
                                                                    val player = playerConnection.player
                                                                    player.seekToDefaultPosition(targetIndex)
                                                                    if (shouldPrepareBeforePlay(player.playbackState)) {
                                                                        player.prepare()
                                                                    }
                                                                    player.playWhenReady = true
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onLongClick = {
                                                        if (!inSelectMode) {
                                                            haptic.performHapticFeedback(
                                                                HapticFeedbackType.LongPress
                                                            )
                                                            inSelectMode = true
                                                            onCheckedChange(true)
                                                        }
                                                    },
                                                ),
                                    )
                                }
                            }

                            if (locked) {
                                content()
                            } else {
                                SwipeToDismissBox(
                                    state = dismissBoxState,
                                    backgroundContent = {},
                                ) {
                                    content()
                                }
                            }
                        }
                    }

                    if (automix.isNotEmpty()) {
                        item(key = "automix_divider") {

                            Text(
                                text = stringResource(R.string.similar_content),
                                modifier = Modifier.padding(start = 16.dp),
                            )
                        }

                        itemsIndexed(
                            items = automix,
                            key = { index, it -> "${it.mediaId}_$index" },
                            contentType = { _, _ -> "automix_item" },
                        ) { index, item ->
                            val automixMeta = item.metadata ?: return@itemsIndexed
                            val automixAnchorRef = remember { arrayOfNulls<PopoverAnchorRect>(1) }
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.captureAnchorBounds { automixAnchorRef[0] = it },
                            ) {
                                val openFullAutomixMenu = {
                                    menuState.show {
                                        QueueMenu(
                                            mediaMetadata = automixMeta,
                                            navController = navController,
                                            playerBottomSheetState = playerBottomSheetState,
                                            onShowDetailsDialog = {
                                                item.mediaId.let {
                                                    bottomSheetPageState.show {
                                                        ShowMediaInfo(it)
                                                    }
                                                }
                                            },
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                }
                                MediaMetadataListItem(
                                    mediaMetadata = automixMeta,
                                    shape = listItemShape(index, automix.size),
                                    flat = true,
                                    titleColor = TextBackgroundColor,
                                    subtitleColor = TextBackgroundColor.copy(alpha = 0.7f),
                                    trailingContent = {
                                        if (!isListenTogetherGuest) {
                                            IconButton(
                                                onClick = {
                                                    playerConnection.service.playNextAutomix(
                                                        item,
                                                        index,
                                                    )
                                                },
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.playlist_play),
                                                    contentDescription = null,
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    playerConnection.service.addToQueueAutomix(
                                                        item,
                                                        index,
                                                    )
                                                },
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.queue_music),
                                                    contentDescription = null,
                                                )
                                            }
                                        }
                                    },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {},
                                                onLongClick = {
                                                    val anchor = automixAnchorRef[0]
                                                    val meta = item.metadata
                                                    if (popoverHost != null && anchor != null && meta != null) {
                                                        val firstArtistId = meta.artists.firstOrNull()?.id
                                                        val albumId = meta.album?.id
                                                        popoverHost.show(anchor) { dismiss ->
                                                            QueueItemQuickPopoverContent(
                                                                mediaMetadata = meta,
                                                                canRemoveFromQueue = false,
                                                                onPlayNext = {
                                                                    playerConnection.service.playNextAutomix(item, index)
                                                                },
                                                                onAddToPlaylist = {
                                                                    queueItemForPlaylistDialog = meta
                                                                },
                                                                onOpenArtist = firstArtistId?.let { artistId ->
                                                                    {
                                                                        navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                                                                        playerBottomSheetState.collapseSoft()
                                                                    }
                                                                },
                                                                onSelectArtist = { artistId ->
                                                                    navController.navigate("artist/${android.net.Uri.encode(artistId)}")
                                                                    playerBottomSheetState.collapseSoft()
                                                                },
                                                                onOpenAlbum = albumId?.let { id ->
                                                                    {
                                                                        navController.navigate("album/${android.net.Uri.encode(id)}")
                                                                        playerBottomSheetState.collapseSoft()
                                                                    }
                                                                },
                                                                onShowDetails = {
                                                                    bottomSheetPageState.show {
                                                                        ShowMediaInfo(meta.id)
                                                                    }
                                                                },
                                                                onRemoveFromQueue = {},
                                                                onDismiss = dismiss,
                                                            )
                                                        }
                                                    } else {
                                                        openFullAutomixMenu()
                                                    }
                                                },
                                            )
                                            .animateItem(),
                                )
                            }
                        }
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier =
                    Modifier
                        .padding(
                            bottom =
                            ListItemHeight +
                                    WindowInsets.systemBars
                                        .asPaddingValues()
                                        .calculateBottomPadding(),
                        )
                        .align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun PlayerQueueButton(
    icon: Int,
    activeIcon: Int? = null,
    onClick: () -> Unit,
    isActive: Boolean,
    enabled: Boolean = true,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    text: String? = null,
    textButtonColor: Color,
    iconButtonColor: Color,
    iconSize: androidx.compose.ui.unit.Dp,
    textBackgroundColor: Color,
    playerBackground: PlayerBackgroundStyle
) {
    val buttonModifier = Modifier
        .clip(shape)
        .clickable(enabled = enabled, onClick = onClick)

    val alphaFactor = if (enabled) 1f else 0.35f

    val appliedModifier = if (isActive) {
        modifier.then(buttonModifier.background(textButtonColor)).alpha(alphaFactor)
    } else {
        modifier.then(
            buttonModifier.border(
                width = 1.dp,
                color = textButtonColor.copy(alpha = 0.3f),
                shape = shape
            )
        ).alpha(alphaFactor)
    }

    Box(
        modifier = appliedModifier,
        contentAlignment = Alignment.Center
    ) {
        if (text != null) {
            Text(
                text = text,
                color = iconButtonColor.copy(alpha = if (enabled) 1f else 0.6f),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .basicMarquee()
            )
        } else {
            val baseTint = if (isActive) {
                iconButtonColor
            } else {
                // Dimmed on purpose: iconButtonColor/textButtonColor are often
                // white-on-photo too, so without a clear alpha drop the "off"
                // state was indistinguishable from "active" at this icon size —
                // the filled-vs-outlined button background was the only tell.
                val staticColor by rememberPreference(com.convx.music.constants.PlayerStaticColorKey, defaultValue = 0xFF1A1A1A.toInt())
                val customGradientRaw by rememberPreference(com.convx.music.constants.PlayerGradientStopsKey, defaultValue = "")
                val staticLum = remember(staticColor) {
                    val c = android.graphics.Color.valueOf(staticColor)
                    0.2126f * c.red() + 0.7152f * c.green() + 0.0722f * c.blue()
                }
                val customGradientIsLight = remember(customGradientRaw) {
                    com.convx.music.ui.theme.isGradientLight(com.convx.music.ui.theme.decodeGradientStops(customGradientRaw))
                }
                val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                val backdropIsLight = com.convx.music.ui.theme.isPlayerBackdropLight(
                    playerBackground = playerBackground,
                    useDarkTheme = isDarkSurface,
                    staticColorLuminance = staticLum,
                    customGradientIsLight = customGradientIsLight,
                )
                when {
                    playerBackground == PlayerBackgroundStyle.DEFAULT ->
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    backdropIsLight ->
                        Color(0xFF1C1C1E).copy(alpha = 0.55f)
                    else ->
                        Color.White.copy(alpha = 0.55f)
                }
            }
            val finalTint = if (enabled) baseTint else baseTint.copy(alpha = 0.5f)
            val resolvedIcon = if (isActive && activeIcon != null) activeIcon else icon
            Icon(
                painter = painterResource(id = resolvedIcon),
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                tint = finalTint
            )
        }
    }
}

@Composable
private fun QueueModePill(
    active: Boolean,
    enabled: Boolean,
    useGlass: Boolean,
    contentBaseColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (tint: Color) -> Unit,
) {
    val pillShape = CircleShape
    val glassConfig = LocalGlassEffectConfig.current
    val interactionSource = remember { MutableInteractionSource() }
    val activeIconColor = if (contentBaseColor.luminance() > 0.5f) Color(0xFF111111) else Color.White
    val bgColor by animateColorAsState(
        targetValue = if (active) contentBaseColor else Color.Transparent,
        animationSpec = tween(220),
        label = "queueModePillBg",
    )
    val iconColor by animateColorAsState(
        targetValue = if (active) activeIconColor else contentBaseColor,
        animationSpec = tween(220),
        label = "queueModePillIcon",
    )
    val glassFallbackTint = if (contentBaseColor.luminance() > 0.5f) {
        Color(0xFF1E1E22).copy(alpha = 0.34f)
    } else {
        contentBaseColor.copy(alpha = 0.12f)
    }
    val surfaceModifier = when {
        active -> Modifier
            .clip(pillShape)
            .background(bgColor, pillShape)
        useGlass -> Modifier
            .clip(pillShape)
            .liquidGlass(
                config = glassConfig,
                shape = pillShape,
                highlightAlpha = 0.28f,
                backdropScale = 0.75f,
            )
            .background(glassFallbackTint, pillShape)
        else -> Modifier
            .clip(pillShape)
            .background(contentBaseColor.copy(alpha = 0.14f), pillShape)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(42.dp)
            .pressWobble(interactionSource)
            .then(surfaceModifier)
            .then(
                if (!active) {
                    Modifier.border(
                        width = 0.75.dp,
                        color = contentBaseColor.copy(alpha = 0.22f),
                        shape = pillShape,
                    )
                } else {
                    Modifier
                }
            )
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(bounded = true),
                onClick = onClick,
            ),
    ) {
        icon(iconColor)
    }
}

internal fun isValidQueueIndex(index: Int, mediaItemCount: Int): Boolean =
    index in 0 until mediaItemCount

internal fun shouldPrepareBeforePlay(playbackState: Int): Boolean =
    playbackState == androidx.media3.common.Player.STATE_IDLE ||
        playbackState == androidx.media3.common.Player.STATE_ENDED



