/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.text.Layout
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.blur
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import com.convx.music.ui.component.backdrop.catalog.utils.InteractiveHighlight
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.convx.music.LocalDatabase
import com.convx.music.models.toMediaMetadata
import com.convx.music.LocalListenTogetherManager
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.constants.DarkModeKey
import com.convx.music.constants.LyricsAnimationStyle
import com.convx.music.constants.LyricsAnimationStyleKey
import com.convx.music.constants.LyricsClickKey
import com.convx.music.constants.LyricsGlowEffectKey
import com.convx.music.constants.LyricsLineSpacingKey
import com.convx.music.constants.LyricsRomanizeAsMainKey
import com.convx.music.constants.LyricsRomanizeBelarusianKey
import com.convx.music.constants.LyricsRomanizeBulgarianKey
import com.convx.music.constants.LyricsRomanizeChineseKey
import com.convx.music.constants.LyricsRomanizeCyrillicByLineKey
import com.convx.music.constants.LyricsRomanizeHindiKey
import com.convx.music.constants.LyricsRomanizePunjabiKey
import com.convx.music.constants.LyricsRomanizeGreekKey
import com.convx.music.constants.LyricsRomanizeJapaneseKey
import com.convx.music.constants.LyricsRomanizeKoreanKey
import com.convx.music.constants.LyricsRomanizeKyrgyzKey
import com.convx.music.constants.LyricsRomanizeMacedonianKey
import com.convx.music.constants.LyricsRomanizeRussianKey
import com.convx.music.constants.LyricsRomanizeSerbianKey
import com.convx.music.constants.LyricsRomanizeUkrainianKey
import com.convx.music.constants.LyricsStandardBlurKey
import com.convx.music.constants.LyricsScrollKey
import com.convx.music.constants.LyricsTextPositionKey
import com.convx.music.constants.LyricsTextSizeKey
import com.convx.music.constants.PlayerBackgroundStyle
import com.convx.music.constants.OpenRouterApiKey
import com.convx.music.constants.DeeplApiKey
import com.convx.music.constants.AiProviderKey
import com.convx.music.constants.OpenRouterBaseUrlKey
import com.convx.music.constants.OpenRouterModelKey
import com.convx.music.constants.TranslateLanguageKey
import com.convx.music.constants.TranslateModeKey
import com.convx.music.constants.DeeplFormalityKey
import com.convx.music.constants.PlayerBackgroundStyleKey
import com.convx.music.db.entities.LyricsEntity
import com.convx.music.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.convx.music.di.LyricsHelperEntryPoint
import dagger.hilt.android.EntryPointAccessors
import com.convx.music.lyrics.LyricsEntry
import com.convx.music.lyrics.LyricsUtils
import com.convx.music.lyrics.WordTimestamp
import com.convx.music.lyrics.LyricsUtils.findCurrentLineIndex
import com.convx.music.lyrics.LyricsUtils.isBelarusian
import com.convx.music.lyrics.LyricsUtils.isBulgarian
import com.convx.music.lyrics.LyricsUtils.isChinese
import com.convx.music.lyrics.LyricsUtils.isHindi
import com.convx.music.lyrics.LyricsUtils.isPunjabi
import com.convx.music.lyrics.LyricsUtils.isGreek
import com.convx.music.lyrics.LyricsUtils.isJapanese
import com.convx.music.lyrics.LyricsUtils.isKorean
import com.convx.music.lyrics.LyricsUtils.isKyrgyz
import com.convx.music.lyrics.LyricsUtils.isMacedonian
import com.convx.music.lyrics.LyricsUtils.isRussian
import com.convx.music.lyrics.LyricsUtils.isSerbian
import com.convx.music.lyrics.LyricsUtils.isUkrainian
import com.convx.music.lyrics.LyricsUtils.isValidLrcForDuration
import com.convx.music.lyrics.LyricsUtils.parseLyrics
import com.convx.music.lyrics.LyricsUtils.romanizeChinese
import com.convx.music.lyrics.LyricsUtils.romanizeHindi
import com.convx.music.lyrics.LyricsUtils.romanizePunjabi
import com.convx.music.lyrics.LyricsUtils.romanizeGreek
import com.convx.music.lyrics.LyricsUtils.romanizeCyrillic
import com.convx.music.lyrics.LyricsUtils.romanizeJapanese
import com.convx.music.lyrics.LyricsUtils.romanizeKorean
import com.convx.music.lyrics.LyricsTranslationHelper
import com.convx.music.ui.component.shimmer.ShimmerHost
import com.convx.music.ui.component.shimmer.TextPlaceholder
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.screens.settings.DarkMode
import com.convx.music.ui.screens.settings.LyricsPosition
import com.convx.music.ui.utils.FluidMotion
import com.convx.music.ui.utils.fadingEdge
import com.convx.music.ui.utils.pressWobble
import com.convx.music.utils.ComposeToImage
import com.convx.music.utils.rememberEnumPreference
import com.convx.music.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@SuppressLint("UnusedBoxWithConstraintsScope", "StringFormatInvalid")
@Composable
fun Lyrics(
    sliderPositionProvider: () -> Long?,
    modifier: Modifier = Modifier,
    showLyrics: Boolean,
    isLyricsExpanded: Boolean = false,
    onToggleLyricsExpanded: (() -> Unit)? = null,
    showProviderAndMenu: Boolean = true,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val configuration = LocalWindowInfo.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val canControl by listenTogetherManager?.canControl?.collectAsState(initial = true)
        ?: remember { mutableStateOf(true) }
    val isGuest = !canControl

    val lyricsTextPosition by rememberEnumPreference(LyricsTextPositionKey, LyricsPosition.LEFT)
    val changeLyrics by rememberPreference(LyricsClickKey, true)
    val scrollLyrics by rememberPreference(LyricsScrollKey, true)
    val romanizeJapaneseLyrics by rememberPreference(LyricsRomanizeJapaneseKey, true)
    val romanizeKoreanLyrics by rememberPreference(LyricsRomanizeKoreanKey, true)
    val romanizeRussianLyrics by rememberPreference(LyricsRomanizeRussianKey, true)
    val romanizeUkrainianLyrics by rememberPreference(LyricsRomanizeUkrainianKey, true)
    val romanizeSerbianLyrics by rememberPreference(LyricsRomanizeSerbianKey, true)
    val romanizeBulgarianLyrics by rememberPreference(LyricsRomanizeBulgarianKey, true)
    val romanizeBelarusianLyrics by rememberPreference(LyricsRomanizeBelarusianKey, true)
    val romanizeKyrgyzLyrics by rememberPreference(LyricsRomanizeKyrgyzKey, true)
    val romanizeMacedonianLyrics by rememberPreference(LyricsRomanizeMacedonianKey, true)
    val romanizeCyrillicByLine by rememberPreference(LyricsRomanizeCyrillicByLineKey, false)
    val romanizeAsMain by rememberPreference(LyricsRomanizeAsMainKey, false)
    val romanizeChineseLyrics by rememberPreference(LyricsRomanizeChineseKey, true)
    val romanizeHindiLyrics by rememberPreference(LyricsRomanizeHindiKey, true)
    val romanizePunjabiLyrics by rememberPreference(LyricsRomanizePunjabiKey, true)
    val romanizeGreekLyrics by rememberPreference(LyricsRomanizeGreekKey, true)
    val lyricsGlowEffect by rememberPreference(LyricsGlowEffectKey, true)
    val lyricsAnimationStyle by rememberEnumPreference(LyricsAnimationStyleKey, LyricsAnimationStyle.APPLE)
    val lyricsTextSize by rememberPreference(LyricsTextSizeKey, 30f)
    val lyricsLineSpacing by rememberPreference(LyricsLineSpacingKey, 1.3f)
    val lyricsStandardBlur by rememberPreference(LyricsStandardBlurKey, false)
    val appleMusicLyricsBlur by rememberPreference(com.convx.music.constants.AppleMusicLyricsBlurKey, true)
    
    val openRouterApiKey by rememberPreference(OpenRouterApiKey, "")
    val deeplApiKey by rememberPreference(DeeplApiKey, "")
    val aiProvider by rememberPreference(AiProviderKey, "OpenRouter")
    val openRouterBaseUrl by rememberPreference(OpenRouterBaseUrlKey, "https://openrouter.ai/api/v1/chat/completions")
    val openRouterModel by rememberPreference(OpenRouterModelKey, "google/gemini-2.5-flash-lite")
    val translateLanguage by rememberPreference(TranslateLanguageKey, "en")
    val translateMode by rememberPreference(TranslateModeKey, "Literal")
    val deeplFormality by rememberPreference(DeeplFormalityKey, "default")
    
    val scope = rememberCoroutineScope()

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val rawLyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)
    val allowedProviders = remember { com.convx.music.lyrics.LyricsProviderRegistry.allKnownProviders }
    val lyricsEntity = remember(rawLyricsEntity) {
        val raw = rawLyricsEntity
        val isManual = raw != null && com.convx.music.lyrics.LyricsProviderRegistry.isManualProvider(raw.provider)
        val isInvalidProvider = raw != null && raw.provider !in allowedProviders && !isManual
        if (raw != null && isInvalidProvider) {
            null
        } else {
            raw
        }
    }
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val lyrics = remember(lyricsEntity) { lyricsEntity?.lyrics?.trim() }

    val playerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = PlayerBackgroundStyle.APPLE_MUSIC
    )

    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val isSystemInDarkTheme = isSystemInDarkTheme()
    val useDarkTheme = remember(darkTheme, isSystemInDarkTheme) {
        if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
    }

    val lines = remember(
        lyrics,
        scope,
        romanizeJapaneseLyrics,
        romanizeKoreanLyrics,
        romanizeRussianLyrics,
        romanizeUkrainianLyrics,
        romanizeSerbianLyrics,
        romanizeBulgarianLyrics,
        romanizeBelarusianLyrics,
        romanizeKyrgyzLyrics,
        romanizeMacedonianLyrics,
        romanizeCyrillicByLine,
        romanizeChineseLyrics,
        romanizeHindiLyrics,
        romanizePunjabiLyrics,
        romanizeGreekLyrics
    ) {
        val parsedSynced = if (lyrics != null && lyrics != LYRICS_NOT_FOUND && LyricsUtils.TIME_REGEX.containsMatchIn(lyrics)) {
            parseLyrics(lyrics)
        } else {
            emptyList()
        }
        if (lyrics == null || lyrics == LYRICS_NOT_FOUND) {
            emptyList()
        } else if (parsedSynced.isNotEmpty()) {
            val parsedLines = parsedSynced

            // Fast script pre-checks across entire lyrics to skip hundreds of redundant per-line regex tests
            val hasCyrillic = lyrics.any { it in '\u0400'..'\u04FF' }
            val hasCjk = lyrics.any { it in '\u4E00'..'\u9FFF' || it in '\u3040'..'\u30FF' || it in '\uAC00'..'\uD7AF' }
            val hasIndic = lyrics.any { it in '\u0900'..'\u097F' || it in '\u0A00'..'\u0A7F' }
            val hasGreek = lyrics.any { (it in '\u0370'..'\u03FF') || (it in '\u1F00'..'\u1FFF') }

            val isRussianLyrics = hasCyrillic && romanizeRussianLyrics && !romanizeCyrillicByLine && isRussian(lyrics)
            val isUkrainianLyrics = hasCyrillic && romanizeUkrainianLyrics && !romanizeCyrillicByLine && isUkrainian(lyrics)
            val isSerbianLyrics = hasCyrillic && romanizeSerbianLyrics && !romanizeCyrillicByLine && isSerbian(lyrics)
            val isBulgarianLyrics = hasCyrillic && romanizeBulgarianLyrics && !romanizeCyrillicByLine && isBulgarian(lyrics)
            val isBelarusianLyrics = hasCyrillic && romanizeBelarusianLyrics && !romanizeCyrillicByLine && isBelarusian(lyrics)
            val isKyrgyzLyrics = hasCyrillic && romanizeKyrgyzLyrics && !romanizeCyrillicByLine && isKyrgyz(lyrics)
            val isMacedonianLyrics = hasCyrillic && romanizeMacedonianLyrics && !romanizeCyrillicByLine && isMacedonian(lyrics)

            parsedLines.map { entry ->
                val newEntry = LyricsEntry(entry.time, entry.text, entry.words, agent = entry.agent, isBackground = entry.isBackground)
                
                if (hasCjk && romanizeJapaneseLyrics && isJapanese(entry.text) && !isChinese(entry.text)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeJapanese(entry.text)
                    }
                }

                if (hasCjk && romanizeKoreanLyrics && isKorean(entry.text)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeKorean(entry.text)
                    }
                }

                if (hasCyrillic) {
                    if (romanizeRussianLyrics && (if (romanizeCyrillicByLine) isRussian(entry.text) else isRussianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    } else if (romanizeUkrainianLyrics && (if (romanizeCyrillicByLine) isUkrainian(entry.text) else isUkrainianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    } else if (romanizeSerbianLyrics && (if (romanizeCyrillicByLine) isSerbian(entry.text) else isSerbianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    } else if (romanizeBulgarianLyrics && (if (romanizeCyrillicByLine) isBulgarian(entry.text) else isBulgarianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    } else if (romanizeBelarusianLyrics && (if (romanizeCyrillicByLine) isBelarusian(entry.text) else isBelarusianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    } else if (romanizeKyrgyzLyrics && (if (romanizeCyrillicByLine) isKyrgyz(entry.text) else isKyrgyzLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    } else if (romanizeMacedonianLyrics && (if (romanizeCyrillicByLine) isMacedonian(entry.text) else isMacedonianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(entry.text)
                        }
                    }
                }

                if (hasCjk && romanizeChineseLyrics && isChinese(entry.text)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeChinese(entry.text)
                    }
                }

                if (hasIndic && romanizeHindiLyrics && isHindi(entry.text)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeHindi(entry.text)
                    }
                }

                if (hasIndic && romanizePunjabiLyrics && isPunjabi(entry.text)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizePunjabi(entry.text)
                    }
                }

                if (hasGreek && romanizeGreekLyrics && isGreek(entry.text)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeGreek(entry.text)
                    }
                }

                newEntry
            }.let {
                listOf(LyricsEntry.HEAD_LYRICS_ENTRY) + it
            }
        } else {
            val hasCyrillic = lyrics.any { it in '\u0400'..'\u04FF' }
            val hasCjk = lyrics.any { it in '\u4E00'..'\u9FFF' || it in '\u3040'..'\u30FF' || it in '\uAC00'..'\uD7AF' }
            val hasIndic = lyrics.any { it in '\u0900'..'\u097F' || it in '\u0A00'..'\u0A7F' }
            val hasGreek = lyrics.any { (it in '\u0370'..'\u03FF') || (it in '\u1F00'..'\u1FFF') }

            val isRussianLyrics = hasCyrillic && romanizeRussianLyrics && !romanizeCyrillicByLine && isRussian(lyrics)
            val isUkrainianLyrics = hasCyrillic && romanizeUkrainianLyrics && !romanizeCyrillicByLine && isUkrainian(lyrics)
            val isSerbianLyrics = hasCyrillic && romanizeSerbianLyrics && !romanizeCyrillicByLine && isSerbian(lyrics)
            val isBulgarianLyrics = hasCyrillic && romanizeBulgarianLyrics && !romanizeCyrillicByLine && isBulgarian(lyrics)
            val isBelarusianLyrics = hasCyrillic && romanizeBelarusianLyrics && !romanizeCyrillicByLine && isBelarusian(lyrics)
            val isKyrgyzLyrics = hasCyrillic && romanizeKyrgyzLyrics && !romanizeCyrillicByLine && isKyrgyz(lyrics)
            val isMacedonianLyrics = hasCyrillic && romanizeMacedonianLyrics && !romanizeCyrillicByLine && isMacedonian(lyrics)

            lyrics.lines().mapIndexed { index, line ->
                val newEntry = LyricsEntry(index * 100L, line)

                if (hasCjk && romanizeJapaneseLyrics && isJapanese(line) && !isChinese(line)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeJapanese(line)
                    }
                }

                if (hasCjk && romanizeKoreanLyrics && isKorean(line)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeKorean(line)
                    }
                }

                if (hasCyrillic) {
                    if (romanizeRussianLyrics && (if (romanizeCyrillicByLine) isRussian(line) else isRussianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    } else if (romanizeUkrainianLyrics && (if (romanizeCyrillicByLine) isUkrainian(line) else isUkrainianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    } else if (romanizeSerbianLyrics && (if (romanizeCyrillicByLine) isSerbian(line) else isSerbianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    } else if (romanizeBulgarianLyrics && (if (romanizeCyrillicByLine) isBulgarian(line) else isBulgarianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    } else if (romanizeBelarusianLyrics && (if (romanizeCyrillicByLine) isBelarusian(line) else isBelarusianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    } else if (romanizeKyrgyzLyrics && (if (romanizeCyrillicByLine) isKyrgyz(line) else isKyrgyzLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    } else if (romanizeMacedonianLyrics && (if (romanizeCyrillicByLine) isMacedonian(line) else isMacedonianLyrics)) {
                        scope.launch(Dispatchers.Default) {
                            newEntry.romanizedTextFlow.value = romanizeCyrillic(line)
                        }
                    }
                }

                if (hasCjk && romanizeChineseLyrics && isChinese(line)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeChinese(line)
                    }
                }

                if (hasIndic && romanizeHindiLyrics && isHindi(line)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeHindi(line)
                    }
                }

                if (hasIndic && romanizePunjabiLyrics && isPunjabi(line)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizePunjabi(line)
                    }
                }

                if (hasGreek && romanizeGreekLyrics && isGreek(line)) {
                    scope.launch(Dispatchers.Default) {
                        newEntry.romanizedTextFlow.value = romanizeGreek(line)
                    }
                }

                newEntry
            }
        }
    }
    val isSynced =
        remember(lyrics, lines) {
            !lyrics.isNullOrEmpty() &&
                LyricsUtils.TIME_REGEX.containsMatchIn(lyrics) &&
                lines.firstOrNull() === LyricsEntry.HEAD_LYRICS_ENTRY
        }

    // State for translation status
    val translationStatus by LyricsTranslationHelper.status.collectAsState()
    val hasActiveTranslations by LyricsTranslationHelper.hasActiveTranslations.collectAsState()
    val isNetworkConnected by playerConnection.isNetworkConnected.collectAsState()
    var transientNotFound by remember(mediaMetadata?.id, isNetworkConnected) { mutableStateOf(false) }

    // Track composition lifecycle with mount counter so sibling Lyrics instances don't cancel each other
    DisposableEffect(Unit) {
        LyricsTranslationHelper.acquireCompositionMount()
        onDispose {
            LyricsTranslationHelper.releaseCompositionMount()
        }
    }

    // Active fetch trigger: if lyricsEntity is null or provider is invalid or lyrics corrupted, fetch in background
    LaunchedEffect(mediaMetadata?.id, mediaMetadata?.duration, rawLyricsEntity, showLyrics, isNetworkConnected) {
        val meta = mediaMetadata
        if (showLyrics && meta != null) {
            val raw = rawLyricsEntity
            val isManual = com.convx.music.lyrics.LyricsProviderRegistry.isManualProvider(raw?.provider)
            val isRawSynced = raw?.lyrics?.let { LyricsUtils.TIME_REGEX.containsMatchIn(it) } == true
            if (isManual) {
                transientNotFound = false
                return@LaunchedEffect // Never overwrite user's manual lyrics
            }

            val isNotFound = raw?.lyrics == LYRICS_NOT_FOUND
            val isInvalid = raw != null && raw.provider !in allowedProviders && !isManual
            val isCorrupted = raw != null && isRawSynced && meta.duration > 0 && !isValidLrcForDuration(raw.lyrics, meta.duration)

            if (raw != null && !isInvalid && !(isCorrupted && !isNotFound)) {
                transientNotFound = false
                return@LaunchedEffect
            }

            if (!isNetworkConnected) {
                if (raw == null || isInvalid) {
                    transientNotFound = true
                }
                return@LaunchedEffect
            }

            transientNotFound = false
            var resolvedDurationSec = meta.duration
            if (resolvedDurationSec <= 0) {
                var waitedMs = 0L
                while (waitedMs < 1500L && playerConnection.player.currentMediaItem?.mediaId == meta.id) {
                    val liveMs = playerConnection.player.duration
                        .takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0L }
                    if (liveMs != null && liveMs > 0L) {
                        resolvedDurationSec = (liveMs / 1000L).toInt().coerceAtLeast(1)
                        break
                    }
                    delay(150L)
                    waitedMs += 150L
                }
            }
            val effectiveMeta = if (resolvedDurationSec > 0 && resolvedDurationSec != meta.duration) {
                meta.copy(duration = resolvedDurationSec)
            } else {
                meta
            }

            val shouldMarkTransient = withContext(Dispatchers.IO) {
                try {
                    val entryPoint = EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        LyricsHelperEntryPoint::class.java
                    )
                    val lyricsHelper = entryPoint.lyricsHelper()
                    val fetched = lyricsHelper.getLyrics(effectiveMeta)
                    val latestBeforeWrite = database.lyrics(meta.id).first()
                    if (com.convx.music.lyrics.LyricsProviderRegistry.isManualProvider(latestBeforeWrite?.provider)) {
                        false
                    } else if (fetched.lyrics.isNotBlank() && fetched.lyrics != LYRICS_NOT_FOUND) {
                        database.query {
                            upsert(LyricsEntity(meta.id, fetched.lyrics, fetched.provider))
                            if (isCorrupted) {
                                updateLyricsOffset(meta.id, 0)
                            }
                        }
                        false
                    } else if (latestBeforeWrite == null &&
                        fetched.lyrics == LYRICS_NOT_FOUND &&
                        fetched.shouldPersistNotFound &&
                        effectiveMeta.duration > 0
                    ) {
                        database.query {
                            upsert(LyricsEntity(meta.id, LyricsEntity.LYRICS_NOT_FOUND, "Unknown"))
                        }
                        false
                    } else {
                        latestBeforeWrite == null && fetched.lyrics == LYRICS_NOT_FOUND
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    timber.log.Timber.w(e, "Error fetching lyrics in background for ${meta.id}")
                    raw == null || isInvalid
                }
            }
            if (shouldMarkTransient) {
                transientNotFound = true
            }
        }
    }

    // Invalidate in-flight translations BEFORE loading saved DB translations for the new song
    LaunchedEffect(mediaMetadata?.id) {
        LyricsTranslationHelper.invalidateForSongChange(mediaMetadata?.id)
    }
    
    // Load translations from database on initial display
    LaunchedEffect(lines, lyricsEntity, translateLanguage, translateMode) {
        if (lines.isNotEmpty() && lyricsEntity != null) {
            LyricsTranslationHelper.loadTranslationsFromDatabase(
                lyrics = lines,
                lyricsEntity = lyricsEntity,
                targetLanguage = translateLanguage,
                mode = translateMode
            )
        }
    }
    
    // Listen for manual trigger
    LaunchedEffect(
        showLyrics,
        lines,
        currentSong?.id,
        translateLanguage,
        translateMode,
        aiProvider,
        openRouterApiKey,
        openRouterBaseUrl,
        openRouterModel,
        deeplApiKey,
        deeplFormality
    ) {
        LyricsTranslationHelper.manualTrigger.collect {
            if (showLyrics && lines.isNotEmpty()) {
                LyricsTranslationHelper.translateLyrics(
                    lyrics = lines,
                    targetLanguage = translateLanguage,
                    apiKey = openRouterApiKey,
                    baseUrl = openRouterBaseUrl,
                    model = openRouterModel,
                    mode = translateMode,
                    scope = scope,
                    context = context,
                    provider = aiProvider,
                    deeplApiKey = deeplApiKey,
                    deeplFormality = deeplFormality,
                    useStreaming = true,
                    songId = currentSong?.id ?: "",
                    database = database
                )
            }
        }
    }

    // Listen for clear translations trigger from helper (authoritative source)
    LaunchedEffect(lines) {
        LyricsTranslationHelper.clearTranslationsTrigger.collect {
            lines.forEach { it.translatedTextFlow.value = null }
        }
    }

    // Adaptive text color matching Player background luminance so Light Mode stays legible.
    val (appTextColorInt) = rememberPreference(com.convx.music.constants.AppTextColorKey, defaultValue = 0)
    val staticColor by rememberPreference(com.convx.music.constants.PlayerStaticColorKey, defaultValue = 0xFF1A1A1A.toInt())
    val customGradientColorsRaw by rememberPreference(com.convx.music.constants.PlayerGradientStopsKey, defaultValue = "")
    val staticColorLuminance = remember(staticColor) {
        val c = android.graphics.Color.valueOf(staticColor)
        0.2126f * c.red() + 0.7152f * c.green() + 0.0722f * c.blue()
    }
    val customGradientIsLight = remember(customGradientColorsRaw) {
        com.convx.music.ui.theme.isGradientLight(com.convx.music.ui.theme.decodeGradientStops(customGradientColorsRaw))
    }
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val backdropIsLight = com.convx.music.ui.theme.isPlayerBackdropLight(
        playerBackground = playerBackground,
        useDarkTheme = isDarkSurface,
        staticColorLuminance = staticColorLuminance,
        customGradientIsLight = customGradientIsLight,
    )
    val glowAccent = when (playerBackground) {
        PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary.takeIf { it != Color.White } ?: Color(0xFF81D4FA)
    }
    val expressiveAccent = when {
        playerBackground == PlayerBackgroundStyle.DEFAULT ->
            if (appTextColorInt != 0) Color(appTextColorInt) else MaterialTheme.colorScheme.onBackground
        backdropIsLight -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val textColor = expressiveAccent

    var currentLineIndex by remember {
        mutableIntStateOf(-1)
    }
    var currentPlaybackPosition by remember {
        mutableLongStateOf(0L)
    }
    // Because LaunchedEffect has delay, which leads to inconsistent with current line color and scroll animation,
    // we use deferredCurrentLineIndex when user is scrolling
    var deferredCurrentLineIndex by rememberSaveable {
        mutableIntStateOf(0)
    }

    var previousLineIndex by rememberSaveable {
        mutableIntStateOf(0)
    }

    var lastPreviewTime by rememberSaveable {
        mutableLongStateOf(0L)
    }
    var isSeeking by remember {
        mutableStateOf(false)
    }

    var initialScrollDone by rememberSaveable {
        mutableStateOf(false)
    }

    var shouldScrollToFirstLine by rememberSaveable {
        mutableStateOf(true)
    }

    var isAppMinimized by rememberSaveable {
        mutableStateOf(false)
    }

    var showProgressDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var shareDialogData by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    var showColorPickerDialog by remember { mutableStateOf(false) }
    var previewBackgroundColor by remember { mutableStateOf(Color(0xFF242424)) }
    var previewTextColor by remember { mutableStateOf(Color.White) }
    var previewSecondaryTextColor by remember { mutableStateOf(Color.White.copy(alpha = 0.7f)) }

    // State for multi-selection
    var isSelectionModeActive by rememberSaveable { mutableStateOf(false) }
    val selectedIndices = remember { mutableStateListOf<Int>() }
    var showMaxSelectionToast by remember { mutableStateOf(false) } // State for showing max selection toast

    val isLyricsProviderShown = lyricsEntity?.provider != null && lyricsEntity?.provider != "Unknown" && !isSelectionModeActive
    val hasHeaderItem = false

    val lazyListState = rememberLazyListState()
    
    // Professional animation states for smooth vivimusic-style transitions
    var isAnimating by remember { mutableStateOf(false) }
    var isAutoScrollEnabled by rememberSaveable { mutableStateOf(true) }

    // Handle back button press - close selection mode instead of exiting screen
    BackHandler(enabled = isSelectionModeActive) {
        isSelectionModeActive = false
        selectedIndices.clear()
    }

    // Define max selection limit
    val maxSelectionLimit = 5

    // Show toast when max selection is reached
    LaunchedEffect(showMaxSelectionToast) {
        if (showMaxSelectionToast) {
            Toast.makeText(
                context,
                context.getString(R.string.max_selection_limit, maxSelectionLimit),
                Toast.LENGTH_SHORT
            ).show()
            showMaxSelectionToast = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    // Keep screen on while lyrics are visible
    DisposableEffect(showLyrics) {
        val activity = context as? Activity
        if (showLyrics) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                val visibleItemsInfo = lazyListState.layoutInfo.visibleItemsInfo
                val targetIndex = if (hasHeaderItem) currentLineIndex + 1 else currentLineIndex
                val isCurrentLineVisible = visibleItemsInfo.any { it.index == targetIndex }
                if (isCurrentLineVisible) {
                    initialScrollDone = false
                }
                isAppMinimized = true
            } else if(event == Lifecycle.Event.ON_START) {
                isAppMinimized = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Reset selection mode & reset auto-scroll when song changes
    LaunchedEffect(mediaMetadata?.id) {
        isSelectionModeActive = false
        selectedIndices.clear()
        isAutoScrollEnabled = true
        initialScrollDone = false
        shouldScrollToFirstLine = true
        currentLineIndex = -1
        deferredCurrentLineIndex = -1
        currentPlaybackPosition = 0L
    }

    // Reset selection mode if lyrics change
    LaunchedEffect(lines) {
        isSelectionModeActive = false
        selectedIndices.clear()
    }

    val hasWordSync = remember(lines) { lines.any { !it.words.isNullOrEmpty() } }
    val needsFramePosition = hasWordSync ||
        lyricsAnimationStyle == LyricsAnimationStyle.LYRICS_V2 ||
        lyricsAnimationStyle == LyricsAnimationStyle.METRO_LYRICS ||
        lyricsAnimationStyle == LyricsAnimationStyle.APPLE ||
        lyricsAnimationStyle == LyricsAnimationStyle.APPLE_V2 ||
        lyricsAnimationStyle == LyricsAnimationStyle.KARAOKE

    LaunchedEffect(lyrics, isSynced, showLyrics, needsFramePosition) {
        if (!showLyrics || lyrics.isNullOrEmpty() || !isSynced) {
            currentLineIndex = -1
            return@LaunchedEffect
        }
        while (isActive) {
            val castHandler = playerConnection.service.castConnectionHandler
            val isCasting = castHandler?.isCasting?.value == true
            val isPlaying = if (isCasting) {
                castHandler?.castIsPlaying?.value == true
            } else {
                playerConnection.player.isPlaying
            }
            val sliderPosition = sliderPositionProvider()
            isSeeking = sliderPosition != null
            val position = sliderPosition ?: if (isCasting) {
                castHandler?.castPosition?.value ?: 0L
            } else {
                playerConnection.player.currentPosition
            }
            val lyricsOffset = currentSong?.song?.lyricsOffset ?: 0
            val newLineIndex = findCurrentLineIndex(lines, position + lyricsOffset)
            if (needsFramePosition || isSeeking || newLineIndex != currentLineIndex) {
                currentPlaybackPosition = position
            }
            if (newLineIndex != currentLineIndex) {
                currentLineIndex = newLineIndex
            }
            delay(if (isPlaying || isSeeking) (if (needsFramePosition) 16L else 100L) else 200L)
        }
    }

    val isListDragged by lazyListState.interactionSource.collectIsDraggedAsState()
    var pendingSnapBack by remember { mutableStateOf(false) }
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }
    var lastScrollTargetIndex by remember { mutableIntStateOf(-1) }

    fun cancelActiveScroll() {
        activeScrollJob?.cancel()
        activeScrollJob = null
        lastScrollTargetIndex = -1
    }

    LaunchedEffect(mediaMetadata?.id) {
        cancelActiveScroll()
        lastPreviewTime = 0L
        pendingSnapBack = false
        previousLineIndex = -1
    }

    LaunchedEffect(isListDragged) {
        if (isListDragged) {
            isAutoScrollEnabled = false
            pendingSnapBack = false
            cancelActiveScroll()
            if (!isSelectionModeActive) {
                lastPreviewTime = System.currentTimeMillis()
            }
        }
    }

    LaunchedEffect(mediaMetadata?.id, isSeeking, lastPreviewTime, isListDragged) {
        if (isSeeking) {
            lastPreviewTime = 0L
            pendingSnapBack = false
        } else if (lastPreviewTime != 0L && !isListDragged) {
            delay(LyricsPreviewTime)
            lastPreviewTime = 0L
            isAutoScrollEnabled = true
            pendingSnapBack = true
        }
    }

    suspend fun performSmoothPageScroll(targetIndex: Int, duration: Int = 550) {
        try {
            val lookUpIndex = if (hasHeaderItem) targetIndex + 1 else targetIndex
            val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == lookUpIndex }
            if (itemInfo != null) {
                // Item is visible, animate directly to center without sudden jumps
                val viewportHeight = lazyListState.layoutInfo.viewportEndOffset - lazyListState.layoutInfo.viewportStartOffset
                val center = lazyListState.layoutInfo.viewportStartOffset + (viewportHeight / 2)
                val itemCenter = itemInfo.offset + itemInfo.size / 2
                val offset = itemCenter - center
                if (kotlin.math.abs(offset) > 10) {
                    lazyListState.animateScrollBy(
                        value = offset.toFloat(),
                        animationSpec = tween(durationMillis = duration, easing = FastOutSlowInEasing)
                    )
                }
            } else {
                // Item is not visible, scroll directly to keep up with fast rap transitions
                lazyListState.scrollToItem(lookUpIndex)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun followLyricLine(targetIndex: Int, duration: Int = 550) {
        if (targetIndex < 0) return
        if (activeScrollJob?.isActive == true && lastScrollTargetIndex == targetIndex) return
        activeScrollJob?.cancel()
        lastScrollTargetIndex = targetIndex
        val launchedJob = scope.launch {
            try {
                performSmoothPageScroll(targetIndex, duration)
            } finally {
                if (lastScrollTargetIndex == targetIndex) {
                    lastScrollTargetIndex = -1
                }
            }
        }
        activeScrollJob = launchedJob
    }

    LaunchedEffect(
        currentLineIndex,
        lastPreviewTime,
        initialScrollDone,
        isAutoScrollEnabled,
        isListDragged,
        pendingSnapBack,
        isSeeking,
        scrollLyrics,
    ) {
        if (!isSynced) return@LaunchedEffect
        val action = LyricsScrollPolicy.decideAutoScrollAction(
            isSynced = isSynced,
            isAutoScrollEnabled = isAutoScrollEnabled,
            isDragged = isListDragged,
            scrollLyrics = scrollLyrics,
            lastPreviewTime = lastPreviewTime,
            currentLineIndex = currentLineIndex,
            previousLineIndex = previousLineIndex,
            initialScrollDone = initialScrollDone,
            shouldScrollToFirstLine = shouldScrollToFirstLine,
            isSeeking = isSeeking,
            pendingSnapBack = pendingSnapBack,
        )
        when (action) {
            LyricsScrollAction.INITIAL -> {
                shouldScrollToFirstLine = false
                pendingSnapBack = false
                if (!isAppMinimized) {
                    initialScrollDone = true
                }
                val initialCenterIndex = kotlin.math.max(0, currentLineIndex)
                followLyricLine(initialCenterIndex, 550)
            }
            LyricsScrollAction.SEEK -> {
                deferredCurrentLineIndex = currentLineIndex
                pendingSnapBack = false
                val seekCenterIndex = kotlin.math.max(0, currentLineIndex)
                followLyricLine(seekCenterIndex, 350)
            }
            LyricsScrollAction.SNAP_BACK -> {
                deferredCurrentLineIndex = currentLineIndex
                pendingSnapBack = false
                followLyricLine(currentLineIndex, 550)
            }
            LyricsScrollAction.FOLLOW -> {
                deferredCurrentLineIndex = currentLineIndex
                pendingSnapBack = false
                followLyricLine(currentLineIndex, 550)
            }
            LyricsScrollAction.NONE -> {
                if (currentLineIndex != -1 && isAutoScrollEnabled && !isListDragged) {
                    deferredCurrentLineIndex = currentLineIndex
                }
            }
        }
        if (currentLineIndex > 0) {
            shouldScrollToFirstLine = true
        }
        previousLineIndex = currentLineIndex
    }

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = 12.dp)
    ) {
        // Provider badge at top right (hidden in Ambient Mode for pure lyrics focus)
        if (showProviderAndMenu && isLyricsProviderShown) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(2f)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                    .padding(top = 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                lyricsEntity?.let { entity ->
                    if (entity.provider.isNotBlank() && entity.provider != "Unknown" && lyrics != null && lyrics != LYRICS_NOT_FOUND) {
                        val baseProvider = com.convx.music.lyrics.LyricsProviderRegistry.baseProviderName(entity.provider)
                        val hasWordSync = lines.any { !it.words.isNullOrEmpty() }
                        val providerLabel = when {
                            baseProvider == "LrcLib" && hasWordSync -> "LrcLib ♪ Karaoke"
                            baseProvider == "LrcLib" -> "LrcLib"
                            baseProvider.startsWith("YouTube") -> "YouTube"
                            else -> baseProvider
                        }
                        Text(
                            text = providerLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.85f),
                            modifier = Modifier
                                .background(
                                    textColor.copy(alpha = 0.14f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }


        // Status UI for translation
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .padding(top = 56.dp),
            contentAlignment = Alignment.Center
        ) {
            when (val status = translationStatus) {
                is LyricsTranslationHelper.TranslationStatus.Translating -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.ai_translating_lyrics),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                is LyricsTranslationHelper.TranslationStatus.Error -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.error),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = status.message,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                is LyricsTranslationHelper.TranslationStatus.Success -> {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        ),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.check),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.ai_lyrics_translated),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
                is LyricsTranslationHelper.TranslationStatus.Idle -> {
                    // No status display
                }
            }
        }

        if (lyrics == LYRICS_NOT_FOUND || (lyrics == null && transientNotFound)) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .background(
                                textColor.copy(alpha = 0.14f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.lyrics),
                            contentDescription = null,
                            tint = textColor.copy(alpha = 0.8f),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.lyrics_not_found_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = textColor.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.lyrics_not_found_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
            state = lazyListState,
            contentPadding = WindowInsets.systemBars
                .only(WindowInsetsSides.Top)
                .add(WindowInsets(top = maxHeight / 3, bottom = maxHeight / 2))
                .asPaddingValues(),
            modifier = Modifier
                .fadingEdge(vertical = 64.dp)
                .nestedScroll(remember {
                    object : NestedScrollConnection {
                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource
                        ): Offset {
                            if (LyricsScrollPolicy.shouldPauseAutoScroll(source)) {
                                isAutoScrollEnabled = false
                                pendingSnapBack = false
                                cancelActiveScroll()
                            }
                            if (LyricsScrollPolicy.shouldUpdatePreviewTime(source, isSelectionModeActive)) { // Only update preview time on user input when not selecting
                                lastPreviewTime = System.currentTimeMillis()
                            }
                            return super.onPostScroll(consumed, available, source)
                        }

                        override suspend fun onPostFling(
                            consumed: Velocity,
                            available: Velocity
                        ): Velocity {
                            isAutoScrollEnabled = false
                            pendingSnapBack = false
                            cancelActiveScroll()
                            if (!isSelectionModeActive) { // Only update preview time if not selecting
                                lastPreviewTime = System.currentTimeMillis()
                            }
                            return super.onPostFling(consumed, available)
                        }
                    }
                })
        ) {
            val displayedCurrentLineIndex = if (!isAutoScrollEnabled) {
                currentLineIndex
            } else {
                if (isSeeking || isSelectionModeActive) deferredCurrentLineIndex else currentLineIndex
            }

            if (lyrics == null) {
                item {
                    ShimmerHost {
                        repeat(10) {
                            Box(
                                contentAlignment = when (lyricsTextPosition) {
                                    LyricsPosition.LEFT -> Alignment.CenterStart
                                    LyricsPosition.CENTER -> Alignment.Center
                                    LyricsPosition.RIGHT -> Alignment.CenterEnd
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 4.dp)
                            ) {
                                TextPlaceholder()
                            }
                        }
                    }
                }
            } else {
                val lyricsOffset = currentSong?.song?.lyricsOffset?.toLong() ?: 0L

                itemsIndexed(
                    items = lines,
                    key = { index, item -> "$index-${item.time}" }, // Add stable key
                    contentType = { _, item ->
                        when {
                            lyricsAnimationStyle == LyricsAnimationStyle.METRO_LYRICS -> "metro"
                            lyricsAnimationStyle == LyricsAnimationStyle.VIVIMUSIC_1 && !item.words.isNullOrEmpty() -> "vivi"
                            else -> "standard"
                        }
                    },
                ) { index, item ->
                    val isSelected = selectedIndices.contains(index)
                    val currentLineTime = if (displayedCurrentLineIndex >= 0 && displayedCurrentLineIndex < lines.size) {
                        lines[displayedCurrentLineIndex].time
                    } else -1L
                    val isLineAtSameTime = item.time == currentLineTime
                    val isActiveByIndex = index == displayedCurrentLineIndex
                    val isActiveByTime = isLineAtSameTime && displayedCurrentLineIndex >= 0
                    val isRowActive = isActiveByIndex || isActiveByTime
                    val isRowPast = isSynced && displayedCurrentLineIndex >= 0 && index < displayedCurrentLineIndex && !isRowActive
                    // Read currentPlaybackPosition ONLY for the active row so inactive rows never recompose at 60 FPS,
                    // while completed past rows keep a settled timestamp beyond their words instead of resetting to 0L.
                    val effectivePlaybackPosition = when {
                        isRowActive -> currentPlaybackPosition + lyricsOffset
                        isRowPast -> item.time + 3_600_000L
                        else -> 0L
                    }

                    if (lyricsAnimationStyle == LyricsAnimationStyle.VIVIMUSIC_1 && item.words?.isNotEmpty() == true) {
                        ViviMusicLyricsLine(
                            entry = item,
                            nextEntryTime = lines.getOrNull(index + 1)?.time,
                            effectivePlaybackPosition = effectivePlaybackPosition,
                            isSynced = isSynced,
                            isActive = isRowActive,
                            distanceFromCurrent = kotlin.math.abs(index - displayedCurrentLineIndex),
                            lyricsTextPosition = lyricsTextPosition,
                            textColor = textColor,
                            showRomanized = currentSong?.romanizeLyrics == true && (
                                    romanizeJapaneseLyrics ||
                                            romanizeKoreanLyrics ||
                                            romanizeRussianLyrics ||
                                            romanizeUkrainianLyrics ||
                                            romanizeSerbianLyrics ||
                                            romanizeBulgarianLyrics ||
                                            romanizeBelarusianLyrics ||
                                            romanizeKyrgyzLyrics ||
                                            romanizeMacedonianLyrics ||
                                            romanizeChineseLyrics ||
                                            romanizeHindiLyrics ||
                                            romanizePunjabiLyrics ||
                                            romanizeGreekLyrics),
                            textSize = lyricsTextSize,
                            lineSpacing = lyricsLineSpacing,
                            showTranslated = hasActiveTranslations,
                            isAutoScrollActive = isAutoScrollEnabled,
                            isSelectionModeActive = isSelectionModeActive,
                            isSelected = isSelected,
                            expressiveAccent = expressiveAccent,
                            onClick = {
                                if (isSelectionModeActive) {
                                    if (isSelected) {
                                        selectedIndices.remove(index)
                                        if (selectedIndices.isEmpty()) isSelectionModeActive = false
                                    } else {
                                        if (selectedIndices.size < maxSelectionLimit) selectedIndices.add(index)
                                        else showMaxSelectionToast = true
                                    }
                                } else if (isSynced && changeLyrics && !isGuest) {
                                    val lyricsOffset = currentSong?.song?.lyricsOffset ?: 0
                                    playerConnection.seekTo((item.time - lyricsOffset).coerceAtLeast(0))
                                    isAutoScrollEnabled = true
                                    lastPreviewTime = 0L
                                    pendingSnapBack = false
                                    followLyricLine(index, 550)
                                }
                            },
                            onLongClick = {
                                if (!isSelectionModeActive) {
                                    isSelectionModeActive = true
                                    selectedIndices.add(index)
                                } else if (!isSelected && selectedIndices.size < maxSelectionLimit) {
                                    selectedIndices.add(index)
                                } else if (!isSelected) {
                                    showMaxSelectionToast = true
                                }
                            }
                        )
                        return@itemsIndexed
                    } else if (lyricsAnimationStyle == LyricsAnimationStyle.METRO_LYRICS) {
                        MetroLyricsLine(
                            entry = item,
                            nextEntryTime = lines.getOrNull(index + 1)?.time,
                            effectivePlaybackPosition = effectivePlaybackPosition,
                            lyricsOffset = lyricsOffset,
                            isSynced = isSynced,
                            isActive = isRowActive,
                            distanceFromCurrent = kotlin.math.abs(index - displayedCurrentLineIndex),
                            lyricsTextPosition = lyricsTextPosition,
                            textColor = textColor,
                            showRomanized = currentSong?.romanizeLyrics == true && (
                                    romanizeJapaneseLyrics ||
                                            romanizeKoreanLyrics ||
                                            romanizeRussianLyrics ||
                                            romanizeUkrainianLyrics ||
                                            romanizeSerbianLyrics ||
                                            romanizeBulgarianLyrics ||
                                            romanizeBelarusianLyrics ||
                                            romanizeKyrgyzLyrics ||
                                            romanizeMacedonianLyrics ||
                                            romanizeChineseLyrics ||
                                            romanizeHindiLyrics ||
                                            romanizePunjabiLyrics ||
                                            romanizeGreekLyrics),
                            showTranslated = hasActiveTranslations,
                            isAutoScrollActive = isAutoScrollEnabled,
                            isSelectionModeActive = isSelectionModeActive,
                            isSelected = isSelected,
                            expressiveAccent = expressiveAccent,
                            appleMusicLyricsBlur = appleMusicLyricsBlur,
                            romanizeAsMain = romanizeAsMain,
                            onClick = {
                                if (isSelectionModeActive) {
                                    if (isSelected) {
                                        selectedIndices.remove(index)
                                        if (selectedIndices.isEmpty()) isSelectionModeActive = false
                                    } else {
                                        if (selectedIndices.size < maxSelectionLimit) selectedIndices.add(index)
                                        else showMaxSelectionToast = true
                                    }
                                } else if (isSynced && changeLyrics && !isGuest) {
                                    val lyricsOffset = currentSong?.song?.lyricsOffset ?: 0
                                    playerConnection.seekTo((item.time - lyricsOffset).coerceAtLeast(0))
                                    isAutoScrollEnabled = true
                                    lastPreviewTime = 0L
                                    pendingSnapBack = false
                                    followLyricLine(index, 550)
                                }
                            },
                            onLongClick = {
                                if (!isSelectionModeActive) {
                                    isSelectionModeActive = true
                                    selectedIndices.add(index)
                                } else if (!isSelected && selectedIndices.size < maxSelectionLimit) {
                                    selectedIndices.add(index)
                                } else if (!isSelected) {
                                    showMaxSelectionToast = true
                                }
                            }
                        )
                        return@itemsIndexed
                    }
                    val itemModifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp)) // Clip for background
                        .combinedClickable(
                            enabled = true,
                            onClick = {
                                if (isSelectionModeActive) {
                                    // Toggle selection
                                    if (isSelected) {
                                        selectedIndices.remove(index)
                                        if (selectedIndices.isEmpty()) {
                                            isSelectionModeActive =
                                                false // Exit mode if last item deselected
                                        }
                                    } else {
                                        if (selectedIndices.size < maxSelectionLimit) {
                                            selectedIndices.add(index)
                                        } else {
                                            showMaxSelectionToast = true
                                        }
                                    }
                                } else if (isSynced && changeLyrics && !isGuest) {
                                    // Professional seek action with smooth animation
                                    val lyricsOffset = currentSong?.song?.lyricsOffset ?: 0
                                    playerConnection.seekTo((item.time - lyricsOffset).coerceAtLeast(0))
                                    isAutoScrollEnabled = true
                                    lastPreviewTime = 0L
                                    pendingSnapBack = false
                                    followLyricLine(index, 550)
                                }
                            },
                            onLongClick = {
                                if (!isSelectionModeActive) {
                                    isSelectionModeActive = true
                                    selectedIndices.add(index)
                                } else if (!isSelected && selectedIndices.size < maxSelectionLimit) {
                                    // If already in selection mode and item not selected, add it if below limit
                                    selectedIndices.add(index)
                                } else if (!isSelected) {
                                    // If already at limit, show toast
                                    showMaxSelectionToast = true
                                }
                            }
                        )
                        .background(
                            if (isSelected && isSelectionModeActive) MaterialTheme.colorScheme.primary.copy(
                                alpha = 0.3f
                            )
                            else Color.Transparent
                        )
                        .padding(horizontal = 24.dp, vertical = (8 * lyricsLineSpacing).dp)
                    
                    val alpha by animateFloatAsState(
                        targetValue = when {
                            !isSynced || (isSelectionModeActive && isSelected) -> 1f
                            isActiveByIndex || isActiveByTime -> 1f
                            else -> 0.5f
                        },
                        animationSpec = tween(durationMillis = 400)
                    )
                    val scale by animateFloatAsState(
                        targetValue = if (isActiveByIndex || isActiveByTime) 1.035f else 1f,
                        animationSpec = tween(durationMillis = 380, easing = FluidMotion.BodySoft)
                    )

                    // Progressive blur logic for Standard / non-word-by-word lyrics
                    // mirrored from Apple Music animation style for a premium feel
                    val targetBlur = if (!lyricsStandardBlur || !isAutoScrollEnabled || (isSelectionModeActive && isSelected) || isActiveByIndex || isActiveByTime) {
                        0f
                    } else {
                        val distance = kotlin.math.abs(index - (if (displayedCurrentLineIndex >= 0) displayedCurrentLineIndex else currentLineIndex))
                        when (distance) {
                            1 -> 0f
                            2 -> 0f
                            3 -> 2f
                            4 -> 4f
                            else -> 6f
                        }
                    }

                    val blurRadius by animateFloatAsState(
                        targetValue = targetBlur,
                        animationSpec = tween(durationMillis = 450),
                        label = "standard_blur"
                    )

                    // Determine alignment based on agent for multi-singer support
                    val agentAlignment = when {
                        item.isBackground -> Alignment.CenterHorizontally // Background always centered
                        item.agent == "v1" -> Alignment.Start // First vocalist - left
                        item.agent == "v2" -> Alignment.End // Second vocalist - right
                        item.agent == "v1000" -> Alignment.CenterHorizontally // Group/chorus - center
                        else -> when (lyricsTextPosition) {
                            LyricsPosition.LEFT -> Alignment.Start
                            LyricsPosition.CENTER -> Alignment.CenterHorizontally
                            LyricsPosition.RIGHT -> Alignment.End
                        }
                    }
                    
                    val agentTextAlign = when {
                        item.isBackground -> TextAlign.Center
                        item.agent == "v1" -> TextAlign.Left
                        item.agent == "v2" -> TextAlign.Right
                        item.agent == "v1000" -> TextAlign.Center
                        else -> when (lyricsTextPosition) {
                            LyricsPosition.LEFT -> TextAlign.Left
                            LyricsPosition.CENTER -> TextAlign.Center
                            LyricsPosition.RIGHT -> TextAlign.Right
                        }
                    }
                    
                    // Smaller scale for background vocals
                    val bgScale = if (item.isBackground) 0.85f else 1f

                    Column(
                        modifier = itemModifier
                            .graphicsLayer {
                                this.alpha = if (item.isBackground) alpha * 0.8f else alpha
                                this.scaleX = scale * bgScale
                                this.scaleY = scale * bgScale
                                this.transformOrigin = TransformOrigin(
                                    pivotFractionX = when (agentAlignment) {
                                        Alignment.Start -> 0f
                                        Alignment.End -> 1f
                                        else -> 0.5f
                                    },
                                    pivotFractionY = 0.5f,
                                )
                            }
                            .blur(blurRadius.dp),
                        horizontalAlignment = agentAlignment
                    ) {
                        // Use time-based active check to sync both main and background lines with same timestamp
                        val isActiveLine = (isActiveByIndex || isActiveByTime) && isSynced
                        val lineColor = if (isActiveLine) {
                            if (item.isBackground) expressiveAccent.copy(alpha = 0.85f) else expressiveAccent
                        } else {
                            expressiveAccent.copy(alpha = if (item.isBackground) 0.5f else 0.7f)
                        }
                        val alignment = agentTextAlign
                        
                        val romanizedTextState by item.romanizedTextFlow.collectAsState()
                        val romanizedText = romanizedTextState
                        val isRomanizedAvailable = romanizedText != null
                        
                        val mainText = if (romanizeAsMain && isRomanizedAvailable) romanizedText!! else item.text
                        val subText = if (romanizeAsMain && isRomanizedAvailable) item.text else romanizedText
                        
                        val hasWordTimings = if (romanizeAsMain && isRomanizedAvailable) false else item.words?.isNotEmpty() == true
                        
                        // Word-by-word animation styles
                        if (hasWordTimings && lyricsAnimationStyle == LyricsAnimationStyle.NONE) {
                            val styledText = buildAnnotatedString {
                                item.words?.forEachIndexed { wordIndex, word ->
                                    val wordStartMs = (word.startTime * 1000).toLong()
                                    val wordEndMs = (word.endTime * 1000).toLong()
                                    val wordDuration = wordEndMs - wordStartMs

                                    val isWordActive = isActiveLine && effectivePlaybackPosition >= wordStartMs && effectivePlaybackPosition <= wordEndMs
                                    val hasWordPassed = isActiveLine && effectivePlaybackPosition > wordEndMs

                                    val transitionProgress = when {
                                        !isActiveLine -> 0f
                                        hasWordPassed -> 1f
                                        isWordActive && wordDuration > 0 -> {
                                            val elapsed = effectivePlaybackPosition - wordStartMs
                                            val linear = (elapsed.toFloat() / wordDuration).coerceIn(0f, 1f)
                                            linear * linear * (3f - 2f * linear)
                                        }
                                        else -> 0f
                                    }

                                    val wordAlpha = when {
                                        !isActiveLine -> 0.7f
                                        hasWordPassed -> 1f
                                        isWordActive -> 0.5f + (0.5f * transitionProgress)
                                        else -> 0.35f
                                    }

                                    val wordColor = expressiveAccent.copy(alpha = wordAlpha)
                                    val wordWeight = when {
                                        !isActiveLine -> FontWeight.Bold
                                        hasWordPassed -> FontWeight.Bold
                                        isWordActive -> FontWeight.ExtraBold
                                        else -> FontWeight.Medium
                                    }

                                    withStyle(style = SpanStyle(color = wordColor, fontWeight = wordWeight)) {
                                        append(word.text)
                                    }
                                    if (wordIndex < (item.words.size ?: 0) - 1) append(" ")
                                }
                            }
                            Text(
                                text = styledText,
                                fontSize = lyricsTextSize.sp,
                                textAlign = alignment,
                                lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                            )
                        } else if (hasWordTimings && lyricsAnimationStyle == LyricsAnimationStyle.FADE) {
                            val styledText = buildAnnotatedString {
                                item.words?.forEachIndexed { wordIndex, word ->
                                    val wordStartMs = (word.startTime * 1000).toLong()
                                    val wordEndMs = (word.endTime * 1000).toLong()
                                    val wordDuration = wordEndMs - wordStartMs

                                    val isWordActive = isActiveLine && effectivePlaybackPosition >= wordStartMs && effectivePlaybackPosition <= wordEndMs
                                    val hasWordPassed = isActiveLine && effectivePlaybackPosition > wordEndMs

                                    val fadeProgress = if (isWordActive && wordDuration > 0) {
                                        val timeElapsed = effectivePlaybackPosition - wordStartMs
                                        val linear = (timeElapsed.toFloat() / wordDuration.toFloat()).coerceIn(0f, 1f)
                                        // Smooth cubic easing
                                        linear * linear * (3f - 2f * linear)
                                    } else if (hasWordPassed) 1f else 0f

                                    val wordAlpha = when {
                                        !isActiveLine -> 0.55f
                                        hasWordPassed -> 1f
                                        isWordActive -> 0.4f + (0.6f * fadeProgress)
                                        else -> 0.4f
                                    }
                                    val wordColor = expressiveAccent.copy(alpha = wordAlpha)
                                    val wordWeight = when {
                                        !isActiveLine -> FontWeight.Bold
                                        hasWordPassed -> FontWeight.Bold
                                        isWordActive -> FontWeight.ExtraBold
                                        else -> FontWeight.Medium
                                    }
                                    // Enhanced shadow for active words
                                    val wordShadow = when {
                                        isWordActive && fadeProgress > 0.2f -> Shadow(
                                            color = expressiveAccent.copy(alpha = 0.35f * fadeProgress),
                                            offset = Offset.Zero,
                                            blurRadius = 10f * fadeProgress
                                        )
                                        hasWordPassed -> Shadow(
                                            color = expressiveAccent.copy(alpha = 0.15f),
                                            offset = Offset.Zero,
                                            blurRadius = 6f
                                        )
                                        else -> null
                                    }

                                    withStyle(style = SpanStyle(color = wordColor, fontWeight = wordWeight, shadow = wordShadow)) {
                                        append(word.text)
                                    }
                                    if (wordIndex < (item.words.size ?: 0) - 1) append(" ")
                                }
                            }
                            Text(
                                text = styledText,
                                fontSize = lyricsTextSize.sp,
                                textAlign = alignment,
                                lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                            )
                        } else if (hasWordTimings && lyricsAnimationStyle == LyricsAnimationStyle.GLOW) {
                            val styledText = buildAnnotatedString {
                                item.words?.forEachIndexed { wordIndex, word ->
                                    val wordStartMs = (word.startTime * 1000).toLong()
                                    val wordEndMs = (word.endTime * 1000).toLong()
                                    val wordDuration = wordEndMs - wordStartMs

                                    val isWordActive = isActiveLine && effectivePlaybackPosition in wordStartMs..wordEndMs
                                    val hasWordPassed = isActiveLine && effectivePlaybackPosition > wordEndMs

                                    val fillProgress = if (isWordActive && wordDuration > 0) {
                                        val linear = ((effectivePlaybackPosition - wordStartMs).toFloat() / wordDuration).coerceIn(0f, 1f)
                                        linear * linear * (3f - 2f * linear)
                                    } else if (hasWordPassed) 1f else 0f

                                    val glowIntensity = fillProgress * fillProgress
                                    val brightness = 0.45f + (0.55f * fillProgress)

                                    val wordColor = when {
                                        !isActiveLine -> expressiveAccent.copy(alpha = 0.5f)
                                        isWordActive || hasWordPassed -> expressiveAccent.copy(alpha = brightness)
                                        else -> expressiveAccent.copy(alpha = 0.35f)
                                    }
                                    val wordWeight = when {
                                        !isActiveLine -> FontWeight.Bold
                                        isWordActive -> FontWeight.ExtraBold
                                        hasWordPassed -> FontWeight.Bold
                                        else -> FontWeight.Medium
                                    }
                                    val wordShadow = if (isWordActive && glowIntensity > 0.05f) {
                                        Shadow(color = glowAccent.copy(alpha = 0.6f + (0.3f * glowIntensity)), offset = Offset.Zero, blurRadius = 16f + (12f * glowIntensity))
                                    } else if (hasWordPassed) {
                                        Shadow(color = glowAccent.copy(alpha = 0.25f), offset = Offset.Zero, blurRadius = 8f)
                                    } else null

                                    withStyle(style = SpanStyle(color = wordColor, fontWeight = wordWeight, shadow = wordShadow)) {
                                        append(word.text)
                                    }
                                    if (wordIndex < (item.words.size ?: 0) - 1) append(" ")
                                }
                            }
                            Text(
                                text = styledText,
                                fontSize = lyricsTextSize.sp,
                                textAlign = alignment,
                                lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                            )
                        } else if (hasWordTimings && lyricsAnimationStyle == LyricsAnimationStyle.SLIDE) {
                            val styledText = buildAnnotatedString {
                                item.words?.forEachIndexed { wordIndex, word ->
                                    val wordStartMs = (word.startTime * 1000).toLong()
                                    val wordEndMs = (word.endTime * 1000).toLong()
                                    val wordDuration = wordEndMs - wordStartMs

                                    val isWordActive = isActiveLine && effectivePlaybackPosition >= wordStartMs && effectivePlaybackPosition < wordEndMs
                                    val hasWordPassed = (isActiveLine && effectivePlaybackPosition >= wordEndMs) || (!isActiveLine && item.time < currentLineTime)

                                    if (isWordActive && wordDuration > 0) {
                                        val timeElapsed = effectivePlaybackPosition - wordStartMs
                                        val fillProgress = (timeElapsed.toFloat() / wordDuration.toFloat()).coerceIn(0f, 1f)
                                        val breatheValue = (timeElapsed % 3000) / 3000f
                                        val breatheEffect = (kotlin.math.sin(breatheValue * Math.PI.toFloat() * 2f) * 0.03f).coerceIn(0f, 0.03f)
                                        val glowIntensity = (0.3f + fillProgress * 0.7f + breatheEffect).coerceIn(0f, 1.1f)

                                        val slideBrush = Brush.horizontalGradient(
                                            0.0f to expressiveAccent,
                                            (fillProgress * 0.95f).coerceIn(0f, 1f) to expressiveAccent,
                                            fillProgress to expressiveAccent.copy(alpha = 0.9f),
                                            (fillProgress + 0.02f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.5f),
                                            (fillProgress + 0.08f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.35f),
                                            1.0f to expressiveAccent.copy(alpha = 0.35f)
                                        )

                                        withStyle(style = SpanStyle(
                                            brush = slideBrush,
                                            fontWeight = FontWeight.ExtraBold,
                                            shadow = Shadow(color = expressiveAccent.copy(alpha = 0.4f * glowIntensity), offset = Offset(0f, 0f), blurRadius = 14f + (4f * fillProgress))
                                        )) {
                                            append(word.text)
                                        }
                                    } else if (hasWordPassed && isActiveLine) {
                                        withStyle(style = SpanStyle(
                                            color = expressiveAccent,
                                            fontWeight = FontWeight.Bold,
                                            shadow = Shadow(color = expressiveAccent.copy(alpha = 0.4f), offset = Offset(0f, 0f), blurRadius = 12f)
                                        )) {
                                            append(word.text)
                                        }
                                    } else {
                                        val wordColor = if (!isActiveLine) lineColor else expressiveAccent.copy(alpha = 0.35f)
                                        withStyle(style = SpanStyle(color = wordColor, fontWeight = FontWeight.Medium)) {
                                            append(word.text)
                                        }
                                    }
                                    if (wordIndex < (item.words.size ?: 0) - 1) append(" ")
                                }
                            }
                            Text(text = styledText, fontSize = lyricsTextSize.sp, textAlign = alignment, lineHeight = (lyricsTextSize * lyricsLineSpacing).sp)
                        } else if (hasWordTimings && lyricsAnimationStyle == LyricsAnimationStyle.KARAOKE) {
                            val karaokeWords = item.words ?: emptyList()
                            val styledText = buildAnnotatedString {
                                karaokeWords.forEachIndexed { wordIndex, word ->
                                    val wordStartMs = (word.startTime * 1000).toLong()
                                    val wordEndMs = (word.endTime * 1000).toLong()
                                    val wordDuration = wordEndMs - wordStartMs

                                    val isWordActive = isActiveLine && effectivePlaybackPosition >= wordStartMs && effectivePlaybackPosition < wordEndMs
                                    val hasWordPassed = (isActiveLine && effectivePlaybackPosition >= wordEndMs) || (!isActiveLine && item.time < currentLineTime)

                                    if (isWordActive && wordDuration > 0) {
                                        val timeElapsed = effectivePlaybackPosition - wordStartMs
                                        val linearProgress = (timeElapsed.toFloat() / wordDuration.toFloat()).coerceIn(0f, 1f)
                                        // Smoother easing curve for more natural fill animation
                                        val fillProgress = linearProgress * linearProgress * (3f - 2f * linearProgress)
                                        
                                        // Enhanced glow intensity calculation
                                        val glowIntensity = fillProgress * fillProgress

                                        val wordBrush = Brush.horizontalGradient(
                                            0.0f to expressiveAccent.copy(alpha = 0.4f),
                                            (fillProgress * 0.6f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.75f),
                                            (fillProgress * 0.85f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.95f),
                                            fillProgress to expressiveAccent,
                                            (fillProgress + 0.03f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.85f),
                                            (fillProgress + 0.1f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.5f),
                                            1.0f to expressiveAccent.copy(alpha = if (fillProgress >= 0.9f) 0.95f else 0.4f)
                                        )

                                        // Improved shadow with better glow effect
                                        val wordShadow = Shadow(
                                            color = expressiveAccent.copy(alpha = 0.5f + (0.3f * glowIntensity)),
                                            offset = Offset.Zero,
                                            blurRadius = 16f + (12f * glowIntensity)
                                        )

                                        withStyle(style = SpanStyle(
                                            brush = wordBrush,
                                            fontWeight = FontWeight.ExtraBold,
                                            shadow = wordShadow
                                        )) {
                                            append(word.text)
                                        }
                                    } else if (hasWordPassed && isActiveLine) {
                                        // Completed words with subtle glow
                                        withStyle(style = SpanStyle(
                                            color = expressiveAccent,
                                            fontWeight = FontWeight.Bold,
                                            shadow = Shadow(
                                                color = expressiveAccent.copy(alpha = 0.25f),
                                                offset = Offset.Zero,
                                                blurRadius = 8f
                                            )
                                        )) {
                                            append(word.text)
                                        }
                                    } else {
                                        // Inactive words
                                        val wordColor = if (!isActiveLine) lineColor else expressiveAccent.copy(alpha = 0.4f)
                                        withStyle(style = SpanStyle(color = wordColor, fontWeight = FontWeight.Medium)) {
                                            append(word.text)
                                        }
                                    }
                                    if (wordIndex < karaokeWords.size - 1) append(" ")
                                }
                            }
                            Text(text = styledText, fontSize = lyricsTextSize.sp, textAlign = alignment, lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp)
                        } else if (hasWordTimings && lyricsAnimationStyle == LyricsAnimationStyle.APPLE) {
                            val appleWords = item.words ?: emptyList()
                            val styledText = buildAnnotatedString {
                                appleWords.forEachIndexed { wordIndex, word ->
                                    val wordStartMs = (word.startTime * 1000).toLong()
                                    val wordEndMs = (word.endTime * 1000).toLong()
                                    val wordDuration = wordEndMs - wordStartMs

                                    val isWordActive = isActiveLine && effectivePlaybackPosition >= wordStartMs && effectivePlaybackPosition < wordEndMs
                                    val hasWordPassed = (isActiveLine && effectivePlaybackPosition >= wordEndMs) || (!isActiveLine && item.time < currentLineTime)

                                    val rawProgress = if (isWordActive && wordDuration > 0) {
                                        val elapsed = effectivePlaybackPosition - wordStartMs
                                        (elapsed.toFloat() / wordDuration).coerceIn(0f, 1f)
                                    } else if (hasWordPassed) 1f else 0f

                                    val smoothProgress = rawProgress * rawProgress * (3f - 2f * rawProgress)

                                    when {
                                        isWordActive && wordDuration > 0 -> {
                                            val feather = 0.25f
                                            val sweep = smoothProgress * (1f + feather)
                                            val edgeStart = (sweep - feather).coerceIn(0f, 1f)
                                            val edgeEnd = sweep.coerceIn(edgeStart, 1f)
                                            val startAlpha = if (edgeStart > 0f) 1f else (0.38f + 0.62f * (edgeEnd / feather)).coerceIn(0.38f, 1f)
                                            val endAlpha = if (edgeEnd < 1f) 0.38f else (0.38f + 0.62f * ((sweep - 1f) / feather)).coerceIn(0.38f, 1f)

                                            val wordBrush = Brush.horizontalGradient(
                                                0.0f to expressiveAccent.copy(alpha = startAlpha),
                                                edgeStart to expressiveAccent.copy(alpha = startAlpha),
                                                edgeEnd to expressiveAccent.copy(alpha = endAlpha),
                                                1.0f to expressiveAccent.copy(alpha = endAlpha),
                                            )
                                            val wordShadow = Shadow(
                                                color = glowAccent.copy(alpha = 0.32f + (0.38f * smoothProgress)),
                                                offset = Offset.Zero,
                                                blurRadius = 10f + (10f * smoothProgress),
                                            )

                                            withStyle(
                                                style = SpanStyle(
                                                    brush = wordBrush,
                                                    fontWeight = FontWeight.Bold,
                                                    shadow = wordShadow,
                                                )
                                            ) {
                                                append(word.text)
                                            }
                                        }
                                        hasWordPassed && isActiveLine -> {
                                            withStyle(
                                                style = SpanStyle(
                                                    color = expressiveAccent,
                                                    fontWeight = FontWeight.Bold,
                                                    shadow = Shadow(
                                                        color = glowAccent.copy(alpha = 0.22f),
                                                        offset = Offset.Zero,
                                                        blurRadius = 7f,
                                                    ),
                                                )
                                            ) {
                                                append(word.text)
                                            }
                                        }
                                        else -> {
                                            val wordAlpha = if (!isActiveLine) 0.55f else 0.38f
                                            withStyle(
                                                style = SpanStyle(
                                                    color = expressiveAccent.copy(alpha = wordAlpha),
                                                    fontWeight = FontWeight.Bold,
                                                    shadow = null,
                                                )
                                            ) {
                                                append(word.text)
                                            }
                                        }
                                    }
                                    if (wordIndex < appleWords.size - 1) append(" ")
                                }
                            }
                            Text(text = styledText, fontSize = lyricsTextSize.sp, textAlign = alignment, lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp)
                        } else if (lyricsAnimationStyle == LyricsAnimationStyle.APPLE_V2) {
                            val nextEntryTime = lines.getOrNull(index + 1)?.time
                            val duration = remember(item.time, nextEntryTime) {
                                if (nextEntryTime != null) nextEntryTime - item.time else 4000L
                            }
                            // Heuristic: Active highlighting should span about 95% of the duration for tighter feel
                            val activeDuration = (duration * 0.95).toLong().coerceAtLeast(300L)

                            val wordData = remember(item.text, item.words, activeDuration) {
                                if (item.words?.isNotEmpty() == true) {
                                    // Use precise word timestamps if available
                                    item.words!!.mapIndexed { wordIndex, word ->
                                        val wordStart = ((word.startTime * 1000).toLong() - item.time).coerceAtLeast(0L)
                                        val wordEnd = ((word.endTime * 1000).toLong() - item.time).coerceAtLeast(wordStart + 50L)
                                        Triple(word.text, wordStart, wordEnd)
                                    }
                                } else {
                                    // Estimation based on char counts if missing timestamps
                                    val words = item.text.split(" ").filter { it.isNotEmpty() }
                                    if (words.isEmpty()) {
                                        listOf(Triple(item.text, 0L, activeDuration))
                                    } else {
                                        val totalChars = item.text.length
                                        var accumulatedTime = 0L
                                        words.mapIndexed { wordIndex, word ->
                                            val wordLength = word.length
                                            val includeSpace = wordIndex < words.lastIndex
                                            val charCount = if (includeSpace) wordLength + 1 else wordLength
                                            val wordStart = accumulatedTime
                                            val wordDur = if (totalChars > 0) (activeDuration * charCount.toFloat() / totalChars).toLong() else activeDuration
                                            val wordEnd = wordStart + wordDur
                                            accumulatedTime += wordDur
                                            Triple(word, wordStart, wordEnd)
                                        }
                                    }
                                }
                            }

                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = when (agentAlignment) {
                                    Alignment.Start -> Arrangement.Start
                                    Alignment.CenterHorizontally -> Arrangement.Center
                                    Alignment.End -> Arrangement.End
                                    else -> Arrangement.Start
                                },
                                verticalArrangement = Arrangement.spacedBy(
                                    // Use a capped spacing for internal wrapping to prevent "sentence break-off"
                                    with(LocalDensity.current) { (lyricsTextSize * (lyricsLineSpacing.coerceAtMost(1.3f) - 1f)).sp.toDp() }
                                )
                            ) {
                                wordData.forEachIndexed { wordIndex, (wordText, startRelative, endRelative) ->
                                    val lineRelTime = (effectivePlaybackPosition - item.time).coerceAtLeast(0L)
                                    val wordDuration = endRelative - startRelative

                                    Row {
                                        wordText.forEachIndexed { charIndex, char ->
                                            val charDuration = if (wordText.isNotEmpty()) wordDuration / wordText.length else 0L
                                            val charStart = startRelative + (charIndex * charDuration)
                                            val charEnd = charStart + charDuration

                                            val charProgress = when {
                                                !isActiveLine -> 0f
                                                lineRelTime >= charEnd -> 1f
                                                lineRelTime < charStart -> 0f
                                                else -> {
                                                    if (charDuration <= 0L) 1f
                                                    else (lineRelTime - charStart).toFloat() / charDuration
                                                }
                                            }

                                            Text(
                                                text = char.toString(),
                                                fontSize = lyricsTextSize.sp,
                                                color = expressiveAccent.copy(alpha = if (!isActiveLine) 1f else if (charProgress >= 1f) 1f else 0.3f + (0.7f * charProgress)),
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.5).sp
                                            )
                                        }
                                        if (wordIndex < wordData.size - 1) {
                                            Text(
                                                text = " ",
                                                fontSize = lyricsTextSize.sp,
                                                letterSpacing = (-0.5).sp
                                            )
                                        }
                                    }
                                }
                                
                                // Translated text support for APPLE_V2
                                if (hasActiveTranslations) {
                                    val translatedText by item.translatedTextFlow.collectAsState()
                                    translatedText?.let { translated ->
                                        Text(
                                            text = translated,
                                            fontSize = (lyricsTextSize * 0.7f).sp,
                                            color = expressiveAccent.copy(alpha = if (isActiveLine) 0.8f else 0.3f),
                                            textAlign = agentTextAlign,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                                            lineHeight = (lyricsTextSize * 0.7f * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                                        )
                                    }
                                }
                            }
                        } else if (lyricsAnimationStyle == LyricsAnimationStyle.LYRICS_V2) {
                            LyricsLineV2(
                                entry = item,
                                isActive = isActiveLine,
                                isPast = !isActiveLine && (if (isSynced) index < displayedCurrentLineIndex else false),
                                effectivePlaybackPosition = effectivePlaybackPosition + 150L, // Visual tuning offset for land-on-beat feel
                                expressiveAccent = expressiveAccent,
                                inactiveAlpha = 0.35f, // Sync with ArchiveTune inactive alpha
                                baseFontSize = lyricsTextSize,
                                lineHeight = lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f),
                                showTranslated = hasActiveTranslations,
                                agentAlignment = agentAlignment,
                                agentTextAlign = agentTextAlign
                            )
                        } else if (isActiveLine && lyricsGlowEffect) {
                            // Initial animation for glow fill from left to right
                            val fillProgress = remember { Animatable(0f) }
                            // Continuous pulsing animation for the glow
                            val pulseProgress = remember { Animatable(0f) }
                            
                            LaunchedEffect(index) {
                                fillProgress.snapTo(0f)
                                fillProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = 1200,
                                        easing = FastOutSlowInEasing
                                    )
                                )
                            }
                            
                            // Continuous slow pulsing animation (only while playing)
                            val glowIsPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
                            LaunchedEffect(glowIsPlaying) {
                                if (!glowIsPlaying) {
                                    pulseProgress.snapTo(0f)
                                } else {
                                    while (true) {
                                        pulseProgress.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(
                                                durationMillis = 3000,
                                                easing = LinearEasing
                                            )
                                        )
                                        pulseProgress.snapTo(0f)
                                    }
                                }
                            }
                            
                            val fill = fillProgress.value
                            val pulse = pulseProgress.value
                            
                            // Combine fill animation with subtle pulse
                            val pulseEffect = (kotlin.math.sin(pulse * Math.PI.toFloat()) * 0.15f).coerceIn(0f, 0.15f)
                            val glowIntensity = (fill + pulseEffect).coerceIn(0f, 1.2f)
                            
                            // Create left-to-right gradient fill with glow
                            val glowBrush = Brush.horizontalGradient(
                                0.0f to expressiveAccent.copy(alpha = 0.3f),
                                (fill * 0.7f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.9f),
                                fill to expressiveAccent,
                                (fill + 0.1f).coerceIn(0f, 1f) to expressiveAccent.copy(alpha = 0.7f),
                                1.0f to expressiveAccent.copy(alpha = if (fill >= 1f) 1f else 0.3f)
                            )
                            
                            val styledText = buildAnnotatedString {
                                withStyle(
                                    style = SpanStyle(
                                        shadow = Shadow(
                                            color = expressiveAccent.copy(alpha = 0.8f * glowIntensity),
                                            offset = Offset(0f, 0f),
                                            blurRadius = 14f + (4f * pulseEffect)
                                        ),
                                        brush = glowBrush
                                    )
                                ) {
                                    append(mainText)
                                }
                            }
                            
                            // Single smooth bounce animation
                            val bounceScale = if (fill < 0.3f) {
                                // Gentler rise during fill
                                1f + (kotlin.math.sin(fill * 3.33f * Math.PI.toFloat()) * 0.03f)
                            } else {
                                // Hold at normal scale
                                1f
                            }
                            
                            Text(
                                text = styledText,
                                fontSize = lyricsTextSize.sp,
                                textAlign = alignment,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp,
                                modifier = Modifier
                                    .graphicsLayer {
                                        scaleX = bounceScale
                                        scaleY = bounceScale
                                    }
                            )
                        } else if (isActiveLine && !lyricsGlowEffect) {
                            // Active line without glow effect - bold text matching non-active weight
                            Text(
                                text = mainText,
                                fontSize = lyricsTextSize.sp,
                                color = expressiveAccent,
                                textAlign = alignment,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                            )
                        } else {
                            // Inactive line
                            Text(
                                text = mainText,
                                fontSize = lyricsTextSize.sp,
                                color = lineColor,
                                textAlign = alignment,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (lyricsTextSize * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                            )
                        }
                        if (currentSong?.romanizeLyrics == true
                            && (romanizeJapaneseLyrics ||
                                    romanizeKoreanLyrics ||
                                    romanizeRussianLyrics ||
                                    romanizeUkrainianLyrics ||
                                    romanizeSerbianLyrics ||
                                    romanizeBulgarianLyrics ||
                                    romanizeBelarusianLyrics ||
                                    romanizeKyrgyzLyrics ||
                                    romanizeMacedonianLyrics ||
                                    romanizeChineseLyrics ||
                                    romanizeHindiLyrics ||
                                    romanizePunjabiLyrics ||
                                    romanizeGreekLyrics)) {
                            // Show secondary text (romanized or original) if available
                            subText?.let { text ->
                                Text(
                                    text = text,
                                    fontSize = 18.sp,
                                    color = expressiveAccent.copy(alpha = 0.6f),
                                    textAlign = when (lyricsTextPosition) {
                                        LyricsPosition.LEFT -> TextAlign.Left
                                        LyricsPosition.CENTER -> TextAlign.Center
                                        LyricsPosition.RIGHT -> TextAlign.Right
                                    },
                                    fontWeight = FontWeight.Normal,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        
                        // Show translated text if available, unless the animation style handles it intrinsically
                        if (hasActiveTranslations && 
                            lyricsAnimationStyle != LyricsAnimationStyle.LYRICS_V2 && 
                            lyricsAnimationStyle != LyricsAnimationStyle.APPLE_V2) {
                            val translatedText by item.translatedTextFlow.collectAsState()
                            translatedText?.let { translated ->
                                Text(
                                    text = translated,
                                    fontSize = (lyricsTextSize * 0.7f).sp,
                                    color = expressiveAccent.copy(alpha = 0.8f),
                                    textAlign = when (lyricsTextPosition) {
                                        LyricsPosition.LEFT -> TextAlign.Left
                                        LyricsPosition.CENTER -> TextAlign.Center
                                        LyricsPosition.RIGHT -> TextAlign.Right
                                    },
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                                    lineHeight = (lyricsTextSize * 0.7f * lyricsLineSpacing.coerceAtMost(1.3f)).sp
                                )
                            }
                        }
                    }
                }
            }
        }
        // Action buttons are now in the bottom bar
        // Removed the more button from bottom - it's now in the top header
    }

    if (showLyrics && !isSelectionModeActive) {
        val darkGlass = !backdropIsLight

        if (onToggleLyricsExpanded != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Start))
                    .padding(start = 12.dp, bottom = 14.dp)
                    .zIndex(2f)
            ) {
                LyricsGlassCircleButton(
                    onClick = onToggleLyricsExpanded,
                    darkGlass = darkGlass,
                    contentDescription = stringResource(if (isLyricsExpanded) R.string.dismiss else R.string.lyrics),
                ) {
                    Icon(
                        painter = painterResource(
                            id = if (isLyricsExpanded) R.drawable.fullscreen_exit else R.drawable.fullscreen
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.End))
                .padding(end = 12.dp, bottom = 14.dp)
                .zIndex(2f)
        ) {
            AnimatedVisibility(
                visible = !isAutoScrollEnabled && isSynced,
                enter = slideInVertically(
                    animationSpec = tween(durationMillis = 320, easing = FluidMotion.BodySoft),
                    initialOffsetY = { (it * 0.75f).toInt() },
                ) + fadeIn(tween(220)) +
                    scaleIn(initialScale = 0.86f, animationSpec = FluidMotion.settle()),
                exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 220, easing = FluidMotion.Travel),
                    targetOffsetY = { (it * 0.65f).toInt() },
                ) + fadeOut(tween(160)) +
                    scaleOut(targetScale = 0.86f),
            ) {
                LyricsGlassCircleButton(
                    onClick = {
                        lastPreviewTime = 0L
                        pendingSnapBack = false
                        isAutoScrollEnabled = true
                        followLyricLine(currentLineIndex, 550)
                    },
                    darkGlass = darkGlass,
                    contentDescription = stringResource(R.string.auto_scroll),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.sync),
                        contentDescription = stringResource(R.string.auto_scroll),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
    ) {
        AnimatedVisibility(
            visible = isSelectionModeActive,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = {
                        isSelectionModeActive = false
                        selectedIndices.clear()
                    }
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.close),
                        contentDescription = stringResource(R.string.cancel),
                        modifier = Modifier.size(20.dp)
                    )
                }
                FilledTonalButton(
                    onClick = {
                        if (selectedIndices.isNotEmpty()) {
                            val sortedIndices = selectedIndices.sorted()
                            val selectedLyricsText = sortedIndices
                                .mapNotNull { lines.getOrNull(it)?.text }
                                .joinToString("\n")

                            if (selectedLyricsText.isNotBlank()) {
                                shareDialogData = Triple(
                                    selectedLyricsText,
                                    mediaMetadata?.title ?: "",
                                    mediaMetadata?.artists?.joinToString { it.name } ?: ""
                                )
                                showShareDialog = true
                            }
                            isSelectionModeActive = false
                            selectedIndices.clear()
                        }
                    },
                    enabled = selectedIndices.isNotEmpty()
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.share),
                        contentDescription = stringResource(R.string.share_selected),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.share))
                }
            }
        }
    }

    if (showProgressDialog) {
        BasicAlertDialog(onDismissRequest = { /* Don't dismiss */ }) {
            Card( // Use Card for better styling
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Box(modifier = Modifier.padding(32.dp)) {
                    Text(
                        text = stringResource(R.string.generating_image) + "\n" + stringResource(R.string.please_wait),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }

    if (showShareDialog && shareDialogData != null) {
        val (lyricsText, songTitle, artists) = shareDialogData!! // Renamed 'lyrics' to 'lyricsText' for clarity
        BasicAlertDialog(onDismissRequest = { showShareDialog = false }) {
            Card(
                shape = MaterialTheme.shapes.medium,
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(0.85f)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.share_lyrics),
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    // Share as Text Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val shareIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    type = "text/plain"
                                    val songLink =
                                        "https://music.youtube.com/watch?v=${mediaMetadata?.id}"
                                    // Use the potentially multi-line lyricsText here
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "\"$lyricsText\"\n\n$songTitle - $artists\n$songLink"
                                    )
                                }
                                context.startActivity(
                                    Intent.createChooser(
                                        shareIntent,
                                        context.getString(R.string.share_lyrics)
                                    )
                                )
                                showShareDialog = false
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.share), // Use new share icon
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.share_as_text),
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    // Share as Image Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                // Pass the potentially multi-line lyrics to the color picker
                                shareDialogData = Triple(lyricsText, songTitle, artists)
                                showColorPickerDialog = true
                                showShareDialog = false
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.share), // Use new share icon
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.share_as_image),
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    // Cancel Button Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clickable { showShareDialog = false }
                                .padding(vertical = 8.dp, horizontal = 12.dp)
                        )
                    }
                }
            }
        }
    }

    if (showColorPickerDialog && shareDialogData != null) {
        val (lyricsText, songTitle, artists) = shareDialogData!!
        val coverUrl = mediaMetadata?.thumbnailUrl
        val paletteColors = remember { mutableStateListOf<Color>() }
        
        var previewBackgroundStyle by remember { mutableStateOf(LyricsBackgroundStyle.SOLID) }

        val previewCardWidth = configuration.containerDpSize.width * 0.90f
        val previewPadding = 20.dp * 2
        val previewBoxPadding = 28.dp * 2
        val previewAvailableWidth = previewCardWidth - previewPadding - previewBoxPadding
        val previewBoxHeight = 340.dp
        val headerFooterEstimate = (48.dp + 14.dp + 16.dp + 20.dp + 8.dp + 28.dp * 2)
        val previewAvailableHeight = previewBoxHeight - headerFooterEstimate

        val lyricsTextAlign = when (lyricsTextPosition) {
            LyricsPosition.LEFT -> TextAlign.Left
            LyricsPosition.CENTER -> TextAlign.Center
            LyricsPosition.RIGHT -> TextAlign.Right
        }

        val textStyleForMeasurement = TextStyle(
            color = previewTextColor,
            fontWeight = FontWeight.Bold,
            textAlign = lyricsTextAlign
        )
        val textMeasurer = rememberTextMeasurer()

        rememberAdjustedFontSize(
            text = lyricsText,
            maxWidth = previewAvailableWidth,
            maxHeight = previewAvailableHeight,
            density = density,
            initialFontSize = 50.sp,
            minFontSize = 22.sp,
            style = textStyleForMeasurement,
            textMeasurer = textMeasurer
        )

        LaunchedEffect(coverUrl) {
            if (coverUrl != null) {
                withContext(Dispatchers.IO) {
                    try {
                        val loader = ImageLoader(context)
                        val req = ImageRequest.Builder(context).data(coverUrl).allowHardware(false).build()
                        val result = loader.execute(req)
                        val bmp = result.image?.toBitmap()
                        if (bmp != null) {
                            val palette = Palette.from(bmp).generate()
                            val swatches = palette.swatches.sortedByDescending { it.population }
                            val colors = swatches.map { Color(it.rgb) }
                                .filter { color ->
                                    val hsv = FloatArray(3)
                                    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
                                    hsv[1] > 0.2f
                                }
                            paletteColors.clear()
                            paletteColors.addAll(colors.take(5))
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        BasicAlertDialog(onDismissRequest = { showColorPickerDialog = false }) {
            Card(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.customize_colors),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(text = stringResource(id = R.string.player_background_style), style = MaterialTheme.typography.titleMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        LyricsBackgroundStyle.entries.forEach { style ->
                            val label = when(style) {
                                LyricsBackgroundStyle.SOLID -> stringResource(R.string.player_background_solid)
                                LyricsBackgroundStyle.BLUR -> stringResource(R.string.player_background_blur)
                                LyricsBackgroundStyle.GRADIENT -> stringResource(R.string.gradient)
                            }
                            val selected = previewBackgroundStyle == style
                            
                            androidx.compose.material3.FilterChip(
                                selected = selected,
                                onClick = { previewBackgroundStyle = style },
                                label = { Text(label) }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        LyricsImageCard(
                            lyricText = lyricsText,
                            mediaMetadata = mediaMetadata ?: return@Box,
                            backgroundColor = previewBackgroundColor,
                            backgroundStyle = previewBackgroundStyle,
                            textColor = previewTextColor,
                                secondaryTextColor = previewSecondaryTextColor,
                                textAlign = lyricsTextAlign
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(text = stringResource(id = R.string.background_color), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        (paletteColors + listOf(Color(0xFF242424), Color(0xFF121212), Color.White, Color.Black, Color(0xFFF5F5F5))).distinct().take(8).forEach { color ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(color, shape = RoundedCornerShape(8.dp))
                                    .clickable { previewBackgroundColor = color }
                                    .border(
                                        2.dp,
                                        if (previewBackgroundColor == color) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                            )
                        }
                    }

                    Text(text = stringResource(id = R.string.text_color), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        (paletteColors + listOf(Color.White, Color.Black, Color(0xFF1DB954))).distinct().take(8).forEach { color ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(color, shape = RoundedCornerShape(8.dp))
                                    .clickable { previewTextColor = color }
                                    .border(
                                        2.dp,
                                        if (previewTextColor == color) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                            )
                        }
                    }

                    Text(text = stringResource(id = R.string.secondary_text_color), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        (paletteColors.map { it.copy(alpha = 0.7f) } + listOf(Color.White.copy(alpha = 0.7f), Color.Black.copy(alpha = 0.7f), Color(0xFF1DB954))).distinct().take(8).forEach { color ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(color, shape = RoundedCornerShape(8.dp))
                                    .clickable { previewSecondaryTextColor = color }
                                    .border(
                                        2.dp,
                                        if (previewSecondaryTextColor == color) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        RoundedCornerShape(8.dp)
                                    )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            showColorPickerDialog = false
                            showProgressDialog = true
                            scope.launch {
                                try {
                                    val screenWidth = configuration.containerSize.width
                                    val screenHeight = configuration.containerSize.height

                                    val image = ComposeToImage.createLyricsImage(
                                        context = context,
                                        coverArtUrl = coverUrl,
                                        songTitle = songTitle,
                                        artistName = artists,
                                        lyrics = lyricsText,
                                        width = (screenWidth * density.density).toInt(),
                                        height = (screenHeight * density.density).toInt(),
                                        backgroundColor = previewBackgroundColor.toArgb(),
                                        backgroundStyle = previewBackgroundStyle,
                                        textColor = previewTextColor.toArgb(),
                                        secondaryTextColor = previewSecondaryTextColor.toArgb(),
                                        lyricsAlignment = when (lyricsTextPosition) {
                                            LyricsPosition.LEFT -> Layout.Alignment.ALIGN_NORMAL
                                            LyricsPosition.CENTER -> Layout.Alignment.ALIGN_CENTER
                                            LyricsPosition.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                                        }
                                    )
                                    val timestamp = System.currentTimeMillis()
                                    val filename = "lyrics_$timestamp"
                                    val uri = try {
                                        ComposeToImage.saveBitmapAsFile(context, image, filename)
                                    } finally {
                                        if (!image.isRecycled) image.recycle()
                                    }
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_lyrics)))
                                } catch (e: Exception) {
                                    Toast.makeText(context, context.getString(R.string.failed_to_create_image, e.message), Toast.LENGTH_SHORT).show()
                                } finally {
                                    showProgressDialog = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(id = R.string.share))
                    }
                }
            }
        }
        } //else block
    }
}

// Professional page animation constants inspired by vivimusic design
private const val vivimusic_AUTO_SCROLL_DURATION = 600L // Responsive beat-matched auto-scroll
private const val vivimusic_INITIAL_SCROLL_DURATION = 1000L // Slower initial positioning
private const val vivimusic_SEEK_DURATION = 800L // Slower user interaction
private const val vivimusic_FAST_SEEK_DURATION = 600L // Less aggressive seeking

// Lyrics constants
val LyricsPreviewTime = 2.seconds

private val LyricsGlassCircleShape = ContinuousRoundedRectangle(percent = 50)

@Composable
private fun LyricsGlassCircleButton(
    onClick: () -> Unit,
    darkGlass: Boolean,
    contentDescription: String,
    content: @Composable () -> Unit,
) {
    val glassConfig = LocalGlassEffectConfig.current
    val useGlass = isGlassAllowed() && glassConfig.isEnabledFor(GlassComponent.PLAYER)
    val glowScope = rememberCoroutineScope()
    val glow = remember(glowScope) { InteractiveHighlight(animationScope = glowScope) }
    val interactionSource = remember { MutableInteractionSource() }

    val tunedGlassConfig = remember(glassConfig, darkGlass) {
        glassConfig.forPlayerSurface(darkGlass)
    }
    val surfaceModifier = if (useGlass) {
        Modifier
            .clip(LyricsGlassCircleShape)
            .liquidGlass(
                config = tunedGlassConfig,
                shape = LyricsGlassCircleShape,
                highlightAlpha = 0.38f,
                backdropScale = 1f,
            )
    } else {
        val fallbackBrush = Brush.verticalGradient(
            colors = if (darkGlass) {
                listOf(
                    Color(0xFF242426).copy(alpha = 0.68f),
                    Color(0xFF161618).copy(alpha = 0.56f),
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.78f),
                    Color.White.copy(alpha = 0.62f),
                )
            }
        )
        val rimBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (darkGlass) 0.44f else 0.85f),
                Color.White.copy(alpha = if (darkGlass) 0.10f else 0.28f),
            )
        )
        Modifier
            .shadow(elevation = 6.dp, shape = LyricsGlassCircleShape, clip = false)
            .clip(LyricsGlassCircleShape)
            .background(fallbackBrush)
            .border(width = 0.75.dp, brush = rimBrush, shape = LyricsGlassCircleShape)
    }
    val contentColor = when {
        darkGlass -> Color.White
        useGlass -> tunedGlassConfig.textColor
        else -> Color(0xFF1A1A1A)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .pressWobble(interactionSource)
            .size(44.dp)
            .then(surfaceModifier)
            .then(glow.gestureModifier)
            .then(glow.modifier)
            .clickable(
                onClick = onClick,
                onClickLabel = contentDescription,
                role = Role.Button,
                indication = ripple(bounded = false, radius = 22.dp),
                interactionSource = interactionSource,
            ),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides contentColor
        ) {
            content()
        }
    }
}
