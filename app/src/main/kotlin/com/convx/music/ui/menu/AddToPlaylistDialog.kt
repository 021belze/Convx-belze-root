/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.menu

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.convx.music.utils.listItemShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.music.innertube.YouTube
import com.music.innertube.utils.parseCookieString
import com.convx.music.extensions.hasAuthCookie
import com.convx.music.LocalDatabase
import com.convx.music.R
import com.convx.music.constants.AddToPlaylistSortDescendingKey
import com.convx.music.constants.AddToPlaylistSortTypeKey
import com.convx.music.constants.InnerTubeCookieKey
import com.convx.music.constants.ListThumbnailSize
import com.convx.music.constants.PlaylistSortType
import com.convx.music.db.entities.Playlist
import com.convx.music.ui.component.CreatePlaylistDialog
import com.convx.music.ui.component.DefaultDialog
import com.convx.music.ui.component.ListDialog
import com.convx.music.ui.component.ListItem
import com.convx.music.ui.component.PlaylistListItem
import com.convx.music.ui.component.SortHeader
import com.convx.music.utils.rememberEnumPreference
import com.convx.music.utils.rememberPreference
import com.convx.music.viewmodels.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AddToPlaylistDialog(
    isVisible: Boolean,
    allowSyncing: Boolean = true,
    initialTextFieldValue: String? = null,
    onGetSong: suspend (Playlist) -> List<String>, // list of song ids. Songs should be inserted to database in this function.
    onDismiss: () -> Unit,
    viewModel: PlaylistsViewModel = hiltViewModel()
) {
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val (sortType, onSortTypeChange) = rememberEnumPreference(
        AddToPlaylistSortTypeKey,
        PlaylistSortType.NAME
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(
        AddToPlaylistSortDescendingKey,
        false
    )
    val playlists by viewModel.allPlaylists.collectAsState()
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        innerTubeCookie.hasAuthCookie()
    }
    var showCreatePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showDuplicateDialog by remember {
        mutableStateOf(false)
    }
    var selectedPlaylist by remember {
        mutableStateOf<Playlist?>(null)
    }
    var songIds by remember {
        mutableStateOf<List<String>?>(null) // list is not saveable
    }
    var duplicates by remember {
        mutableStateOf(emptyList<String>())
    }
    var isAdding by remember {
        mutableStateOf(false)
    }
    LaunchedEffect(isVisible) {
        if (!isVisible) {
            songIds = null
            duplicates = emptyList()
            selectedPlaylist = null
            isAdding = false
        }
    }
    var searchQuery by rememberSaveable {
        mutableStateOf("")
    }
    val filteredPlaylists = remember(playlists, searchQuery) {
        if (searchQuery.isBlank()) {
            playlists
        } else {
            playlists.filter { it.playlist.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    if (isVisible) {
        val totalItemsCount = 1 + filteredPlaylists.size
        ListDialog(
            onDismiss = onDismiss,
        ) {
            item {
                ListItem(
                    title = stringResource(R.string.create_playlist),
                    thumbnailContent = {
                        Image(
                            painter = painterResource(R.drawable.add),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                            modifier = Modifier.size(ListThumbnailSize)
                        )
                    },
                    shape = listItemShape(index = 0, count = totalItemsCount),
                    modifier = Modifier.clickable {
                        showCreatePlaylistDialog = true
                    }
                )
            }

            if (playlists.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { 
                            Text(
                                text = stringResource(R.string.search),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            ) 
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        painter = painterResource(R.drawable.close),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            cursorColor = MaterialTheme.colorScheme.primary,
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            if (playlists.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 16.dp),
                    ) {
                        SortHeader(
                            sortType = sortType,
                            sortDescending = sortDescending,
                            onSortTypeChange = onSortTypeChange,
                            onSortDescendingChange = onSortDescendingChange,
                            sortTypeText = { sortType ->
                                when (sortType) {
                                    PlaylistSortType.CREATE_DATE -> R.string.sort_by_create_date
                                    PlaylistSortType.NAME -> R.string.sort_by_name
                                    PlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
                                    PlaylistSortType.LAST_UPDATED -> R.string.sort_by_last_updated
                                }
                            },
                        )
                    }
                }
            }

            if (filteredPlaylists.isEmpty() && searchQuery.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_results_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }

            itemsIndexed(filteredPlaylists) { index, playlist ->
                PlaylistListItem(
                    playlist = playlist,
                    shape = listItemShape(index = index + 1, count = totalItemsCount),
                    modifier = Modifier.clickable {
                        if (isAdding) return@clickable
                        isAdding = true
                        selectedPlaylist = playlist
                        coroutineScope.launch(Dispatchers.IO) {
                            try {
                                val resolvedIds = (songIds ?: onGetSong(playlist)).distinct()
                                val foundDuplicates = database.playlistDuplicates(playlist.id, resolvedIds)
                                withContext(Dispatchers.Main) {
                                    songIds = resolvedIds
                                    duplicates = foundDuplicates
                                }
                                if (foundDuplicates.isNotEmpty()) {
                                    withContext(Dispatchers.Main) {
                                        showDuplicateDialog = true
                                    }
                                } else {
                                    if (resolvedIds.isNotEmpty()) {
                                        withContext(kotlinx.coroutines.NonCancellable) {
                                            database.addSongToPlaylist(playlist, resolvedIds)
                                        }
                                        val remoteBrowseId = if (isLoggedIn && allowSyncing) playlist.playlist.browseId else null
                                        if (remoteBrowseId != null) {
                                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
                                                resolvedIds
                                                    .filter { id ->
                                                        !id.startsWith("content://") &&
                                                            !id.startsWith("file://") &&
                                                            database.getSongByIdBlocking(id)?.song?.isLocal != true
                                                    }
                                                    .forEach { songId ->
                                                        runCatching { YouTube.addToPlaylist(remoteBrowseId, songId) }
                                                    }
                                            }
                                        }
                                    }
                                    withContext(Dispatchers.Main) {
                                        onDismiss()
                                    }
                                }
                            } finally {
                                withContext(Dispatchers.Main) {
                                    isAdding = false
                                }
                            }
                        }
                    }
                )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            initialTextFieldValue = initialTextFieldValue,
            allowSyncing = allowSyncing
        )
    }

    // duplicate songs warning
        if (showDuplicateDialog) {
            DefaultDialog(
                title = { Text(stringResource(R.string.duplicates)) },
                buttons = {
                    TextButton(
                        onClick = {
                            if (isAdding) return@TextButton
                            val targetPlaylist = selectedPlaylist ?: return@TextButton
                            val toAdd = songIds.orEmpty().filter { !duplicates.contains(it) }
                            isAdding = true
                            showDuplicateDialog = false
                            if (toAdd.isEmpty()) {
                                isAdding = false
                                onDismiss()
                                return@TextButton
                            }
                            coroutineScope.launch(Dispatchers.IO) {
                                try {
                                    withContext(kotlinx.coroutines.NonCancellable) {
                                        database.addSongToPlaylist(targetPlaylist, toAdd)
                                    }
                                    val remoteBrowseId = if (isLoggedIn && allowSyncing) targetPlaylist.playlist.browseId else null
                                    if (remoteBrowseId != null) {
                                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
                                            toAdd
                                                .filter { id ->
                                                    !id.startsWith("content://") &&
                                                        !id.startsWith("file://") &&
                                                        database.getSongByIdBlocking(id)?.song?.isLocal != true
                                                }
                                                .forEach { songId ->
                                                    runCatching { YouTube.addToPlaylist(remoteBrowseId, songId) }
                                                }
                                        }
                                    }
                                } finally {
                                    withContext(Dispatchers.Main) {
                                        isAdding = false
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.skip_duplicates))
                    }

                    TextButton(
                        onClick = {
                            if (isAdding) return@TextButton
                            val targetPlaylist = selectedPlaylist ?: return@TextButton
                            val toAdd = songIds.orEmpty()
                            isAdding = true
                            showDuplicateDialog = false
                            if (toAdd.isEmpty()) {
                                isAdding = false
                                onDismiss()
                                return@TextButton
                            }
                            coroutineScope.launch(Dispatchers.IO) {
                                try {
                                    withContext(kotlinx.coroutines.NonCancellable) {
                                        database.addSongToPlaylist(targetPlaylist, toAdd)
                                    }
                                    val remoteBrowseId = if (isLoggedIn && allowSyncing) targetPlaylist.playlist.browseId else null
                                    if (remoteBrowseId != null) {
                                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
                                            toAdd
                                                .filter { id ->
                                                    !id.startsWith("content://") &&
                                                        !id.startsWith("file://") &&
                                                        database.getSongByIdBlocking(id)?.song?.isLocal != true
                                                }
                                                .forEach { songId ->
                                                    runCatching { YouTube.addToPlaylist(remoteBrowseId, songId) }
                                                }
                                        }
                                    }
                                } finally {
                                    withContext(Dispatchers.Main) {
                                        isAdding = false
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.add_anyway))
                    }

                    TextButton(
                        onClick = {
                            showDuplicateDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
                onDismiss = {
                    showDuplicateDialog = false
                }
            ) {
                Text(
                    text = if (duplicates.size == 1) {
                        stringResource(R.string.duplicates_description_single)
                    } else {
                        stringResource(R.string.duplicates_description_multiple, duplicates.size)
                    },
                    textAlign = TextAlign.Start,
                    modifier = Modifier.align(Alignment.Start)
                )
            }
        }
}
