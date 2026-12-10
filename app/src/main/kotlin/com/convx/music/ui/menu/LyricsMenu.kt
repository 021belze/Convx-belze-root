/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.menu

import android.app.SearchManager
import android.content.Intent
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.convx.music.ui.component.GlassSwitchCompat as Switch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.convx.music.LocalDatabase
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.db.entities.LyricsEntity
import com.convx.music.db.entities.SongEntity
import com.convx.music.models.MediaMetadata
import com.convx.music.ui.component.DefaultDialog
import com.convx.music.ui.component.ListDialog
import com.convx.music.ui.component.Material3MenuGroup
import com.convx.music.ui.component.Material3MenuItemData
import com.convx.music.ui.component.NewAction
import com.convx.music.ui.component.NewActionGrid
import com.convx.music.ui.component.TextFieldDialog
import com.convx.music.viewmodels.LyricsMenuViewModel
import com.convx.music.constants.OpenRouterApiKey
import com.convx.music.constants.DeeplApiKey
import com.convx.music.constants.AiProviderKey
import com.convx.music.constants.TranslateLanguageKey
import com.convx.music.constants.TranslateModeKey
import com.convx.music.constants.OpenRouterBaseUrlKey
import com.convx.music.constants.OpenRouterModelKey
import com.convx.music.constants.DeeplFormalityKey
import com.convx.music.lyrics.LyricsTranslationHelper
import com.convx.music.utils.rememberPreference
import androidx.compose.runtime.collectAsState

private val WORD_SYNC_LYRICS_REGEX =
    Regex("""<\d{1,2}:\d{2}\.\d{2,3}>|<[^:>]+:\d+(?:\.\d+)?:\d+(?:\.\d+)?>""")
private val PREVIEW_STRIP_TAGS_REGEX =
    Regex("""<\d{1,3}:\d{2}(?:\.\d{1,3})?>\s*|\{agent:[^}]+\}|\{bg\}""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsMenu(
    lyricsProvider: () -> LyricsEntity?,
    songProvider: () -> SongEntity?,
    mediaMetadataProvider: () -> MediaMetadata,
    onDismiss: () -> Unit,
    onShowOffsetDialog: () -> Unit = {},
    viewModel: LyricsMenuViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    
    val openRouterApiKey by rememberPreference(OpenRouterApiKey, "")
    val deeplApiKey by rememberPreference(DeeplApiKey, "")
    val aiProvider by rememberPreference(AiProviderKey, "OpenRouter")
    val translateLanguage by rememberPreference(TranslateLanguageKey, "en")
    val translateMode by rememberPreference(TranslateModeKey, "Literal")
    val openRouterBaseUrl by rememberPreference(OpenRouterBaseUrlKey, "https://openrouter.ai/api/v1/chat/completions")
    val openRouterModel by rememberPreference(OpenRouterModelKey, "google/gemini-2.5-flash-lite")
    val deeplFormality by rememberPreference(DeeplFormalityKey, "default")

    val hasApiKey = if (aiProvider == "DeepL") deeplApiKey.isNotBlank() else openRouterApiKey.isNotBlank()

    // Observe the authoritative translation-active state from the singleton; this persists
    // correctly across menu open/close cycles and avoids the lyricsProvider() race condition.
    val hasTranslations by LyricsTranslationHelper.hasActiveTranslations.collectAsState()

    var showEditDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showEditDialog) {
        LyricsEditDialog(
            mediaMetadata = mediaMetadataProvider(),
            initialLyrics = lyricsProvider()?.lyrics.orEmpty(),
            onDismiss = { showEditDialog = false },
        )
    }

    var showSearchDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showSearchDialog) {
        LyricsSearchDialogs(
            mediaMetadata = mediaMetadataProvider(),
            onDismiss = { showSearchDialog = false },
            onCloseParent = onDismiss,
            viewModel = viewModel,
        )
    }

    var showRomanizationDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showRomanization by rememberSaveable { mutableStateOf(false) }
    var isChecked by remember { mutableStateOf(songProvider()?.romanizeLyrics ?: true) }

    var lyricsOffset by rememberSaveable { mutableIntStateOf(songProvider()?.lyricsOffset ?: 0) }

    // Sync isChecked with song changes
    LaunchedEffect(songProvider()) {
        isChecked = songProvider()?.romanizeLyrics ?: true
    }

    LaunchedEffect(songProvider()) {
        lyricsOffset = songProvider()?.lyricsOffset ?: 0
    }

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    LazyColumn(
        contentPadding = PaddingValues(
            start = 0.dp,
            top = 0.dp,
            end = 0.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        item {
            val rawLyricsText = lyricsProvider()?.lyrics.orEmpty()
            val currentLyricsHasWordSync = WORD_SYNC_LYRICS_REGEX.containsMatchIn(rawLyricsText)
            NewActionGrid(
                actions = listOf(
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.edit),
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        text = stringResource(R.string.edit),
                        onClick = {
                            showEditDialog = true
                        }
                    ),
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.cached),
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        text = stringResource(R.string.refetch),
                        onClick = {
                            onDismiss()
                            viewModel.refetchLyrics(mediaMetadataProvider(), lyricsProvider())
                        }
                    ),
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        text = stringResource(R.string.search),
                        onClick = {
                            showSearchDialog = true
                        }
                    ),
                    NewAction(
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.mic),
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = if (currentLyricsHasWordSync) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        text = if (currentLyricsHasWordSync) "${stringResource(R.string.karaoke)} ✓" else stringResource(R.string.karaoke),
                        onClick = {
                            onDismiss()
                            if (currentLyricsHasWordSync) {
                                Toast.makeText(context, context.getString(R.string.karaoke_already_active), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, context.getString(R.string.searching_karaoke_lyrics), Toast.LENGTH_SHORT).show()
                                viewModel.refetchWithLrcLibPriority(mediaMetadataProvider(), lyricsProvider())
                            }
                        }
                    )
                ),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp)
            )
        }

        item {
            Material3MenuGroup(
                items = buildList {
                    // Lyrics translation option (uses Google Translate when no AI API key is configured)
                    add(
                            Material3MenuItemData(
                                title = { Text(stringResource(R.string.ai_lyrics_translation)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.translate),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    if (hasTranslations) {
                                        // Remove translations
                                        lyricsProvider()?.let { lyrics ->
                                            val clearedLyrics = LyricsTranslationHelper.clearTranslations(lyrics)
                                            database.query {
                                                upsert(clearedLyrics)
                                            }
                                            // Resets hasActiveTranslations and clears in-memory translations
                                            LyricsTranslationHelper.triggerClearTranslations()
                                        }
                                    } else {
                                        // Trigger translation
                                        LyricsTranslationHelper.triggerManualTranslation()
                                    }
                                },
                                trailingContent = {
                                    Switch(
                                        checked = hasTranslations,
                                        onCheckedChange = { newCheckedState ->
                                            if (newCheckedState) {
                                                // Enable translations – hasActiveTranslations updates when done
                                                LyricsTranslationHelper.triggerManualTranslation()
                                            } else {
                                                // Disable translations – triggerClearTranslations resets hasActiveTranslations
                                                lyricsProvider()?.let { lyrics ->
                                                    val clearedLyrics = LyricsTranslationHelper.clearTranslations(lyrics)
                                                    database.query {
                                                        upsert(clearedLyrics)
                                                    }
                                                    LyricsTranslationHelper.triggerClearTranslations()
                                                }
                                            }
                                        },
                                    )
                                },
                            )
                        )
                    
                    
                    add(
                        Material3MenuItemData(
                            title = { Text(stringResource(R.string.lyrics_offset)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.fast_forward),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                onDismiss()
                                onShowOffsetDialog()
                            },
                            trailingContent = {
                                Text(
                                    text = "${if (lyricsOffset >= 0) "+" else ""}${lyricsOffset}ms",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                    )
                    
                    add(
                        Material3MenuItemData(
                            title = { Text(text = stringResource(R.string.romanize_current_track)) },
                            icon = {
                                Icon(
                                    painter = painterResource(R.drawable.language_korean_latin),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                isChecked = !isChecked
                                songProvider()?.let { song ->
                                    database.query {
                                        upsert(song.copy(romanizeLyrics = isChecked))
                                    }
                                }
                            },
                            trailingContent = {
                                Switch(
                                    checked = isChecked,
                                    onCheckedChange = { newCheckedState ->
                                        isChecked = newCheckedState
                                        songProvider()?.let { song ->
                                            database.query {
                                                upsert(song.copy(romanizeLyrics = newCheckedState))
                                            }
                                        }
                                    }
                                )
                            }
                        )
                    )
                }
            )
        }
    }
    
    /* if (showRomanizationDialog) {
        var isChecked by remember { mutableStateOf(songProvider()?.romanizeLyrics ?: true) }

        // Sync with song changes
        LaunchedEffect(songProvider()) {
            isChecked = songProvider()?.romanizeLyrics ?: true
        }

        DefaultDialog(
            onDismiss = { showRomanizationDialog = false },
            title = { Text(stringResource(R.string.romanization)) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        // Toggle isChecked when the row is clicked
                        isChecked = !isChecked
                        songProvider()?.let { song ->
                            database.query {
                                upsert(song.copy(romanizeLyrics = isChecked))
                            }
                        }
                    }
                    .padding(vertical = 8.dp, horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.romanize_current_track),
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = isChecked,
                    onCheckedChange = { newCheckedState ->
                        isChecked = newCheckedState
                        songProvider()?.let { song ->
                            database.query {
                                upsert(song.copy(romanizeLyrics = newCheckedState))
                            }
                        }
                    }
                )
            }
        }
    } */
}

/** Standalone lyrics manual editor dialog reusable from both LyricsMenu and Player popovers. */
@Composable
fun LyricsEditDialog(
    mediaMetadata: MediaMetadata,
    initialLyrics: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    TextFieldDialog(
        onDismiss = onDismiss,
        icon = { Icon(painter = painterResource(R.drawable.edit), contentDescription = null) },
        title = { Text(text = mediaMetadata.title) },
        initialTextFieldValue = TextFieldValue(initialLyrics),
        singleLine = false,
        onDone = { edited ->
            runCatching {
                val entryPoint = dagger.hilt.android.EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    com.convx.music.di.LyricsHelperEntryPoint::class.java,
                )
                entryPoint.lyricsHelper().evictCache(mediaMetadata.id)
            }
            database.query {
                upsert(
                    LyricsEntity(
                        id = mediaMetadata.id,
                        lyrics = edited,
                        provider = "Manual",
                    ),
                )
            }
        },
    )
}

/** Standalone lyrics search input + result picker dialogs reusable across sheets and popovers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSearchDialogs(
    mediaMetadata: MediaMetadata,
    onDismiss: () -> Unit,
    onCloseParent: () -> Unit = onDismiss,
    viewModel: LyricsMenuViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val isNetworkAvailable by viewModel.isNetworkAvailable.collectAsState()
    var showSearchResultDialog by rememberSaveable(mediaMetadata.id) { mutableStateOf(false) }

    val (titleField, onTitleFieldChange) = rememberSaveable(mediaMetadata.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(text = mediaMetadata.title))
    }
    val (artistField, onArtistFieldChange) = rememberSaveable(mediaMetadata.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(text = mediaMetadata.artists.joinToString { it.name }))
    }

    DefaultDialog(
        onDismiss = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.search),
                contentDescription = null,
            )
        },
        title = { Text(stringResource(R.string.search_lyrics)) },
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }

            Spacer(Modifier.width(8.dp))

            TextButton(
                onClick = {
                    onDismiss()
                    onCloseParent()
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_WEB_SEARCH).apply {
                                putExtra(
                                    SearchManager.QUERY,
                                    "${artistField.text} ${titleField.text} lyrics",
                                )
                            },
                        )
                    } catch (_: Exception) {
                    }
                },
            ) {
                Text(stringResource(R.string.search_online))
            }

            Spacer(Modifier.width(8.dp))

            TextButton(
                enabled = titleField.text.isNotBlank() || artistField.text.isNotBlank(),
                onClick = {
                    val trimmedTitle = titleField.text.trim()
                    val trimmedArtist = artistField.text.trim()
                    if (trimmedTitle.isEmpty() && trimmedArtist.isEmpty()) return@TextButton
                    val originalArtists = mediaMetadata.artists.joinToString { it.name }.trim()
                    val userEditedQuery = !trimmedTitle.equals(mediaMetadata.title.trim(), ignoreCase = true) ||
                        !trimmedArtist.equals(originalArtists, ignoreCase = true)
                    val searchAlbum = if (userEditedQuery) null else mediaMetadata.album?.title
                    val effectiveDuration = mediaMetadata.duration.takeIf { it > 0 }
                        ?: playerConnection?.player?.duration
                            ?.takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0L }
                            ?.let { (it / 1000L).toInt().coerceAtLeast(1) }
                        ?: -1
                    // Try search regardless of network status indicator as it might be a false negative.
                    viewModel.search(
                        mediaMetadata.id,
                        trimmedTitle,
                        trimmedArtist,
                        effectiveDuration,
                        searchAlbum,
                    )
                    showSearchResultDialog = true
                    if (!isNetworkAvailable) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.error_no_internet),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
    ) {
        OutlinedTextField(
            value = titleField,
            onValueChange = onTitleFieldChange,
            singleLine = true,
            label = { Text(stringResource(R.string.song_title)) },
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = artistField,
            onValueChange = onArtistFieldChange,
            singleLine = true,
            label = { Text(stringResource(R.string.song_artists)) },
        )
    }

    if (showSearchResultDialog) {
        val results by viewModel.results.collectAsState()
        val isLoading by viewModel.isLoading.collectAsState()
        var expandedItemIndex by rememberSaveable { mutableIntStateOf(-1) }
        val activeDurationSec by androidx.compose.runtime.produceState(
            initialValue = mediaMetadata.duration.takeIf { it > 0 } ?: -1,
            key1 = mediaMetadata.id,
            key2 = mediaMetadata.duration,
            key3 = playerConnection,
        ) {
            if (mediaMetadata.duration > 0) {
                value = mediaMetadata.duration
                return@produceState
            }
            repeat(15) {
                val liveMs = playerConnection?.player?.duration
                    ?.takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0L }
                if (liveMs != null) {
                    value = (liveMs / 1000L).toInt().coerceAtLeast(1)
                    return@produceState
                }
                kotlinx.coroutines.delay(200L)
            }
        }

        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose {
                viewModel.cancelSearch()
            }
        }

        ListDialog(
            onDismiss = {
                viewModel.cancelSearch()
                showSearchResultDialog = false
            },
        ) {
            itemsIndexed(results) { index, result ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.cancelSearch()
                            viewModel.evictCache(
                                mediaMetadata.id,
                                mediaMetadata.title,
                                mediaMetadata.artists.joinToString { it.name },
                            )
                            database.query {
                                upsert(
                                    LyricsEntity(
                                        id = mediaMetadata.id,
                                        lyrics = result.lyrics,
                                        provider = "${com.convx.music.lyrics.LyricsProviderRegistry.MANUAL_PREFIX}${result.providerName}",
                                    ),
                                )
                                updateLyricsOffset(mediaMetadata.id, 0)
                            }
                            showSearchResultDialog = false
                            onDismiss()
                            onCloseParent()
                        }
                        .padding(12.dp)
                        .animateContentSize(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val headerText = listOfNotNull(
                            result.trackName?.takeIf { it.isNotBlank() },
                            result.artistName?.takeIf { it.isNotBlank() },
                        ).joinToString(" — ")
                        if (headerText.isNotEmpty()) {
                            Text(
                                text = headerText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        result.albumName?.takeIf { it.isNotBlank() }?.let { albumName ->
                            Text(
                                text = albumName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }

                        val previewText = remember(result.lyrics, index == expandedItemIndex) {
                            if (index == expandedItemIndex) {
                                PREVIEW_STRIP_TAGS_REGEX.replace(result.lyrics, "")
                            } else {
                                PREVIEW_STRIP_TAGS_REGEX.replace(result.lyrics, "")
                                    .lineSequence()
                                    .filter { it.isNotBlank() }
                                    .take(2)
                                    .joinToString("\n")
                            }
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (index == expandedItemIndex) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )

                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LyricsMetaBadge(text = result.providerName)

                            val syncLabel = when {
                                result.isWordSynced -> stringResource(R.string.lyrics_badge_karaoke)
                                result.isSynced -> stringResource(R.string.lyrics_badge_synced)
                                else -> stringResource(R.string.lyrics_badge_plain)
                            }
                            LyricsMetaBadge(
                                text = syncLabel,
                                highlighted = result.isWordSynced,
                            )

                            result.variantTag?.let { variant ->
                                LyricsMetaBadge(text = variant)
                            }

                            if (result.isAutoTempo && !result.providerName.contains("Auto-Tempo", ignoreCase = true)) {
                                LyricsMetaBadge(
                                    text = stringResource(R.string.lyrics_badge_auto_tempo),
                                    highlighted = true,
                                )
                            }

                            result.durationSeconds?.takeIf { it > 0 }?.let { candDur ->
                                val durFormatted = formatDurationShort(candDur)
                                val deltaText = if (activeDurationSec > 0) {
                                    val delta = candDur - activeDurationSec
                                    when {
                                        kotlin.math.abs(delta) <= 2 -> "$durFormatted · ${stringResource(R.string.lyrics_duration_exact)}"
                                        delta > 0 -> "$durFormatted · +${delta}s"
                                        else -> "$durFormatted · ${delta}s"
                                    }
                                } else {
                                    durFormatted
                                }
                                val isWarning = activeDurationSec > 0 && kotlin.math.abs(candDur - activeDurationSec) > 10
                                val isExact = activeDurationSec > 0 && kotlin.math.abs(candDur - activeDurationSec) <= 2
                                LyricsMetaBadge(
                                    text = deltaText,
                                    highlighted = isExact,
                                    warning = isWarning,
                                )
                            }

                            if (result.isSynced) {
                                val vocalText = result.firstVocalSeconds?.let { formatDurationShort(it.toInt()) }
                                    ?: com.convx.music.lyrics.LyricsUtils.TIME_REGEX.find(result.lyrics)
                                        ?.let { match -> "${match.groupValues[1]}:${match.groupValues[2]}" }
                                if (!vocalText.isNullOrBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.sync),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                text = vocalText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            expandedItemIndex = if (expandedItemIndex == index) -1 else index
                        },
                    ) {
                        Icon(
                            painter = painterResource(
                                if (index == expandedItemIndex) R.drawable.expand_less else R.drawable.expand_more
                            ),
                            contentDescription = null,
                        )
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CircularWavyProgressIndicator()
                    }
                }
            }

            if (!isLoading && results.isEmpty()) {
                item {
                    Text(
                        text = context.getString(R.string.lyrics_not_found),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsMetaBadge(
    text: String,
    highlighted: Boolean = false,
    warning: Boolean = false,
) {
    val containerColor = when {
        warning -> MaterialTheme.colorScheme.errorContainer
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        warning -> MaterialTheme.colorScheme.onErrorContainer
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun formatDurationShort(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val min = safe / 60
    val sec = safe % 60
    return "$min:${sec.toString().padStart(2, '0')}"
}
