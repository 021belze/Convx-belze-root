package com.convx.music.ui.utils

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.convx.music.LocalDatabase
import com.convx.music.R
import com.convx.music.db.entities.SongEntity
import com.convx.music.lyrics.LyricsUtils
import kotlinx.coroutines.FlowPreview
import kotlin.math.roundToInt

@OptIn(FlowPreview::class)
@Composable
fun ShowOffsetDialog(songProvider: () -> SongEntity?) {
    val database = LocalDatabase.current
    val maxOffset = LyricsUtils.MAX_LYRICS_OFFSET_MS
    val activeSong = songProvider()
    val activeSongId = activeSong?.id
    var isDragging by remember(activeSongId) { mutableStateOf(false) }
    var hasPendingEdit by remember(activeSongId) { mutableStateOf(false) }
    var awaitingDbOffset by remember(activeSongId) { mutableStateOf<Int?>(null) }
    var lyricsOffset by rememberSaveable(activeSongId) {
        mutableIntStateOf((activeSong?.lyricsOffset ?: 0).coerceIn(-maxOffset, maxOffset))
    }
    var textFieldValue by rememberSaveable(activeSongId) {
        mutableStateOf(lyricsOffset.toString())
    }
    val offsetFlushHolder = remember(activeSongId) {
        object {
            var offset: Int = lyricsOffset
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
            lyricsOffset = dbOffset.coerceIn(-maxOffset, maxOffset)
            textFieldValue = lyricsOffset.toString()
        }
    }

    LaunchedEffect(activeSongId, lyricsOffset, hasPendingEdit) {
        val songId = activeSongId ?: return@LaunchedEffect
        if (!hasPendingEdit) return@LaunchedEffect
        if (lyricsOffset == activeSong?.lyricsOffset) {
            hasPendingEdit = false
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(200L)
        val targetOffset = lyricsOffset
        awaitingDbOffset = targetOffset
        hasPendingEdit = false
        database.query {
            updateLyricsOffset(songId, targetOffset)
        }
    }

    DisposableEffect(activeSongId) {
        onDispose {
            val dbOffset = offsetFlushHolder.dbOffset
            if (activeSongId != null && offsetFlushHolder.pending && dbOffset != null && offsetFlushHolder.offset != dbOffset) {
                val targetOffset = offsetFlushHolder.offset
                database.query {
                    updateLyricsOffset(activeSongId, targetOffset)
                }
            }
        }
    }

    fun applyOffset(newOffset: Int) {
        val clamped = newOffset.coerceIn(-maxOffset, maxOffset)
        hasPendingEdit = true
        lyricsOffset = clamped
        textFieldValue = clamped.toString()
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.fast_forward),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.lyrics_offset),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            TextField(
                value = textFieldValue,
                onValueChange = { newText ->
                    val sanitized = newText.filter {
                        it.isDigit() || (it == '-' && newText.indexOf('-') == 0)
                    }

                    val limited = if (sanitized.startsWith('-')) {
                        sanitized.take(6)
                    } else {
                        sanitized.take(5)
                    }

                    textFieldValue = limited

                    when {
                        limited.isEmpty() -> {
                            hasPendingEdit = true
                            lyricsOffset = 0
                            textFieldValue = "0"
                        }

                        limited == "-" -> {
                        }

                        else -> {
                            limited.toIntOrNull()?.let { parsedValue ->
                                val clampedValue = parsedValue.coerceIn(-maxOffset, maxOffset)
                                hasPendingEdit = true
                                lyricsOffset = clampedValue

                                if (parsedValue != clampedValue) {
                                    textFieldValue = clampedValue.toString()
                                }

                                if (clampedValue == 0 && limited.startsWith('-')) {
                                    textFieldValue = "0"
                                }
                            }
                        }
                    }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.displaySmall.copy(
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold
                ),
                modifier = Modifier.widthIn(min = 120.dp, max = 160.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                    unfocusedIndicatorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = MaterialTheme.colorScheme.error
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                )
            )

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = "ms",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )

            if (lyricsOffset != 0) {
                Spacer(Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        applyOffset(0)
                    }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.replay),
                        tint = MaterialTheme.colorScheme.primary,
                        contentDescription = "Reset"
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = {
                    applyOffset(lyricsOffset - 50)
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.remove),
                    contentDescription = "Decrease"
                )
            }

            Slider(
                value = lyricsOffset.toFloat().coerceIn(-maxOffset.toFloat(), maxOffset.toFloat()),
                onValueChange = { newValue ->
                    isDragging = true
                    val rounded = ((newValue / 50f).roundToInt() * 50).coerceIn(-maxOffset, maxOffset)
                    applyOffset(rounded)
                },
                onValueChangeFinished = {
                    isDragging = false
                    activeSongId?.let { songId ->
                        if (lyricsOffset != activeSong?.lyricsOffset) {
                            val targetOffset = lyricsOffset
                            awaitingDbOffset = targetOffset
                            database.query {
                                updateLyricsOffset(songId, targetOffset)
                            }
                        }
                    }
                    hasPendingEdit = false
                },
                valueRange = -maxOffset.toFloat()..maxOffset.toFloat(),
                steps = 0,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = {
                    applyOffset(lyricsOffset + 50)
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.add),
                    contentDescription = "Increase"
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 48.dp)
        ) {
            Text(
                text = "-${maxOffset}ms",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "+${maxOffset}ms",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
