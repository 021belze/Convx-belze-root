/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.convx.music.LocalDatabase
import com.convx.music.R
import com.convx.music.ai.AiPlaylistModifier
import com.convx.music.db.entities.PlaylistSong
import com.convx.music.ui.component.LocalDialogDarkGlass
import com.convx.music.ui.component.ProvideDarkGlassDialogTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiModifyPlaylistDialog(
    playlistId: String,
    currentSongs: List<PlaylistSong>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()

    var prompt by remember { mutableStateOf("") }
    var logs by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }

    val darkGlass = LocalDialogDarkGlass.current

    Dialog(
        onDismissRequest = {
            if (!isProcessing) {
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ProvideDarkGlassDialogTheme(darkGlass) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .wrapContentHeight(),
                shape = RoundedCornerShape(24.dp),
                color = if (darkGlass) Color(0xFF1C1C1E).copy(alpha = 0.94f) else MaterialTheme.colorScheme.surface,
                border = if (darkGlass) BorderStroke(0.75.dp, Color.White.copy(alpha = 0.24f)) else null,
                tonalElevation = if (darkGlass) 0.dp else 6.dp
            ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.modify_with_ai),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!isProcessing) {
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text(stringResource(R.string.modify_with_ai_desc)) },
                        placeholder = { Text(stringResource(R.string.ai_modify_prompt_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        enabled = true,
                        minLines = 3
                    )

                    if (logs.isNotEmpty()) {
                        Text(text = stringResource(R.string.ai_modify_logs_label), style = MaterialTheme.typography.bodyMedium)
                        val scrollState = rememberScrollState()
                        Text(
                            text = logs,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 120.dp)
                                .verticalScroll(scrollState),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(android.R.string.cancel))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (prompt.isNotBlank()) {
                                    isProcessing = true
                                    logs = context.getString(R.string.ai_modify_starting) + "\n"
                                    coroutineScope.launch {
                                        val succeeded = AiPlaylistModifier.modifyPlaylist(
                                            context = context,
                                            playlistId = playlistId,
                                            currentSongs = currentSongs,
                                            userPrompt = prompt,
                                            onLog = { newLog ->
                                                withContext(Dispatchers.Main) {
                                                    logs = newLog + "\n" + logs
                                                }
                                            },
                                            database = database,
                                        )
                                        isProcessing = false
                                        if (succeeded) {
                                            onDismiss()
                                        }
                                    }
                                }
                            },
                            enabled = prompt.isNotBlank()
                        ) {
                            Text(stringResource(R.string.ai_modify_start))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                        val processingFallback = stringResource(R.string.ai_modify_processing)
                        val latestLog = logs.split("\n").firstOrNull { it.isNotBlank() } ?: processingFallback
                        Text(
                            text = latestLog,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        }
    }
}
