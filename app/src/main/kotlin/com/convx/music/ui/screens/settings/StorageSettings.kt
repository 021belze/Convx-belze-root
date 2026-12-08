/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.settings

import com.convx.music.ui.utils.appTopBarWindowInsets
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import com.convx.music.playback.ExoDownloadService
import coil3.annotation.ExperimentalCoilApi
import coil3.imageLoader
import com.convx.music.LocalDatabase
import com.convx.music.LocalPlayerAwareWindowInsets
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.constants.MaxImageCacheSizeKey
import com.convx.music.constants.MaxSongCacheSizeKey
import com.convx.music.extensions.tryOrNull
import com.convx.music.ui.component.ActionPromptDialog
import com.convx.music.ui.component.IconButton
import com.convx.music.ui.component.Material3SettingsGroup
import com.convx.music.ui.component.Material3SettingsItem
import com.convx.music.ui.utils.backToMain
import com.convx.music.ui.utils.formatFileSize
import com.convx.music.ui.utils.fullResArtworkDiskCacheKey
import com.convx.music.ui.utils.resize
import com.convx.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalCoilApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StorageSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    var cacheGeneration by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val imageDiskCache = remember(cacheGeneration) { context.imageLoader.diskCache }
    val playerCache = playerConnection?.service?.playerCache
    val downloadCache = playerConnection?.service?.downloadCache

    if (playerCache == null || downloadCache == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val coroutineScope = rememberCoroutineScope()
    fun clearSongCacheSafely() {
        playerConnection.service.clearSongCacheSafely()
    }
    val songCacheString = stringResource(R.string.song_cache).lowercase()
    val imageCacheString = stringResource(R.string.image_cache).lowercase()
    val (maxImageCacheSize, onMaxImageCacheSizeChange) = rememberPreference(
        key = MaxImageCacheSizeKey,
        defaultValue = 512
    )
    val (maxSongCacheSize, onMaxSongCacheSizeChange) = rememberPreference(
        key = MaxSongCacheSizeKey,
        defaultValue = 1024
    )

    var clearDownloads by remember { mutableStateOf(false) }
    var clearCacheDialog by remember { mutableStateOf(false) }
    var clearImageCacheDialog by remember { mutableStateOf(false) }

    // State for the confirmation dialog
    var showCacheWarningDialog by remember { mutableStateOf(false) }
    var cacheType by remember { mutableStateOf("") }
    var cacheUsage by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var onConfirmAction by remember { mutableStateOf<() -> Unit>({}) }


    var imageCacheSize by remember {
        androidx.compose.runtime.mutableLongStateOf(0L)
    }
    var playerCacheSize by remember {
        androidx.compose.runtime.mutableLongStateOf(0L)
    }
    var downloadCacheSize by remember {
        mutableLongStateOf(0L)
    }
    val imageCacheProgress by animateFloatAsState(
        targetValue = if (maxImageCacheSize > 0) {
            (imageCacheSize.toFloat() / (maxImageCacheSize * 1024L * 1024L)).coerceIn(0f, 1f)
        } else {
            0f
        },
        label = "imageCacheProgress",
    )
    val playerCacheProgress by animateFloatAsState(
        targetValue = if (maxSongCacheSize > 0) {
            (playerCacheSize.toFloat() / (maxSongCacheSize * 1024L * 1024L)).coerceIn(0f, 1f)
        } else {
            0f
        },
        label = "playerCacheProgress",
    )

    fun applyMaxImageCacheSize(newValue: Int) {
        if (newValue == maxImageCacheSize) return
        onMaxImageCacheSizeChange(newValue)
        val app = context.applicationContext as? com.convx.music.App
        if (app != null) {
            app.applyImageCacheSize(newValue) {
                cacheGeneration++
            }
        } else {
            cacheGeneration++
        }
    }

    LaunchedEffect(imageDiskCache) {
        if (imageDiskCache == null) {
            imageCacheSize = 0L
            return@LaunchedEffect
        }
        while (isActive) {
            imageCacheSize = kotlinx.coroutines.withContext(Dispatchers.IO) {
                tryOrNull { imageDiskCache.size } ?: 0L
            }
            delay(500)
        }
    }
    LaunchedEffect(playerCache) {
        while (isActive) {
            playerCacheSize = kotlinx.coroutines.withContext(Dispatchers.IO) {
                tryOrNull { playerCache.cacheSpace } ?: 0L
            }
            delay(500)
        }
    }
    LaunchedEffect(downloadCache) {
        while (isActive) {
            downloadCacheSize = kotlinx.coroutines.withContext(Dispatchers.IO) {
                tryOrNull { downloadCache.cacheSpace } ?: 0L
            }
            delay(500)
        }
    }

    if (clearDownloads) {
        ActionPromptDialog(
            title = stringResource(R.string.clear_all_downloads),
            onDismiss = { clearDownloads = false },
            onConfirm = {
                // Route through DownloadService/DownloadManager, not the cache directly:
                // stomping downloadCache bypasses DownloadManager's own index, which keeps
                // reporting those songs as downloaded (and can re-trigger them) since it
                // never saw the removal.
                DownloadService.sendRemoveAllDownloads(
                    context,
                    ExoDownloadService::class.java,
                    false,
                )
                clearDownloads = false
            },
            onCancel = { clearDownloads = false },
            content = {
                Text(text = stringResource(R.string.clear_downloads_dialog))
            }
        )
    }
    if (clearCacheDialog) {
        ActionPromptDialog(
            title = stringResource(R.string.clear_song_cache),
            onDismiss = { clearCacheDialog = false },
            onConfirm = {
                clearSongCacheSafely()
                clearCacheDialog = false
            },
            onCancel = { clearCacheDialog = false },
            content = {
                Text(text = stringResource(R.string.clear_song_cache_dialog))
            }
        )
    }
    if (clearImageCacheDialog) {
        ActionPromptDialog(
            title = stringResource(R.string.clear_image_cache),
            onDismiss = { clearImageCacheDialog = false },
            onConfirm = {
                val app = context.applicationContext as? com.convx.music.App
                val density = context.resources.displayMetrics.density
                val listThumbPx = (48f * density).roundToInt().coerceAtLeast(1)
                if (app != null) {
                    app.clearImageCache(
                        protectedKeysProvider = {
                            database.downloadedSongsByNameAsc().first()
                                .mapNotNull { it.song.thumbnailUrl?.takeIf(String::isNotBlank) }
                                .flatMap { url ->
                                    listOfNotNull(
                                        fullResArtworkDiskCacheKey(url.resize(1200, 1200)),
                                        url.resize(544, 544),
                                        url.resize(listThumbPx, listThumbPx),
                                        url,
                                    )
                                }
                                .toSet()
                        },
                        onCleared = { updatedSize ->
                            imageCacheSize = updatedSize
                        },
                    )
                } else {
                    coroutineScope.launch(Dispatchers.IO) {
                        if (imageDiskCache != null) {
                            runCatching { imageDiskCache.clear() }
                        } else {
                            runCatching { context.filesDir.resolve("coil").deleteRecursively() }
                        }
                        imageCacheSize = tryOrNull { imageDiskCache?.size } ?: 0L
                    }
                }
                clearImageCacheDialog = false
            },
            onCancel = { clearImageCacheDialog = false },
            content = {
                Text(text = stringResource(R.string.clear_image_cache_dialog))
            }
        )
    }

    // Confirmation Dialog
    if (showCacheWarningDialog) {
        AlertDialog(
            onDismissRequest = { showCacheWarningDialog = false },
            title = { Text(stringResource(R.string.cache_size_warning_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.cache_size_warning_message,
                        formatFileSize(cacheUsage),
                        cacheType
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfirmAction()
                        showCacheWarningDialog = false
                    }
                ) {
                    Text(
                        stringResource(R.string.cache_size_warning_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showCacheWarningDialog = false }) {
                    Text(stringResource(id = android.R.string.cancel))
                }
            }
        )
    }

    Column(
        Modifier
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(
            Modifier.windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Top
                )
            )
        )
        Material3SettingsGroup(
            title = stringResource(R.string.storage),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.storage),
                    title = { Text(stringResource(R.string.downloaded_songs)) },
                    description = {
                        Text(text = formatFileSize(downloadCacheSize))
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.clear_all_downloads)) },
                    onClick = {
                        clearDownloads = true
                    }
                )
            )
        )

        Material3SettingsGroup(
            title = stringResource(R.string.song_cache),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.cached),
                    title = { Text(stringResource(R.string.max_song_cache_size)) },
                    description = {
                        val songCacheValues =
                            remember { listOf(0, 128, 256, 512, 1024, 2048, 4096, 8192, -1) }
                        val committedSongIndex = songCacheValues.indexOf(maxSongCacheSize).coerceAtLeast(0)
                        var songSliderIndex by remember(committedSongIndex) {
                            mutableFloatStateOf(committedSongIndex.toFloat())
                        }
                        val previewSongCacheSize = songCacheValues[
                            songSliderIndex.roundToInt().coerceIn(0, songCacheValues.lastIndex)
                        ]
                        Column {
                            Text(
                                text = when (previewSongCacheSize) {
                                    0 -> stringResource(R.string.disable)
                                    -1 -> stringResource(R.string.unlimited)
                                    else -> formatFileSize(previewSongCacheSize * 1024 * 1024L)
                                }
                            )
                            Slider(
                                value = songSliderIndex,
                                onValueChange = {
                                    songSliderIndex = it.coerceIn(0f, songCacheValues.lastIndex.toFloat())
                                },
                                onValueChangeFinished = {
                                    val newIndex = songSliderIndex.roundToInt().coerceIn(0, songCacheValues.lastIndex)
                                    val newValue = songCacheValues[newIndex]
                                    if (newValue == maxSongCacheSize) return@Slider
                                    val newLimitInBytes = if (newValue == -1) {
                                        Long.MAX_VALUE
                                    } else {
                                        newValue * 1024 * 1024L
                                    }

                                    if (newLimitInBytes < playerCacheSize) {
                                        cacheUsage = playerCacheSize
                                        cacheType = songCacheString
                                        onConfirmAction = { onMaxSongCacheSizeChange(newValue) }
                                        showCacheWarningDialog = true
                                        songSliderIndex = committedSongIndex.toFloat()
                                    } else {
                                        onMaxSongCacheSizeChange(newValue)
                                    }
                                },
                                steps = songCacheValues.size - 2,
                                valueRange = 0f..(songCacheValues.size - 1).toFloat()
                            )
                            LinearProgressIndicator(
                                progress = { playerCacheProgress },
                                modifier = Modifier.fillMaxWidth(),
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text(
                                text = if (maxSongCacheSize == -1) {
                                    formatFileSize(playerCacheSize)
                                } else if (maxSongCacheSize == 0) {
                                    stringResource(R.string.disable)
                                } else {
                                    "${formatFileSize(playerCacheSize)} / ${
                                        formatFileSize(
                                            maxSongCacheSize * 1024 * 1024L
                                        )
                                    }"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.clear_song_cache)) },
                    onClick = {
                        clearCacheDialog = true
                    }
                )
            )
        )

        Material3SettingsGroup(
            title = stringResource(R.string.image_cache),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.manage_search),
                    title = { Text(stringResource(R.string.max_image_cache_size)) },
                    description = {
                        val imageCacheValues =
                            remember { listOf(0, 128, 256, 512, 1024, 2048, 4096, 8192) }
                        val committedIndex = imageCacheValues.indexOf(maxImageCacheSize).coerceAtLeast(0)
                        var sliderIndex by remember(maxImageCacheSize) {
                            androidx.compose.runtime.mutableFloatStateOf(committedIndex.toFloat())
                        }
                        val previewValue = imageCacheValues[
                            sliderIndex.roundToInt().coerceIn(0, imageCacheValues.lastIndex)
                        ]
                        Column {
                            Text(
                                text = when (previewValue) {
                                    0 -> stringResource(R.string.disable)
                                    else -> formatFileSize(previewValue * 1024 * 1024L)
                                }
                            )
                            Slider(
                                value = sliderIndex,
                                onValueChange = { sliderIndex = it },
                                onValueChangeFinished = {
                                    val newValue = imageCacheValues[
                                        sliderIndex.roundToInt().coerceIn(0, imageCacheValues.lastIndex)
                                    ]
                                    if (newValue == maxImageCacheSize) return@Slider
                                    val newLimitInBytes = newValue * 1024 * 1024L

                                    if (newLimitInBytes < imageCacheSize) {
                                        cacheUsage = imageCacheSize
                                        cacheType = imageCacheString
                                        onConfirmAction = { applyMaxImageCacheSize(newValue) }
                                        showCacheWarningDialog = true
                                        sliderIndex = committedIndex.toFloat()
                                    } else {
                                        applyMaxImageCacheSize(newValue)
                                    }
                                },
                                steps = imageCacheValues.size - 2,
                                valueRange = 0f..(imageCacheValues.size - 1).toFloat()
                            )
                            LinearProgressIndicator(
                                progress = { imageCacheProgress },
                                modifier = Modifier.fillMaxWidth(),
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text(
                                text = if (maxImageCacheSize == 0) {
                                    stringResource(R.string.disable)
                                } else {
                                    "${formatFileSize(imageCacheSize)} / ${
                                        formatFileSize(
                                            maxImageCacheSize * 1024 * 1024L
                                        )
                                    }"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.clear_image_cache)) },
                    onClick = {
                        clearImageCacheDialog = true
                    }
                )
            )
        )
        Spacer(Modifier.height(88.dp))
    }

    TopAppBar(
            windowInsets = appTopBarWindowInsets(),
        title = { Text(stringResource(R.string.storage)) },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        }
    )
}
