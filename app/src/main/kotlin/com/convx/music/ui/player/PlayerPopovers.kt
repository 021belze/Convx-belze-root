/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.player

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import com.convx.music.ui.component.GlassSwitchCompat as Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import com.convx.music.BuildConfig
import com.convx.music.LocalDatabase
import com.convx.music.LocalDownloadUtil
import com.convx.music.LocalListenTogetherManager
import com.convx.music.LocalPlayerConnection
import com.convx.music.LocalRingtoneViewModel
import com.convx.music.R
import com.convx.music.constants.AudioQuality
import com.convx.music.constants.AudioQualityKey
import com.convx.music.constants.EnableGoogleCastKey
import com.convx.music.db.entities.LyricsEntity
import com.convx.music.db.entities.SongEntity
import com.convx.music.extensions.toMediaItem
import com.convx.music.listentogether.RoomRole
import com.convx.music.lyrics.LyricsTranslationHelper
import com.convx.music.models.MediaMetadata
import com.convx.music.models.toMediaMetadata
import com.convx.music.playback.ExoDownloadService
import com.convx.music.playback.pitchToSemitones
import com.convx.music.playback.sanitizePlaybackSpeed
import com.convx.music.playback.semitonesToPitch
import com.convx.music.ui.component.CastRoutesPopoverContent
import com.convx.music.ui.component.GlassPopupSurfaceDefaults
import com.convx.music.ui.component.LocalGlassPopupIsLight
import com.convx.music.ui.component.LocalPlayerPopoverHost
import com.convx.music.ui.component.PopoverDivider
import com.convx.music.ui.component.PopoverHeader
import com.convx.music.ui.component.PopoverMenuItem
import com.convx.music.ui.component.PopoverQuickAction
import com.convx.music.ui.component.PopoverSubpageHeader
import com.convx.music.utils.makeTimeString
import com.convx.music.utils.rememberEnumPreference
import com.convx.music.utils.rememberPreference
import com.convx.music.viewmodels.LyricsMenuViewModel
import com.convx.music.vivimusic.AudioDevice
import com.convx.music.vivimusic.AudioDeviceType
import com.convx.music.vivimusic.loadDevices
import com.music.innertube.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt

@Composable
private fun popoverSwitchColors(): SwitchColors {
    val isLight = LocalGlassPopupIsLight.current
    val fg = LocalContentColor.current
    val inverseFg = if (isLight) Color.White else Color(0xFF141416)
    return SwitchDefaults.colors(
        checkedThumbColor = inverseFg,
        checkedTrackColor = fg,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = fg.copy(alpha = 0.85f),
        uncheckedTrackColor = fg.copy(alpha = 0.16f),
        uncheckedBorderColor = fg.copy(alpha = 0.28f),
    )
}

@Composable
private fun popoverSliderColors() = run {
    val isLight = LocalGlassPopupIsLight.current
    val fg = LocalContentColor.current
    val inverseFg = if (isLight) Color.White else Color(0xFF141416)
    SliderDefaults.colors(
        thumbColor = fg,
        activeTrackColor = fg,
        inactiveTrackColor = fg.copy(alpha = 0.22f),
        activeTickColor = inverseFg,
        inactiveTickColor = fg.copy(alpha = 0.35f),
    )
}

private fun hasBluetoothConnectPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

@Composable
fun PopoverArtistPickerContent(
    artists: List<MediaMetadata.Artist>,
    onSelectArtist: (String) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.view_artist),
            onBack = onBack,
        )
        artists.filter { it.id != null }.forEach { artist ->
            PopoverMenuItem(
                title = artist.name,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.artist),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    artist.id?.let(onSelectArtist)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun PlayerQuickPopoverContent(
    mediaMetadata: MediaMetadata?,
    navController: NavController,
    isLiked: Boolean,
    isInLibrary: Boolean,
    isListenTogetherGuest: Boolean,
    onCollapsePlayer: () -> Unit,
    onToggleLibrary: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onCreateStation: () -> Unit,
    onOpenArtist: (() -> Unit)?,
    onSelectArtist: ((String) -> Unit)? = null,
    onOpenAlbum: (() -> Unit)?,
    onViewDetails: () -> Unit,
    onOpenLyrics: (() -> Unit)?,
    onOpenSleepTimer: () -> Unit,
    onOpenAudioDevices: () -> Unit,
    onOpenPitchTempo: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onOpenSleepTimerCustomDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val popoverHost = LocalPlayerPopoverHost.current
    mediaMetadata ?: return

    val sleepTimer = playerConnection?.service?.sleepTimer
    val sleepTimerActive = sleepTimer?.isActive == true
    var sleepTimerTimeLeft by remember { mutableLongStateOf(0L) }

    LaunchedEffect(sleepTimerActive, sleepTimer?.triggerTime, sleepTimer?.pauseWhenSongEnd) {
        if (sleepTimerActive && sleepTimer != null) {
            while (isActive) {
                sleepTimerTimeLeft = sleepTimer.displayRemainingMs(
                    playerDurationMs = playerConnection.player.duration,
                    playerPositionMs = playerConnection.player.currentPosition,
                )
                delay(1000L)
            }
        } else {
            sleepTimerTimeLeft = 0L
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PopoverQuickAction(
            icon = {
                Icon(
                    painter = painterResource(
                        if (isInLibrary) R.drawable.library_add_check else R.drawable.library_add
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = LocalContentColor.current,
                )
            },
            label = stringResource(if (isInLibrary) R.string.popover_saved else R.string.popover_library),
            onClick = {
                onToggleLibrary()
                onDismiss()
            },
            modifier = Modifier.weight(1f),
        )
        PopoverQuickAction(
            icon = {
                Icon(
                    painter = painterResource(
                        if (isLiked) R.drawable.favorite else R.drawable.favorite_border
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (isLiked) Color(0xFFFF453A) else LocalContentColor.current,
                )
            },
            label = stringResource(if (isLiked) R.string.popover_liked else R.string.action_like),
            onClick = {
                onToggleLike()
                onDismiss()
            },
            modifier = Modifier.weight(1f),
        )
        val isLocalTrack = remember(mediaMetadata.id) {
            mediaMetadata.id.startsWith("content://") ||
                mediaMetadata.id.startsWith("file://") ||
                mediaMetadata.id.startsWith("/")
        }
        if (!isLocalTrack) {
            PopoverQuickAction(
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.share),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = LocalContentColor.current,
                    )
                },
                label = stringResource(R.string.share),
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${mediaMetadata.id}")
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    PopoverDivider()

    PopoverMenuItem(
        title = stringResource(R.string.add_to_playlist),
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.playlist_add),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = {
            onDismiss()
            onAddToPlaylist()
        },
    )

    val isLocalTrackForRadio = remember(mediaMetadata.id) {
        mediaMetadata.id.startsWith("content://") ||
            mediaMetadata.id.startsWith("file://") ||
            mediaMetadata.id.startsWith("/")
    }
    if (!isListenTogetherGuest && !isLocalTrackForRadio) {
        PopoverMenuItem(
            title = stringResource(R.string.start_an_radio),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.radio),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onCreateStation()
                onDismiss()
            },
        )
    }

    val artistText = remember(mediaMetadata.artists) {
        mediaMetadata.artists.joinToString { it.name }.takeIf { it.isNotBlank() }
    }
    val clickableArtists = remember(mediaMetadata.artists) {
        mediaMetadata.artists.filter { it.id != null }
    }
    if ((onSelectArtist != null || onOpenArtist != null) && artistText != null && clickableArtists.isNotEmpty()) {
        PopoverMenuItem(
            title = stringResource(R.string.view_artist),
            subtitle = artistText,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.artist),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                if (clickableArtists.size > 1 && onSelectArtist != null && popoverHost != null) {
                    popoverHost.pushPage { artistDismiss ->
                        PopoverArtistPickerContent(
                            artists = clickableArtists,
                            onSelectArtist = onSelectArtist,
                            onBack = { popoverHost.popPage() },
                            onDismiss = artistDismiss,
                        )
                    }
                } else {
                    val singleId = clickableArtists.firstOrNull()?.id
                    if (singleId != null && onSelectArtist != null) {
                        onSelectArtist(singleId)
                    } else {
                        onOpenArtist?.invoke()
                    }
                    onDismiss()
                }
            },
        )
    }

    if (onOpenAlbum != null && mediaMetadata.album != null) {
        PopoverMenuItem(
            title = stringResource(R.string.view_album),
            subtitle = mediaMetadata.album.title,
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.album),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onOpenAlbum()
                onDismiss()
            },
        )
    }

    PopoverMenuItem(
        title = stringResource(R.string.details),
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.info),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = {
            onDismiss()
            onViewDetails()
        },
    )

    if (onOpenLyrics != null) {
        PopoverMenuItem(
            title = stringResource(R.string.lyrics),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.lyrics),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onOpenLyrics()
                onDismiss()
            },
        )
    }

    PopoverDivider()

    PopoverMenuItem(
        title = stringResource(R.string.sleep_timer),
        subtitle = if (sleepTimerActive && sleepTimer != null) {
            if (sleepTimer.pauseWhenSongEnd) stringResource(R.string.end_of_song)
            else makeTimeString(sleepTimerTimeLeft)
        } else null,
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.bedtime),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenSleepTimer,
    )

    PopoverMenuItem(
        title = stringResource(R.string.audio_devices),
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.speaker_apple),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenAudioDevices,
    )

    PopoverDivider()

    PopoverMenuItem(
        title = stringResource(R.string.more_options),
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.more_horiz),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = {
            if (popoverHost != null) {
                popoverHost.pushPage { moreDismiss ->
                    PlayerMorePopoverContent(
                        mediaMetadata = mediaMetadata,
                        navController = navController,
                        onCollapsePlayer = onCollapsePlayer,
                        onOpenPitchTempo = onOpenPitchTempo,
                        onOpenListenTogether = onOpenListenTogether,
                        onBack = { popoverHost.popPage() },
                        onDismiss = moreDismiss,
                    )
                }
            } else {
                onDismiss()
            }
        },
    )
}

@Composable
fun PlayerMorePopoverContent(
    mediaMetadata: MediaMetadata,
    navController: NavController,
    onCollapsePlayer: () -> Unit,
    onOpenPitchTempo: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val ringtoneViewModel = LocalRingtoneViewModel.current
    val popoverHost = LocalPlayerPopoverHost.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val canControlTogether by listenTogetherManager?.canControl?.collectAsState(initial = true)
        ?: remember { mutableStateOf(true) }
    val isListenTogetherGuest = !canControlTogether
    val downloadUtil = LocalDownloadUtil.current
    val download by remember(downloadUtil, mediaMetadata.id) {
        downloadUtil.getDownload(mediaMetadata.id)
    }.collectAsState(initial = null)
    val isLocalTrack = remember(mediaMetadata.id) {
        mediaMetadata.id.startsWith("content://") ||
            mediaMetadata.id.startsWith("file://") ||
            mediaMetadata.id.startsWith("/")
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.more_options),
            onBack = onBack,
        )

        PopoverMenuItem(
            title = stringResource(R.string.retry_stream),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.replay),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                playerConnection.retryCurrentStream()
                onDismiss()
            },
        )

        if (!isLocalTrack) {
            PopoverDownloadItem(
                mediaMetadata = mediaMetadata,
                downloadState = download?.state,
                onDownload = {
                    database.transaction { insert(mediaMetadata) }
                    val downloadRequest = DownloadRequest
                        .Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                        .setCustomCacheKey(mediaMetadata.id)
                        .setData(mediaMetadata.title.toByteArray())
                        .build()
                    DownloadService.sendAddDownload(context, ExoDownloadService::class.java, downloadRequest, false)
                },
                onRemoveDownload = {
                    DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, mediaMetadata.id, false)
                },
            )
        }

        PopoverMenuItem(
            title = stringResource(R.string.equalizer),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.equalizer),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onCollapsePlayer()
                navController.navigate("equalizer")
            },
        )

        PopoverMenuItem(
            title = stringResource(R.string.tempo_and_pitch),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.tune),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                if (popoverHost != null) {
                    popoverHost.pushPage {
                        TempoPitchPopoverContent(
                            onBack = { popoverHost.popPage() },
                        )
                    }
                } else {
                    onDismiss()
                    onOpenPitchTempo()
                }
            },
        )

        PopoverMenuItem(
            title = stringResource(R.string.listen_together),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.group),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onOpenListenTogether()
            },
        )

        if (isListenTogetherGuest && listenTogetherManager != null) {
            PopoverMenuItem(
                title = stringResource(R.string.resync),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.replay),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    listenTogetherManager.requestSync()
                    onDismiss()
                },
            )
        }

        PopoverMenuItem(
            title = stringResource(R.string.ambient_mode),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.fullscreen),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onCollapsePlayer()
                navController.navigate("ambient_mode")
            },
        )

        PopoverMenuItem(
            title = stringResource(R.string.set_as_ringtone),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.notification),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                if (ringtoneViewModel.hasSettingsPermission(context)) {
                    ringtoneViewModel.showTrimmer(
                        mediaMetadata.id,
                        mediaMetadata.title,
                        mediaMetadata.artists.joinToString { it.name },
                        mediaMetadata.duration,
                    )
                } else {
                    ringtoneViewModel.requestSettingsPermission(context)
                }
                onDismiss()
            },
        )
    }
}

@Composable
private fun PopoverDownloadItem(
    mediaMetadata: MediaMetadata,
    downloadState: Int?,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
) {
    when (downloadState) {
        Download.STATE_COMPLETED -> {
            PopoverMenuItem(
                title = stringResource(R.string.remove_download),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.offline),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = onRemoveDownload,
            )
        }
        Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> {
            PopoverMenuItem(
                title = stringResource(R.string.downloading),
                leadingIcon = {
                    CircularProgressIndicator(
                        color = LocalContentColor.current,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = onRemoveDownload,
            )
        }
        Download.STATE_FAILED -> {
            PopoverMenuItem(
                title = stringResource(R.string.download_failed),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.error),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                accentColor = Color(0xFFFF6961),
                onClick = onDownload,
            )
        }
        else -> {
            PopoverMenuItem(
                title = stringResource(R.string.action_download),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.download),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = onDownload,
            )
        }
    }
}

@Composable
fun TempoPitchPopoverContent(
    onBack: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRole by listenTogetherManager?.role?.collectAsState(initial = RoomRole.NONE)
        ?: remember { mutableStateOf(RoomRole.NONE) }
    val isInRoom = listenTogetherRole != RoomRole.NONE
    val currentParams by playerConnection.userPlaybackParameters.collectAsState()

    var tempo by remember {
        mutableFloatStateOf(sanitizePlaybackSpeed(currentParams.speed))
    }
    var transposeValue by remember {
        mutableIntStateOf(pitchToSemitones(currentParams.pitch))
    }
    var isDraggingTempo by remember { mutableStateOf(false) }
    var isDraggingPitch by remember { mutableStateOf(false) }

    LaunchedEffect(currentParams) {
        if (!isDraggingTempo) tempo = sanitizePlaybackSpeed(currentParams.speed)
        if (!isDraggingPitch) transposeValue = pitchToSemitones(currentParams.pitch)
    }

    fun commitParameters(nextTempo: Float, nextTranspose: Int) {
        val safeTempo = sanitizePlaybackSpeed(nextTempo)
        val safeTranspose = nextTranspose.coerceIn(-12, 12)
        val nextPitch = semitonesToPitch(safeTranspose)
        playerConnection.setUserPlaybackParameters(safeTempo, nextPitch)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.tempo_and_pitch),
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!isInRoom) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.popover_tempo),
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalContentColor.current.copy(alpha = 0.78f),
                    )
                    Text(
                        text = "x${"%.2f".format(tempo).trimEnd('0').trimEnd('.')}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = LocalContentColor.current,
                    )
                }
                Slider(
                    value = tempo,
                    onValueChange = { raw ->
                        isDraggingTempo = true
                        val stepped = (round((raw / 0.05f)) * 0.05f).coerceIn(0.25f, 2.0f)
                        tempo = round(stepped * 100f) / 100f
                    },
                    onValueChangeFinished = {
                        isDraggingTempo = false
                        commitParameters(tempo, transposeValue)
                    },
                    valueRange = 0.25f..2.0f,
                    colors = popoverSliderColors(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.popover_pitch),
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalContentColor.current.copy(alpha = 0.78f),
                )
                Text(
                    text = "${if (transposeValue > 0) "+" else ""}$transposeValue",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = LocalContentColor.current,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(
                    enabled = transposeValue > -12,
                    onClick = {
                        val next = (transposeValue - 1).coerceAtLeast(-12)
                        transposeValue = next
                        commitParameters(tempo, next)
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.remove),
                        contentDescription = null,
                        tint = LocalContentColor.current,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Slider(
                    value = transposeValue.toFloat(),
                    onValueChange = { raw ->
                        isDraggingPitch = true
                        transposeValue = raw.roundToInt().coerceIn(-12, 12)
                    },
                    onValueChangeFinished = {
                        isDraggingPitch = false
                        commitParameters(tempo, transposeValue)
                    },
                    valueRange = -12f..12f,
                    steps = 23,
                    colors = popoverSliderColors(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = transposeValue < 12,
                    onClick = {
                        val next = (transposeValue + 1).coerceAtMost(12)
                        transposeValue = next
                        commitParameters(tempo, next)
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.add),
                        contentDescription = null,
                        tint = LocalContentColor.current,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val isModified = (!isInRoom && kotlin.math.abs(tempo - 1f) > 0.005f) || transposeValue != 0
            TextButton(
                enabled = isModified,
                onClick = {
                    val resetTempo = if (isInRoom) sanitizePlaybackSpeed(currentParams.speed) else 1f
                    tempo = resetTempo
                    transposeValue = 0
                    commitParameters(resetTempo, 0)
                },
                modifier = Modifier
                    .align(Alignment.End)
                    .alpha(if (isModified) 1f else 0.35f),
            ) {
                Icon(
                    painter = painterResource(R.drawable.replay),
                    contentDescription = null,
                    tint = LocalContentColor.current,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.reset),
                    color = LocalContentColor.current,
                )
            }
        }
    }
}

private val WORD_SYNC_POPOVER_REGEX = Regex("""<\d{1,2}:\d{2}\.\d{2,3}>|<[^:>]+:\d+(?:\.\d+)?:\d+(?:\.\d+)?>""")

@Composable
fun LyricsQuickPopoverContent(
    mediaMetadata: MediaMetadata?,
    lyricsEntity: LyricsEntity?,
    songEntity: SongEntity?,
    lyricsOffset: Int,
    onShowOffsetDialog: () -> Unit,
    onSearchLyrics: () -> Unit = {},
    onEditLyrics: () -> Unit = {},
    onDismiss: () -> Unit,
    viewModel: LyricsMenuViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val popoverHost = LocalPlayerPopoverHost.current
    val liveSong by playerConnection?.currentSong?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) }
    val liveLyrics by playerConnection?.currentLyrics?.collectAsState(initial = lyricsEntity)
        ?: remember { mutableStateOf(lyricsEntity) }
    val effectiveLyrics = liveLyrics ?: lyricsEntity
    val effectiveSong = liveSong?.song ?: songEntity
    val effectiveOffset = effectiveSong?.lyricsOffset ?: lyricsOffset
    val currentLyricsHasWordSync = remember(effectiveLyrics?.lyrics) {
        WORD_SYNC_POPOVER_REGEX.containsMatchIn(effectiveLyrics?.lyrics.orEmpty())
    }
    mediaMetadata ?: return

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverMenuItem(
            title = stringResource(R.string.search_lyrics),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onSearchLyrics()
            },
        )

        PopoverMenuItem(
            title = stringResource(R.string.refetch),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.refresh),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                viewModel.refetchLyrics(mediaMetadata, effectiveLyrics)
            },
        )

        PopoverMenuItem(
            title = if (currentLyricsHasWordSync) "${stringResource(R.string.karaoke)} ✓" else stringResource(R.string.karaoke),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.sync),
                    contentDescription = null,
                    tint = if (currentLyricsHasWordSync) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                if (currentLyricsHasWordSync) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.karaoke_already_active),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.searching_karaoke_lyrics),
                        Toast.LENGTH_SHORT,
                    ).show()
                    viewModel.refetchWithLrcLibPriority(mediaMetadata, effectiveLyrics)
                }
            },
        )

        PopoverMenuItem(
            title = stringResource(R.string.lyrics_offset),
            subtitle = "${if (effectiveOffset >= 0) "+" else ""}${effectiveOffset}ms",
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.fast_forward),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                if (popoverHost != null) {
                    popoverHost.pushPage {
                        LyricsOffsetPopoverContent(
                            fallbackSongEntity = effectiveSong,
                            onBack = { popoverHost.popPage() },
                        )
                    }
                } else {
                    onDismiss()
                    onShowOffsetDialog()
                }
            },
        )

        PopoverDivider()

        PopoverMenuItem(
            title = stringResource(R.string.more_options),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.more_horiz),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                popoverHost?.pushPage { moreDismiss ->
                    LyricsMorePopoverContent(
                        lyricsEntity = effectiveLyrics,
                        songEntity = effectiveSong,
                        onEditLyrics = {
                            moreDismiss()
                            onEditLyrics()
                        },
                        onBack = { popoverHost.popPage() },
                    )
                }
            },
        )
    }
}

@Composable
fun LyricsOffsetPopoverContent(
    fallbackSongEntity: SongEntity?,
    onBack: () -> Unit,
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val currentSong by playerConnection?.currentSong?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) }
    val activeSong = currentSong?.song ?: fallbackSongEntity
    val activeSongId = activeSong?.id
    var isDragging by remember(activeSongId) { mutableStateOf(false) }
    var hasPendingEdit by remember(activeSongId) { mutableStateOf(false) }
    var awaitingDbOffset by remember(activeSongId) { mutableStateOf<Int?>(null) }
    var lyricsOffset by remember(activeSongId) {
        mutableIntStateOf(activeSong?.lyricsOffset ?: 0)
    }
    val offsetFlushHolder = remember(activeSongId) {
        object {
            var offset: Int = activeSong?.lyricsOffset ?: 0
            var dbOffset: Int? = activeSong?.lyricsOffset
            var pending: Boolean = false
        }
    }
    offsetFlushHolder.offset = lyricsOffset
    offsetFlushHolder.dbOffset = activeSong?.lyricsOffset
    offsetFlushHolder.pending = hasPendingEdit

    LaunchedEffect(activeSongId, activeSong?.lyricsOffset) {
        val dbOffset = activeSong?.lyricsOffset ?: return@LaunchedEffect
        if (awaitingDbOffset != null && dbOffset == awaitingDbOffset) {
            awaitingDbOffset = null
        }
        if (dbOffset == lyricsOffset) {
            hasPendingEdit = false
        } else if (!isDragging && !hasPendingEdit && awaitingDbOffset == null) {
            lyricsOffset = dbOffset
        }
    }

    LaunchedEffect(activeSongId, lyricsOffset, hasPendingEdit) {
        val song = activeSong ?: return@LaunchedEffect
        if (!hasPendingEdit) return@LaunchedEffect
        if (lyricsOffset == song.lyricsOffset) {
            hasPendingEdit = false
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(300L)
        val targetOffset = lyricsOffset
        awaitingDbOffset = targetOffset
        hasPendingEdit = false
        database.query {
            updateLyricsOffset(song.id, targetOffset)
        }
    }

    androidx.compose.runtime.DisposableEffect(activeSongId) {
        onDispose {
            val dbOffset = offsetFlushHolder.dbOffset
            if (activeSongId != null && offsetFlushHolder.pending && dbOffset != null && offsetFlushHolder.offset != dbOffset) {
                database.query {
                    updateLyricsOffset(activeSongId, offsetFlushHolder.offset)
                }
            }
        }
    }

    fun updateOffset(newOffset: Int) {
        val maxOffset = com.convx.music.lyrics.LyricsUtils.MAX_LYRICS_OFFSET_MS
        hasPendingEdit = true
        lyricsOffset = newOffset.coerceIn(-maxOffset, maxOffset)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.lyrics_offset),
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${if (lyricsOffset >= 0) "+" else ""}${lyricsOffset} ms",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = LocalContentColor.current,
                )
                if (lyricsOffset != 0) {
                    IconButton(
                        onClick = { updateOffset(0) },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.replay),
                            contentDescription = stringResource(R.string.reset),
                            tint = LocalContentColor.current,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            val offsetPalette = GlassPopupSurfaceDefaults.palette(LocalGlassPopupIsLight.current)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(offsetPalette.tileFill)
                        .border(0.6.dp, offsetPalette.tileBorder, RoundedCornerShape(12.dp))
                        .clickable { updateOffset(lyricsOffset - 50) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = "-50ms",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = LocalContentColor.current,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(offsetPalette.tileFill)
                        .border(0.6.dp, offsetPalette.tileBorder, RoundedCornerShape(12.dp))
                        .clickable { updateOffset(lyricsOffset + 50) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = "+50ms",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = LocalContentColor.current,
                    )
                }
            }

            val maxOffsetFloat = com.convx.music.lyrics.LyricsUtils.MAX_LYRICS_OFFSET_MS.toFloat()
            Slider(
                value = lyricsOffset.toFloat().coerceIn(-maxOffsetFloat, maxOffsetFloat),
                onValueChange = { raw ->
                    isDragging = true
                    updateOffset(((raw / 50f).roundToInt() * 50))
                },
                onValueChangeFinished = {
                    isDragging = false
                    activeSong?.let { song ->
                        if (lyricsOffset != song.lyricsOffset) {
                            val targetOffset = lyricsOffset
                            awaitingDbOffset = targetOffset
                            database.query {
                                updateLyricsOffset(song.id, targetOffset)
                            }
                        }
                    }
                    hasPendingEdit = false
                },
                valueRange = -maxOffsetFloat..maxOffsetFloat,
                colors = popoverSliderColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun LyricsMorePopoverContent(
    lyricsEntity: LyricsEntity?,
    songEntity: SongEntity?,
    onEditLyrics: () -> Unit = {},
    onBack: () -> Unit,
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val liveLyrics by playerConnection?.currentLyrics?.collectAsState(initial = lyricsEntity)
        ?: remember { mutableStateOf(lyricsEntity) }
    val effectiveLyrics = liveLyrics ?: lyricsEntity
    val liveSong by playerConnection?.currentSong?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) }
    val effectiveSong = liveSong?.song ?: songEntity
    val hasTranslations by LyricsTranslationHelper.hasActiveTranslations.collectAsState()
    var romanizeChecked by remember(effectiveSong?.id, effectiveSong?.romanizeLyrics) {
        mutableStateOf(effectiveSong?.romanizeLyrics ?: true)
    }

    val toggleTranslation = { enable: Boolean ->
        if (enable) {
            LyricsTranslationHelper.triggerManualTranslation()
        } else {
            effectiveLyrics?.let { lyrics ->
                val clearedLyrics = LyricsTranslationHelper.clearTranslations(lyrics)
                database.query { upsert(clearedLyrics) }
                LyricsTranslationHelper.triggerClearTranslations()
            }
        }
    }

    val toggleRomanize = { enable: Boolean ->
        romanizeChecked = enable
        effectiveSong?.id?.let { songId ->
            database.query { updateSongRomanizeLyrics(songId, enable) }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.more_options),
            onBack = onBack,
        )

        PopoverMenuItem(
            title = stringResource(R.string.edit_lyrics),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.edit),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = onEditLyrics,
        )

        PopoverMenuItem(
            title = stringResource(R.string.ai_lyrics_translation),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.translate),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailing = {
                Switch(
                    checked = hasTranslations,
                    onCheckedChange = { toggleTranslation(it) },
                    colors = popoverSwitchColors(),
                    modifier = Modifier.scale(0.75f),
                )
            },
            onClick = { toggleTranslation(!hasTranslations) },
        )

        PopoverMenuItem(
            title = stringResource(R.string.romanize_current_track),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.language_korean_latin),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailing = {
                Switch(
                    checked = romanizeChecked,
                    onCheckedChange = { toggleRomanize(it) },
                    colors = popoverSwitchColors(),
                    modifier = Modifier.scale(0.75f),
                )
            },
            onClick = { toggleRomanize(!romanizeChecked) },
        )
    }
}

@Composable
fun AudioDevicePopoverContent(
    onBack: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val popoverHost = LocalPlayerPopoverHost.current
    val service = playerConnection?.service
    val downloadUtil = LocalDownloadUtil.current
    val (enableGoogleCast) = rememberPreference(EnableGoogleCastKey, defaultValue = true)
    val (audioQuality) = rememberEnumPreference(AudioQualityKey, AudioQuality.AUTO)
    val currentMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val currentSong by playerConnection?.currentSong?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) }
    val isOnline by playerConnection?.isNetworkConnected?.collectAsState()
        ?: remember { mutableStateOf(false) }
    val downloads by downloadUtil.downloads.collectAsState()
    val mediaId = currentMetadata?.id
    val isDownloaded = mediaId != null && (
        downloads[mediaId]?.state == Download.STATE_COMPLETED ||
            currentSong?.song?.isDownloaded == true
        )
    val isLocal = currentSong?.song?.isLocal == true || (
        mediaId != null && (
            mediaId.startsWith("content://") ||
                mediaId.startsWith("file://") ||
                mediaId.startsWith("/")
            )
        )
    val showQualitySelector = !isLocal && isOnline
    val showCast = BuildConfig.CAST_AVAILABLE && enableGoogleCast
    var hasBtPermission by remember { mutableStateOf(hasBluetoothConnectPermission(context)) }
    var btPermissionWarning by remember { mutableStateOf<String?>(null) }
    var devices by remember { mutableStateOf<List<AudioDevice>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        hasBtPermission = hasBluetoothConnectPermission(context)
        if (hasBtPermission) {
            btPermissionWarning = null
        }
        loadDevices(
            context = context,
            preferredDeviceId = service?.preferredDeviceId,
            onSuccess = {
                devices = it
                isLoading = false
                errorMessage = null
            },
            onError = {
                errorMessage = it
                isLoading = false
            },
        )
    }

    val bluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        hasBtPermission = isGranted || hasBluetoothConnectPermission(context)
        if (hasBtPermission) {
            btPermissionWarning = null
        } else {
            btPermissionWarning = context.getString(R.string.bluetooth_permission_required)
        }
        refresh()
    }

    LaunchedEffect(Unit) {
        service?.refreshNetworkStatus()
        refresh()
    }

    val currentQualityLabel = when (audioQuality) {
        AudioQuality.AUTO -> stringResource(R.string.audio_quality_auto)
        AudioQuality.HIGH -> stringResource(R.string.audio_quality_high)
        AudioQuality.LOW -> stringResource(R.string.audio_quality_low)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (onBack != null) {
            PopoverSubpageHeader(
                title = stringResource(R.string.audio_devices),
                onBack = onBack,
            )
        } else {
            PopoverHeader(title = stringResource(R.string.audio_devices))
        }

        if (!hasBtPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PopoverMenuItem(
                title = stringResource(R.string.popover_allow_bluetooth),
                subtitle = btPermissionWarning ?: stringResource(R.string.bluetooth_permission_required),
                accentColor = if (LocalGlassPopupIsLight.current) Color(0xFFB26A00) else Color(0xFFFFD60A),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                },
            )
            PopoverDivider()
        }

        when {
            isLoading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        color = LocalContentColor.current,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            errorMessage != null -> {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            devices.isEmpty() -> {
                Text(
                    text = stringResource(R.string.phone_speaker),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            else -> {
                val fg = LocalContentColor.current
                devices.forEach { device ->
                    val deviceIcon = when (device.type) {
                        AudioDeviceType.BLUETOOTH -> Icons.Default.Bluetooth
                        AudioDeviceType.WIRED_HEADPHONES -> Icons.Default.Headphones
                        AudioDeviceType.USB_HEADSET -> Icons.Default.Usb
                        AudioDeviceType.HDMI -> Icons.Default.Tv
                        AudioDeviceType.EXTERNAL_SPEAKER -> Icons.Default.Speaker
                        AudioDeviceType.PHONE_SPEAKER -> Icons.Default.PhoneAndroid
                    }
                    PopoverMenuItem(
                        title = device.name,
                        subtitle = device.batteryLevel?.let { "$it%" },
                        accentColor = if (device.isActive) fg else fg.copy(alpha = 0.88f),
                        leadingIcon = {
                            Icon(
                                imageVector = deviceIcon,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        trailing = if (device.isActive) {
                            {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else null,
                        onClick = {
                            service?.setPreferredAudioDevice(device.deviceId)
                            onDismiss()
                        },
                    )
                }
            }
        }

        val showOfflineDownloadInfo = !isLocal && !isOnline && isDownloaded
        if (popoverHost != null && (showQualitySelector || showOfflineDownloadInfo || showCast)) {
            PopoverDivider()
        }

        if (popoverHost != null && showQualitySelector) {
            PopoverMenuItem(
                title = stringResource(R.string.audio_quality),
                subtitle = currentQualityLabel,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.tune),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    popoverHost.pushPage { qualityDismiss ->
                        AudioQualitySelectorPopoverContent(
                            onBack = { popoverHost.popPage() },
                            onDismiss = qualityDismiss,
                        )
                    }
                },
            )
        } else if (showOfflineDownloadInfo) {
            PopoverMenuItem(
                title = stringResource(R.string.audio_quality),
                subtitle = stringResource(R.string.feat_download_title),
                accentColor = LocalContentColor.current.copy(alpha = 0.65f),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.offline),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {},
            )
        }

        if (showCast && popoverHost != null) {
            PopoverMenuItem(
                title = stringResource(R.string.popover_cast_to_device),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.cast),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    popoverHost.pushPage { castDismiss ->
                        CastRoutesPopoverContent(
                            onBack = { popoverHost.popPage() },
                            onDismiss = castDismiss,
                        )
                    }
                },
            )
        }
    }
}

@Composable
fun AudioQualitySelectorPopoverContent(
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current
    val isOnline by playerConnection?.isNetworkConnected?.collectAsState()
        ?: remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        playerConnection?.service?.refreshNetworkStatus()
    }
    LaunchedEffect(isOnline) {
        if (!isOnline) {
            onBack()
        }
    }
    val (audioQuality, onAudioQualityChange) = rememberEnumPreference(
        key = AudioQualityKey,
        defaultValue = AudioQuality.AUTO,
    )
    val options = listOf(
        AudioQuality.AUTO to stringResource(R.string.audio_quality_auto),
        AudioQuality.HIGH to stringResource(R.string.audio_quality_high),
        AudioQuality.LOW to stringResource(R.string.audio_quality_low),
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.audio_quality_title),
            onBack = onBack,
        )
        val fg = LocalContentColor.current
        options.forEach { (quality, label) ->
            val selected = audioQuality == quality
            PopoverMenuItem(
                title = label,
                accentColor = if (selected) fg else fg.copy(alpha = 0.85f),
                trailing = if (selected) {
                    {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else null,
                onClick = {
                    onAudioQualityChange(quality)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun SleepTimerPopoverContent(
    onOpenCustomDialog: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val popoverHost = LocalPlayerPopoverHost.current
    val sleepTimer = playerConnection.service.sleepTimer
    val presets = listOf(15, 30, 45, 60)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (onBack != null) {
            PopoverSubpageHeader(
                title = stringResource(R.string.sleep_timer),
                onBack = onBack,
            )
        } else {
            PopoverHeader(title = stringResource(R.string.sleep_timer))
        }

        presets.forEach { minutes ->
            PopoverMenuItem(
                title = pluralStringResource(R.plurals.minute, minutes, minutes),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.bedtime),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    sleepTimer.start(minutes)
                    onDismiss()
                },
            )
        }

        PopoverMenuItem(
            title = stringResource(R.string.end_of_song),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.music_note),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                sleepTimer.start(-1)
                onDismiss()
            },
        )

        if (sleepTimer.isActive) {
            PopoverDivider()
            PopoverMenuItem(
                title = stringResource(R.string.sleep_timer_off),
                accentColor = Color(0xFFFF6961),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    sleepTimer.clear()
                    onDismiss()
                },
            )
        }

        if (onOpenCustomDialog != null || popoverHost != null) {
            PopoverDivider()
            PopoverMenuItem(
                title = stringResource(R.string.popover_custom),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.tune),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    if (popoverHost != null) {
                        popoverHost.pushPage { customDismiss ->
                            SleepTimerCustomPopoverContent(
                                onBack = { popoverHost.popPage() },
                                onDismiss = customDismiss,
                            )
                        }
                    } else {
                        onDismiss()
                        onOpenCustomDialog?.invoke()
                    }
                },
            )
        }
    }
}

@Composable
fun SleepTimerCustomPopoverContent(
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val sleepTimer = playerConnection.service.sleepTimer
    var selectedMinutes by remember { mutableFloatStateOf(30f) }

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.sleep_timer),
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val isLight = LocalGlassPopupIsLight.current
            val fg = LocalContentColor.current
            Text(
                text = pluralStringResource(
                    R.plurals.minute,
                    selectedMinutes.roundToInt(),
                    selectedMinutes.roundToInt(),
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
                textAlign = TextAlign.Center,
            )
            Slider(
                value = selectedMinutes,
                onValueChange = { selectedMinutes = it },
                valueRange = 5f..120f,
                steps = (120 - 5) / 5 - 1,
                colors = popoverSliderColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    sleepTimer.start(selectedMinutes.roundToInt())
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = fg,
                    contentColor = if (isLight) Color.White else Color(0xFF141416),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.sleep_timer_start),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun QueueItemQuickPopoverContent(
    mediaMetadata: MediaMetadata,
    canRemoveFromQueue: Boolean,
    onPlayNext: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenArtist: (() -> Unit)?,
    onSelectArtist: ((String) -> Unit)? = null,
    onOpenAlbum: (() -> Unit)?,
    onShowDetails: () -> Unit,
    onRemoveFromQueue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val popoverHost = LocalPlayerPopoverHost.current
    val clickableArtists = remember(mediaMetadata.artists) {
        mediaMetadata.artists.filter { it.id != null }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = mediaMetadata.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = LocalContentColor.current,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Text(
            text = mediaMetadata.artists.joinToString { it.name },
            style = MaterialTheme.typography.labelSmall,
            color = LocalContentColor.current.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )

        Spacer(modifier = Modifier.height(4.dp))
        PopoverDivider()

        PopoverMenuItem(
            title = stringResource(R.string.play_next),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.playlist_play),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onPlayNext()
                onDismiss()
            },
        )

        PopoverMenuItem(
            title = stringResource(R.string.add_to_playlist),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.playlist_add),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onAddToPlaylist()
            },
        )

        if ((onSelectArtist != null || onOpenArtist != null) && clickableArtists.isNotEmpty()) {
            PopoverMenuItem(
                title = stringResource(R.string.view_artist),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.artist),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    if (clickableArtists.size > 1 && onSelectArtist != null && popoverHost != null) {
                        popoverHost.pushPage { artistDismiss ->
                            PopoverArtistPickerContent(
                                artists = clickableArtists,
                                onSelectArtist = onSelectArtist,
                                onBack = { popoverHost.popPage() },
                                onDismiss = artistDismiss,
                            )
                        }
                    } else {
                        val singleId = clickableArtists.firstOrNull()?.id
                        if (singleId != null && onSelectArtist != null) {
                            onSelectArtist(singleId)
                        } else {
                            onOpenArtist?.invoke()
                        }
                        onDismiss()
                    }
                },
            )
        }

        if (canRemoveFromQueue) {
            PopoverMenuItem(
                title = stringResource(R.string.remove_from_queue),
                accentColor = Color(0xFFFF6961),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.delete),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    onRemoveFromQueue()
                    onDismiss()
                },
            )
        }

        PopoverDivider()

        PopoverMenuItem(
            title = stringResource(R.string.more_options),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.more_horiz),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                popoverHost?.pushPage { moreDismiss ->
                    QueueItemMorePopoverContent(
                        mediaMetadata = mediaMetadata,
                        onOpenAlbum = onOpenAlbum,
                        onShowDetails = onShowDetails,
                        onBack = { popoverHost.popPage() },
                        onDismiss = moreDismiss,
                    )
                }
            },
        )
    }
}

@Composable
fun QueueItemMorePopoverContent(
    mediaMetadata: MediaMetadata,
    onOpenAlbum: (() -> Unit)?,
    onShowDetails: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val downloadUtil = LocalDownloadUtil.current
    val librarySong by remember(database, mediaMetadata.id) {
        database.song(mediaMetadata.id)
    }.collectAsState(initial = null)
    val download by remember(downloadUtil, mediaMetadata.id) {
        downloadUtil.getDownload(mediaMetadata.id)
    }.collectAsState(initial = null)
    val isLocalTrack = remember(mediaMetadata.id) {
        mediaMetadata.id.startsWith("content://") ||
            mediaMetadata.id.startsWith("file://") ||
            mediaMetadata.id.startsWith("/")
    }
    var isRefetching by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverSubpageHeader(
            title = stringResource(R.string.more_options),
            onBack = onBack,
        )

        PopoverMenuItem(
            title = stringResource(R.string.add_to_queue),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.queue_music),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                playerConnection?.addToQueue(mediaMetadata.toMediaItem())
                onDismiss()
            },
        )

        if (!isLocalTrack) {
            PopoverMenuItem(
                title = stringResource(R.string.share),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.share),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${mediaMetadata.id}")
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                    onDismiss()
                },
            )

            PopoverMenuItem(
                title = stringResource(R.string.refetch),
                leadingIcon = {
                    if (isRefetching) {
                        CircularProgressIndicator(
                            color = LocalContentColor.current,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.sync),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                onClick = {
                    if (!isRefetching) {
                        isRefetching = true
                        coroutineScope.launch(Dispatchers.IO) {
                            YouTube.queue(listOf(mediaMetadata.id)).onSuccess { list ->
                                val newSong = list.firstOrNull()
                                if (newSong != null) {
                                    val current = librarySong
                                    database.transaction {
                                        if (current != null) {
                                            update(current, newSong.toMediaMetadata())
                                        } else {
                                            insert(newSong.toMediaMetadata())
                                        }
                                    }
                                }
                            }
                            withContext(Dispatchers.Main) {
                                isRefetching = false
                                onDismiss()
                            }
                        }
                    }
                },
            )

            PopoverDownloadItem(
                mediaMetadata = mediaMetadata,
                downloadState = download?.state,
                onDownload = {
                    database.transaction { insert(mediaMetadata) }
                    val downloadRequest = DownloadRequest
                        .Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                        .setCustomCacheKey(mediaMetadata.id)
                        .setData(mediaMetadata.title.toByteArray())
                        .build()
                    DownloadService.sendAddDownload(context, ExoDownloadService::class.java, downloadRequest, false)
                },
                onRemoveDownload = {
                    DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, mediaMetadata.id, false)
                },
            )
        }

        if (onOpenAlbum != null && mediaMetadata.album != null) {
            PopoverMenuItem(
                title = stringResource(R.string.view_album),
                subtitle = mediaMetadata.album.title,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.album),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    onOpenAlbum()
                    onDismiss()
                },
            )
        }

        PopoverMenuItem(
            title = stringResource(R.string.details),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.info),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onShowDetails()
            },
        )
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun AudioQualityPopoverContent() {
    val playerConnection = LocalPlayerConnection.current ?: return
    val currentFormat by playerConnection.currentFormat.collectAsState(initial = null)
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState(initial = null)
    val activeResolvedBitrate by playerConnection.service.activeResolvedBitrate.collectAsState()
    val liveResolvedBitrate = activeResolvedBitrate?.takeIf { it.first == mediaMetadata?.id }?.second
    val activePlayer by playerConnection.service.playerFlow.collectAsState()
    var livePlayerFormat by remember(activePlayer, mediaMetadata?.id) {
        mutableStateOf(activePlayer?.audioFormat)
    }
    androidx.compose.runtime.DisposableEffect(activePlayer, mediaMetadata?.id) {
        val player = activePlayer
        livePlayerFormat = player?.audioFormat
        if (player == null) {
            onDispose {}
        } else {
            val listener = object : androidx.media3.common.Player.Listener {
                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    livePlayerFormat = player.audioFormat
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    livePlayerFormat = player.audioFormat
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    livePlayerFormat = player.audioFormat
                }

                override fun onPositionDiscontinuity(
                    oldPosition: androidx.media3.common.Player.PositionInfo,
                    newPosition: androidx.media3.common.Player.PositionInfo,
                    reason: Int,
                ) {
                    livePlayerFormat = player.audioFormat
                }
            }
            val analyticsListener = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                override fun onAudioInputFormatChanged(
                    eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                    format: androidx.media3.common.Format,
                    decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
                ) {
                    livePlayerFormat = format
                }
            }
            player.addListener(listener)
            player.addAnalyticsListener(analyticsListener)
            onDispose {
                player.removeListener(listener)
                player.removeAnalyticsListener(analyticsListener)
            }
        }
    }
    val playerFormat = livePlayerFormat ?: activePlayer?.audioFormat

    val mime = playerFormat?.sampleMimeType ?: currentFormat?.mimeType ?: "-"
    val codecs = playerFormat?.codecs ?: currentFormat?.codecs ?: "-"
    val bitrate = resolveEffectiveBitrate(playerFormat, currentFormat, liveResolvedBitrate)
    val sampleRate = playerFormat?.sampleRate?.takeIf { it > 0 } ?: currentFormat?.sampleRate

    Column(modifier = Modifier.fillMaxWidth()) {
        PopoverHeader(title = stringResource(R.string.popover_audio_format))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val detailColor = LocalContentColor.current.copy(alpha = 0.85f)
            Text(
                text = "${stringResource(R.string.popover_codec)}: $codecs ($mime)",
                style = MaterialTheme.typography.bodySmall,
                color = detailColor,
            )
            if (bitrate != null && bitrate > 0) {
                Text(
                    text = "${stringResource(R.string.popover_bitrate)}: ${bitrate / 1000} kbps",
                    style = MaterialTheme.typography.bodySmall,
                    color = detailColor,
                )
            }
            if (sampleRate != null && sampleRate > 0) {
                Text(
                    text = "${stringResource(R.string.popover_sample_rate)}: ${sampleRate / 1000}.${(sampleRate % 1000) / 100} kHz",
                    style = MaterialTheme.typography.bodySmall,
                    color = detailColor,
                )
            }
        }
    }
}
