/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.menu

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import com.convx.music.LocalListenTogetherManager
import com.convx.music.R
import com.convx.music.db.entities.Playlist
import com.convx.music.db.entities.PlaylistSong
import com.convx.music.ui.component.Material3MenuGroup
import com.convx.music.ui.component.Material3MenuItemData
import com.convx.music.ui.component.PopoverDivider
import com.convx.music.ui.component.PopoverHeader
import com.convx.music.ui.component.PopoverMenuItem

@Composable
private fun buildDownloadMenuItems(
    downloadState: Int,
    showDownloadItem: Boolean,
    hasCompletedDownloads: Boolean,
    onDownload: () -> Unit,
    onRemoveDownload: (() -> Unit)?,
    onDismiss: () -> Unit,
): List<Material3MenuItemData> = buildList {
    if (showDownloadItem) {
        add(
            when (downloadState) {
                Download.STATE_COMPLETED -> Material3MenuItemData(
                    title = { Text(stringResource(R.string.remove_download)) },
                    description = { Text(stringResource(R.string.remove_download_playlist_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.offline),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        (onRemoveDownload ?: onDownload)()
                        onDismiss()
                    }
                )
                Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> Material3MenuItemData(
                    title = { Text(stringResource(R.string.downloading)) },
                    description = { Text(stringResource(R.string.download_in_progress_desc)) },
                    icon = {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    },
                    onClick = {
                        onDownload()
                        onDismiss()
                    }
                )
                Download.STATE_FAILED -> Material3MenuItemData(
                    title = { Text(stringResource(R.string.download_failed)) },
                    description = { Text(stringResource(R.string.download_playlist_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.error),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        onDownload()
                        onDismiss()
                    }
                )
                else -> Material3MenuItemData(
                    title = { Text(stringResource(R.string.action_download)) },
                    description = { Text(stringResource(R.string.download_playlist_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.download),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onDownload()
                        onDismiss()
                    }
                )
            }
        )
    }
    if (downloadState != Download.STATE_COMPLETED && hasCompletedDownloads && onRemoveDownload != null) {
        add(
            Material3MenuItemData(
                title = { Text(stringResource(R.string.remove_download)) },
                description = { Text(stringResource(R.string.remove_download_playlist_desc)) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.offline),
                        contentDescription = null
                    )
                },
                onClick = {
                    onRemoveDownload()
                    onDismiss()
                }
            )
        )
    }
}

/**
 * Menu for Local Playlist Screen
 */
@Composable
fun LocalPlaylistMenu(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    context: Context,
    downloadState: Int,
    onEdit: () -> Unit,
    onSync: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    onModifyWithAi: () -> Unit,
    onQueue: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    val downloadMenuItems = buildDownloadMenuItems(
        downloadState = downloadState,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onDownload = onDownload,
        onRemoveDownload = onRemoveDownload,
        onDismiss = onDismiss,
    )

    val isYouTubePlaylist = playlist.playlist.browseId != null

    val menuItems = buildList {
        if (playlist.playlist.isEditable) {
            add(
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.edit)) },
                    description = { Text(stringResource(R.string.edit_playlist)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.edit),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onEdit()
                        onDismiss()
                    }
                )
            )
        }

        // Show sync button only for YouTube playlists
        if (isYouTubePlaylist) {
            add(
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.action_sync)) },
                    description = { Text(stringResource(R.string.sync_playlist_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.sync),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onSync()
                        onDismiss()
                    }
                )
            )
        }

        if (!isGuest) {
            add(
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.add_to_queue)) },
                    description = { Text(stringResource(R.string.add_to_queue_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.queue_music),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onQueue()
                        onDismiss()
                    }
                )
            )
        }

        addAll(downloadMenuItems)

        if (playlist.playlist.isEditable) {
            add(
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.modify_with_ai)) },
                    description = { Text(stringResource(R.string.modify_with_ai_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.sparks),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onModifyWithAi()
                        onDismiss()
                    }
                )
            )
        }

        add(
            Material3MenuItemData(
                title = { Text(stringResource(R.string.share)) },
                description = { Text(stringResource(R.string.share_playlist_desc)) },
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.share),
                        contentDescription = null
                    )
                },
                onClick = {
                    val shareText = if (isYouTubePlaylist) {
                        "https://music.youtube.com/playlist?list=${playlist.playlist.browseId}"
                    } else {
                        songs.joinToString("\n") { it.song.song.title }
                    }
                    val sendIntent: Intent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, shareText)
                        type = "text/plain"
                    }
                    val shareIntent = Intent.createChooser(sendIntent, null)
                    context.startActivity(shareIntent)
                    onDismiss()
                }
            )
        )

        if (playlist.playlist.isEditable) {
            add(
                Material3MenuItemData(
                    title = { Text(stringResource(R.string.delete)) },
                    description = { Text(stringResource(R.string.delete_playlist_desc)) },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.delete),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        onDelete()
                        onDismiss()
                    }
                )
            )
        }
    }

    Material3MenuGroup(items = menuItems)
}

/**
 * Menu for Auto Playlist Screen (Liked Songs, Downloaded Songs, etc.)
 */
@Composable
fun AutoPlaylistMenu(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    val downloadMenuItems = buildDownloadMenuItems(
        downloadState = downloadState,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onDownload = onDownload,
        onRemoveDownload = onRemoveDownload,
        onDismiss = onDismiss,
    )

    Material3MenuGroup(
        items = buildList {
            if (!isGuest) {
                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.add_to_queue)) },
                        description = { Text(stringResource(R.string.add_to_queue_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.queue_music),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onQueue()
                            onDismiss()
                        }
                    )
                )
            }
            addAll(downloadMenuItems)
        }
    )
}

/**
 * Menu for Top Playlist Screen
 */
@Composable
fun TopPlaylistMenu(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    val downloadMenuItems = buildDownloadMenuItems(
        downloadState = downloadState,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onDownload = onDownload,
        onRemoveDownload = onRemoveDownload,
        onDismiss = onDismiss,
    )

    Material3MenuGroup(
        items = buildList {
            if (!isGuest) {
                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.add_to_queue)) },
                        description = { Text(stringResource(R.string.add_to_queue_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.queue_music),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onQueue()
                            onDismiss()
                        }
                    )
                )
            }
            addAll(downloadMenuItems)
        }
    )
}

/**
 * Menu for Cache Playlist Screen
 */
@Composable
fun CachePlaylistMenu(
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
    onClearCache: (() -> Unit)? = null,
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    val downloadMenuItems = buildDownloadMenuItems(
        downloadState = downloadState,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onDownload = onDownload,
        onRemoveDownload = onRemoveDownload,
        onDismiss = onDismiss,
    )

    Material3MenuGroup(
        items = buildList {
            if (!isGuest) {
                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.add_to_queue)) },
                        description = { Text(stringResource(R.string.add_to_queue_desc)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.queue_music),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onQueue()
                            onDismiss()
                        }
                    )
                )
            }
            addAll(downloadMenuItems)
            if (onClearCache != null) {
                add(
                    Material3MenuItemData(
                        title = { Text(stringResource(R.string.clear_song_cache)) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.delete),
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onDismiss()
                            onClearCache()
                        }
                    )
                )
            }
        }
    )
}

@Composable
private fun PlaylistPopoverDownloadItems(
    downloadState: Int,
    showDownloadItem: Boolean,
    hasCompletedDownloads: Boolean,
    onDownload: () -> Unit,
    onRemoveDownload: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    if (showDownloadItem) {
        when (downloadState) {
            Download.STATE_COMPLETED -> PopoverMenuItem(
                title = stringResource(R.string.remove_download),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.offline),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    onDismiss()
                    (onRemoveDownload ?: onDownload)()
                },
            )
            Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> PopoverMenuItem(
                title = stringResource(R.string.downloading),
                leadingIcon = {
                    CircularProgressIndicator(
                        color = LocalContentColor.current,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = {
                    onDismiss()
                    onDownload()
                },
            )
            Download.STATE_FAILED -> PopoverMenuItem(
                title = stringResource(R.string.download_failed),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.error),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                accentColor = MaterialTheme.colorScheme.error,
                onClick = {
                    onDismiss()
                    onDownload()
                },
            )
            else -> PopoverMenuItem(
                title = stringResource(R.string.action_download),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.download),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    onDismiss()
                    onDownload()
                },
            )
        }
    }
    if (downloadState != Download.STATE_COMPLETED && hasCompletedDownloads && onRemoveDownload != null) {
        PopoverMenuItem(
            title = stringResource(R.string.remove_download),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.offline),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onRemoveDownload()
            },
        )
    }
}

@Composable
fun AutoPlaylistPopoverContent(
    title: String,
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    PopoverHeader(title = title)
    if (!isGuest) {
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
                onDismiss()
                onQueue()
            },
        )
    }
    PlaylistPopoverDownloadItems(
        downloadState = downloadState,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onDownload = onDownload,
        onRemoveDownload = onRemoveDownload,
        onDismiss = onDismiss,
    )
}

@Composable
fun TopPlaylistPopoverContent(
    title: String,
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
) {
    AutoPlaylistPopoverContent(
        title = title,
        downloadState = downloadState,
        onQueue = onQueue,
        onDownload = onDownload,
        onDismiss = onDismiss,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onRemoveDownload = onRemoveDownload,
    )
}

@Composable
fun CachePlaylistPopoverContent(
    title: String,
    downloadState: Int,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
    onClearCache: (() -> Unit)? = null,
) {
    AutoPlaylistPopoverContent(
        title = title,
        downloadState = downloadState,
        onQueue = onQueue,
        onDownload = onDownload,
        onDismiss = onDismiss,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onRemoveDownload = onRemoveDownload,
    )
    if (onClearCache != null) {
        PopoverDivider()
        PopoverMenuItem(
            title = stringResource(R.string.clear_song_cache),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.delete),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            accentColor = MaterialTheme.colorScheme.error,
            onClick = {
                onDismiss()
                onClearCache()
            },
        )
    }
}

@Composable
fun LocalPlaylistPopoverContent(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    context: Context,
    downloadState: Int,
    onEdit: () -> Unit,
    onSync: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    onModifyWithAi: () -> Unit,
    onQueue: () -> Unit,
    onDismiss: () -> Unit,
    showDownloadItem: Boolean = true,
    hasCompletedDownloads: Boolean = false,
    onRemoveDownload: (() -> Unit)? = null,
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost
    val isYouTubePlaylist = playlist.playlist.browseId != null

    PopoverHeader(title = playlist.playlist.name)

    if (playlist.playlist.isEditable) {
        PopoverMenuItem(
            title = stringResource(R.string.edit),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.edit),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onEdit()
            },
        )
    }

    if (isYouTubePlaylist) {
        PopoverMenuItem(
            title = stringResource(R.string.action_sync),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.sync),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onSync()
            },
        )
    }

    if (!isGuest) {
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
                onDismiss()
                onQueue()
            },
        )
    }

    PlaylistPopoverDownloadItems(
        downloadState = downloadState,
        showDownloadItem = showDownloadItem,
        hasCompletedDownloads = hasCompletedDownloads,
        onDownload = onDownload,
        onRemoveDownload = onRemoveDownload,
        onDismiss = onDismiss,
    )

    if (playlist.playlist.isEditable) {
        PopoverMenuItem(
            title = stringResource(R.string.modify_with_ai),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.sparks),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = {
                onDismiss()
                onModifyWithAi()
            },
        )
    }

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
            val shareText = if (isYouTubePlaylist) {
                "https://music.youtube.com/playlist?list=${playlist.playlist.browseId}"
            } else {
                songs.joinToString("\n") { it.song.song.title }
            }
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, shareText)
                type = "text/plain"
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
            onDismiss()
        },
    )

    if (playlist.playlist.isEditable) {
        PopoverDivider()
        PopoverMenuItem(
            title = stringResource(R.string.delete),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.delete),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            accentColor = MaterialTheme.colorScheme.error,
            onClick = {
                onDismiss()
                onDelete()
            },
        )
    }
}
