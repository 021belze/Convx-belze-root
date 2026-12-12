package com.convx.music.ui.screens.settings

import com.convx.music.ui.utils.appTopBarWindowInsets
import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.convx.music.ui.utils.bounceClick
import com.convx.music.ui.utils.combinedBounceClick
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.convx.music.ui.component.ColorPickerDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme
import com.convx.music.R
import com.convx.music.constants.DarkModeKey
import com.convx.music.constants.DynamicThemeKey
import com.convx.music.constants.PureBlackKey
import com.convx.music.constants.PureBlackMiniPlayerKey
import com.convx.music.constants.SelectedThemeColorKey
import com.convx.music.constants.AppBackgroundColorKey
import com.convx.music.constants.AppTextColorKey
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.ui.theme.DefaultThemeColor
import com.convx.music.ui.theme.resolveAdaptiveCustomTextColor
import com.convx.music.ui.theme.vivimusicTheme
import com.convx.music.ui.theme.ConvxThemePresets
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.ui.text.font.FontWeight
import com.convx.music.utils.rememberEnumPreference
import com.convx.music.utils.rememberPreference
import androidx.compose.foundation.layout.windowInsetsPadding
import com.convx.music.LocalPlayerAwareWindowInsets

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    navController: NavController,
) {
    val (darkMode, onDarkModeChange) = rememberEnumPreference(DarkModeKey, DarkMode.AUTO)
    val (pureBlack, onPureBlackChangeRaw) = rememberPreference(PureBlackKey, defaultValue = false)
    val (_, onPureBlackMiniPlayerChange) = rememberPreference(
        PureBlackMiniPlayerKey,
        defaultValue = false
    )

    val onPureBlackChange: (Boolean) -> Unit = { enabled ->
        onPureBlackChangeRaw(enabled)
        onPureBlackMiniPlayerChange(enabled)
    }
    val (selectedThemeColorInt, onSelectedThemeColorChange) = rememberPreference(
        SelectedThemeColorKey,
        DefaultThemeColor.toArgb()
    )
    val (_, onDynamicThemeChange) = rememberPreference(DynamicThemeKey, defaultValue = true)

    val (backgroundColorInt, onBackgroundColorChange) = rememberPreference(AppBackgroundColorKey, defaultValue = 0)
    val (textColorInt, onTextColorChange) = rememberPreference(AppTextColorKey, defaultValue = 0)

    val selectedThemeColor = Color(selectedThemeColorInt)
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Helper function to handle color selection with dynamic theme toggle
    val handleColorSelection: (Color) -> Unit = { color ->
        onSelectedThemeColorChange(color.toArgb())
        val isDynamicColor = color == DefaultThemeColor
        onDynamicThemeChange(isDynamicColor)
    }

    val onThemeModeSelect: (DarkMode, Boolean) -> Unit = { newMode, newPureBlack ->
        onDarkModeChange(newMode)
        onPureBlackChange(newPureBlack)
        onBackgroundColorChange(0)
        onTextColorChange(0)
    }

    val onResetToConvxDefault: () -> Unit = {
        onBackgroundColorChange(0)
        onTextColorChange(0)
    }

    val onReset: () -> Unit = {
        onDarkModeChange(DarkMode.AUTO)
        onPureBlackChange(false)
        onSelectedThemeColorChange(DefaultThemeColor.toArgb())
        onDynamicThemeChange(true)
        onBackgroundColorChange(0)
        onTextColorChange(0)
    }

    if (isLandscape) {
        LandscapeThemeLayout(
            darkMode = darkMode,
            pureBlack = pureBlack,
            onThemeModeSelect = onThemeModeSelect,
            selectedThemeColor = selectedThemeColor,
            onSelectedThemeColorChange = handleColorSelection,
            backgroundColorInt = backgroundColorInt,
            onBackgroundColorChange = onBackgroundColorChange,
            textColorInt = textColorInt,
            onTextColorChange = onTextColorChange,
            onResetToConvxDefault = onResetToConvxDefault,
            onReset = onReset,
        )
    } else {
        PortraitThemeLayout(
            darkMode = darkMode,
            pureBlack = pureBlack,
            onThemeModeSelect = onThemeModeSelect,
            selectedThemeColor = selectedThemeColor,
            onSelectedThemeColorChange = handleColorSelection,
            backgroundColorInt = backgroundColorInt,
            onBackgroundColorChange = onBackgroundColorChange,
            textColorInt = textColorInt,
            onTextColorChange = onTextColorChange,
            onResetToConvxDefault = onResetToConvxDefault,
            onReset = onReset,
        )
    }

    TopAppBar(
            windowInsets = appTopBarWindowInsets(),
        title = { Text(stringResource(R.string.theme_colors)) },
        navigationIcon = {
            IconButton(onClick = { navController.navigateUp() }) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
        }
    )
}

@Composable
fun PortraitThemeLayout(
    darkMode: DarkMode,
    pureBlack: Boolean,
    onThemeModeSelect: (DarkMode, Boolean) -> Unit,
    selectedThemeColor: Color,
    onSelectedThemeColorChange: (Color) -> Unit,
    backgroundColorInt: Int,
    onBackgroundColorChange: (Int) -> Unit,
    textColorInt: Int,
    onTextColorChange: (Int) -> Unit,
    onResetToConvxDefault: () -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .width(120.dp)
                .height(240.dp),
            contentAlignment = Alignment.Center
        ) {
            ThemeMockupPortrait(
                darkMode = darkMode,
                pureBlack = pureBlack,
                themeColor = selectedThemeColor
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        ThemeControls(
            darkMode = darkMode,
            pureBlack = pureBlack,
            onThemeModeSelect = onThemeModeSelect,
            backgroundColorInt = backgroundColorInt,
            onBackgroundColorChange = onBackgroundColorChange,
            textColorInt = textColorInt,
            onTextColorChange = onTextColorChange,
            onResetToConvxDefault = onResetToConvxDefault,
            onReset = onReset,
        )

        Spacer(modifier = Modifier.height(16.dp))

        HomeBackgroundControls()

        Spacer(modifier = Modifier.height(120.dp))
    }
}

@Composable
fun LandscapeThemeLayout(
    darkMode: DarkMode,
    pureBlack: Boolean,
    onThemeModeSelect: (DarkMode, Boolean) -> Unit,
    selectedThemeColor: Color,
    onSelectedThemeColorChange: (Color) -> Unit,
    backgroundColorInt: Int,
    onBackgroundColorChange: (Int) -> Unit,
    textColorInt: Int,
    onTextColorChange: (Int) -> Unit,
    onResetToConvxDefault: () -> Unit,
    onReset: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
    ) {
        Column(
            modifier = Modifier
                .weight(0.4f)
                .fillMaxHeight()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .heightIn(max = 300.dp),
                contentAlignment = Alignment.Center
            ) {
                ThemeMockup(
                    darkMode = darkMode,
                    pureBlack = pureBlack,
                    themeColor = selectedThemeColor
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(0.6f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(end = 16.dp, top = 16.dp, bottom = 16.dp)
        ) {
            ThemeControls(
                darkMode = darkMode,
                pureBlack = pureBlack,
                onThemeModeSelect = onThemeModeSelect,
                backgroundColorInt = backgroundColorInt,
                onBackgroundColorChange = onBackgroundColorChange,
                textColorInt = textColorInt,
                onTextColorChange = onTextColorChange,
                onResetToConvxDefault = onResetToConvxDefault,
                onReset = onReset,
            )

            Spacer(modifier = Modifier.height(16.dp))

            HomeBackgroundControls()

            Spacer(modifier = Modifier.height(80.dp))
        }
    }
}

@Composable
fun ThemeControls(
    darkMode: DarkMode,
    pureBlack: Boolean,
    onThemeModeSelect: (DarkMode, Boolean) -> Unit,
    backgroundColorInt: Int,
    onBackgroundColorChange: (Int) -> Unit,
    textColorInt: Int,
    onTextColorChange: (Int) -> Unit,
    onResetToConvxDefault: () -> Unit,
    onReset: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.theme_mode),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top
                ) {
                    // System mode (AUTO)
                    ModeCircle(
                        darkMode = darkMode,
                        pureBlack = pureBlack,
                        targetMode = DarkMode.AUTO,
                        targetPureBlack = false,
                        label = stringResource(R.string.theme_mode_system),
                        onClick = {
                            onThemeModeSelect(DarkMode.AUTO, false)
                        },
                        showIcon = true
                    )
                    
                    // Vertical divider to separate System from manual modes
                    Box(
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .width(1.dp)
                            .height(32.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    
                    // Manual modes (Light, Dark, Pure Black)
                    ModeCircle(
                        darkMode = darkMode,
                        pureBlack = pureBlack,
                        targetMode = DarkMode.OFF,
                        targetPureBlack = false,
                        label = stringResource(R.string.theme_mode_light),
                        onClick = {
                            onThemeModeSelect(DarkMode.OFF, false)
                        },
                        showIcon = false
                    )
                    
                    ModeCircle(
                        darkMode = darkMode,
                        pureBlack = pureBlack,
                        targetMode = DarkMode.ON,
                        targetPureBlack = false,
                        label = stringResource(R.string.theme_mode_dark),
                        onClick = {
                            onThemeModeSelect(DarkMode.ON, false)
                        },
                        showIcon = false
                    )
                    
                    ModeCircle(
                        darkMode = darkMode,
                        pureBlack = pureBlack,
                        targetMode = DarkMode.ON,
                        targetPureBlack = true,
                        label = stringResource(R.string.theme_mode_oled),
                        onClick = {
                            onThemeModeSelect(DarkMode.ON, true)
                        },
                        showIcon = false
                    )
                }
            }

            AppBackgroundTextColorSection(
                darkMode = darkMode,
                pureBlack = pureBlack,
                backgroundColorInt = backgroundColorInt,
                onBackgroundColorChange = onBackgroundColorChange,
                textColorInt = textColorInt,
                onTextColorChange = onTextColorChange,
                onResetToConvxDefault = onResetToConvxDefault,
            )

            TextButton(
                onClick = onReset,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.reset))
            }
        }
    }
}

/**
 * App-wide background and text color controls.
 * Automatically configured with Convx's signature aesthetic palettes when switching modes,
 * while allowing full user customization and curated presets.
 */
@Composable
private fun AppBackgroundTextColorSection(
    darkMode: DarkMode,
    pureBlack: Boolean,
    backgroundColorInt: Int,
    onBackgroundColorChange: (Int) -> Unit,
    textColorInt: Int,
    onTextColorChange: (Int) -> Unit,
    onResetToConvxDefault: () -> Unit,
) {
    val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDarkEffective = darkMode == DarkMode.ON || (darkMode == DarkMode.AUTO && isSystemDark)
    val convxPreset = when {
        !isDarkEffective -> ConvxThemePresets.LightBackground to ConvxThemePresets.LightText
        pureBlack -> ConvxThemePresets.PureBlackBackground to ConvxThemePresets.PureBlackText
        else -> ConvxThemePresets.DarkBackground to ConvxThemePresets.DarkText
    }

    val backgroundColor = if (backgroundColorInt == 0) convxPreset.first else Color(backgroundColorInt)
    val defaultTextForCurrentBg = if (backgroundColorInt != 0) {
        if (backgroundColor.luminance() > 0.30f) Color(0xFF1C1C1E) else Color.White
    } else {
        convxPreset.second
    }
    val textColor = if (textColorInt == 0) defaultTextForCurrentBg else Color(textColorInt)

    val isCurrentConvxDefault = backgroundColorInt == 0 && textColorInt == 0

    var showBackgroundPicker by remember { mutableStateOf(false) }
    var showTextPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_background_text_color),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.app_background_text_color_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isCurrentConvxDefault) {
                FilledTonalButton(
                    onClick = onResetToConvxDefault,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.refresh),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.convx_default),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        val displayedTextColor = if (textColorInt != 0) {
            resolveAdaptiveCustomTextColor(textColorInt, backgroundColor.toArgb())
        } else {
            textColor
        }
        val textContrastAdjusted = textColorInt != 0 &&
            displayedTextColor.toArgb() != (textColorInt or 0xFF000000.toInt())

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppColorSwatchCard(
                label = stringResource(R.string.background_color),
                roleDescription = stringResource(R.string.background_color_role_desc),
                color = backgroundColor,
                statusText = stringResource(if (backgroundColorInt != 0) R.string.theme_color_custom else R.string.theme_color_preset),
                onClick = { showBackgroundPicker = true },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            AppColorSwatchCard(
                label = stringResource(R.string.text_color),
                roleDescription = stringResource(R.string.text_color_role_desc),
                color = displayedTextColor,
                statusText = when {
                    textContrastAdjusted -> stringResource(R.string.theme_color_auto_contrast)
                    textColorInt != 0 -> stringResource(R.string.theme_color_custom)
                    else -> stringResource(R.string.theme_color_preset)
                },
                onClick = { showTextPicker = true },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }

        // Quick Presets Row
        Text(
            text = stringResource(R.string.presets),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SuggestionChip(
                onClick = onResetToConvxDefault,
                label = { Text(stringResource(R.string.convx_default)) },
                icon = {
                    if (isCurrentConvxDefault) {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )

            if (!isDarkEffective) {
                ThemePresetChip(
                    name = "Clean Frost",
                    bg = Color(0xFFF6F7F9),
                    text = Color(0xFF1C1C1E),
                    currentBg = backgroundColor,
                    currentText = textColor,
                    onSelect = { bg, tx ->
                        onBackgroundColorChange(bg.toArgb())
                        onTextColorChange(tx.toArgb())
                    }
                )
                ThemePresetChip(
                    name = "Warm Ivory",
                    bg = Color(0xFFFBF9F5),
                    text = Color(0xFF2B2625),
                    currentBg = backgroundColor,
                    currentText = textColor,
                    onSelect = { bg, tx ->
                        onBackgroundColorChange(bg.toArgb())
                        onTextColorChange(tx.toArgb())
                    }
                )
                ThemePresetChip(
                    name = "Pure White",
                    bg = Color(0xFFFFFFFF),
                    text = Color(0xFF111111),
                    currentBg = backgroundColor,
                    currentText = textColor,
                    onSelect = { bg, tx ->
                        onBackgroundColorChange(bg.toArgb())
                        onTextColorChange(tx.toArgb())
                    }
                )
            } else {
                ThemePresetChip(
                    name = "Midnight Slate",
                    bg = Color(0xFF121214),
                    text = Color(0xFFFFFFFF),
                    currentBg = backgroundColor,
                    currentText = textColor,
                    onSelect = { bg, tx ->
                        onBackgroundColorChange(bg.toArgb())
                        onTextColorChange(tx.toArgb())
                    }
                )
                ThemePresetChip(
                    name = "OLED Pitch",
                    bg = Color(0xFF000000),
                    text = Color(0xFFFFFFFF),
                    currentBg = backgroundColor,
                    currentText = textColor,
                    onSelect = { bg, tx ->
                        onBackgroundColorChange(bg.toArgb())
                        onTextColorChange(tx.toArgb())
                    }
                )
                ThemePresetChip(
                    name = "Deep Navy",
                    bg = Color(0xFF0D1117),
                    text = Color(0xFFE6EDF3),
                    currentBg = backgroundColor,
                    currentText = textColor,
                    onSelect = { bg, tx ->
                        onBackgroundColorChange(bg.toArgb())
                        onTextColorChange(tx.toArgb())
                    }
                )
            }
        }
    }

    if (showBackgroundPicker) {
        ColorPickerDialog(
            initialColor = backgroundColor,
            title = stringResource(R.string.background_color),
            defaultColor = convxPreset.first,
            onDismiss = { showBackgroundPicker = false },
            onConfirm = {
                onBackgroundColorChange(it.toArgb())
                showBackgroundPicker = false
            },
            onReset = {
                onBackgroundColorChange(0)
                showBackgroundPicker = false
            }
        )
    }

    if (showTextPicker) {
        ColorPickerDialog(
            initialColor = textColor,
            title = stringResource(R.string.text_color),
            defaultColor = defaultTextForCurrentBg,
            onDismiss = { showTextPicker = false },
            onConfirm = {
                onTextColorChange(it.toArgb())
                showTextPicker = false
            },
            onReset = {
                onTextColorChange(0)
                showTextPicker = false
            }
        )
    }
}

@Composable
private fun AppColorSwatchCard(
    label: String,
    roleDescription: String,
    color: Color,
    statusText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape)
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                text = roleDescription,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ThemePresetChip(
    name: String,
    bg: Color,
    text: Color,
    currentBg: Color,
    currentText: Color,
    onSelect: (Color, Color) -> Unit,
) {
    val isSelected = currentBg == bg && currentText == text
    FilterChip(
        selected = isSelected,
        onClick = { onSelect(bg, text) },
        label = { Text(name) },
        leadingIcon = {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, text.copy(alpha = 0.5f), CircleShape)
            )
        }
    )
}

@Composable
fun ModeCircle(
    darkMode: DarkMode,
    pureBlack: Boolean,
    targetMode: DarkMode,
    targetPureBlack: Boolean,
    label: String,
    showIcon: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val isSystemDark = isSystemInDarkTheme()
    val isSelected = darkMode == targetMode && (targetMode == DarkMode.AUTO || pureBlack == targetPureBlack)
    
    val effectiveDark = when (targetMode) {
        DarkMode.AUTO -> isSystemDark
        DarkMode.ON -> true
        DarkMode.OFF -> false
    }
    
    // Use actual system colors for AUTO mode on Android 12+
    val modeColorScheme = if (targetMode == DarkMode.AUTO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        rememberDynamicColorScheme(
            seedColor = DefaultThemeColor,
            isDark = effectiveDark,
            style = PaletteStyle.TonalSpot
        )
    }
    
    val fillColor = when {
        targetPureBlack -> Color.Black
        effectiveDark -> modeColorScheme.surface
        else -> modeColorScheme.surface
    }
    
    // Animated border width
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 3.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "borderWidth"
    )
    
    // Animated scale for the entire circle
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "scale"
    )
    
    val interactionSource = remember { MutableInteractionSource() }
    
    val contentDesc = when {
        targetPureBlack -> stringResource(R.string.cd_pure_black_mode)
        targetMode == DarkMode.OFF -> stringResource(R.string.cd_light_mode)
        targetMode == DarkMode.ON -> stringResource(R.string.cd_dark_mode)
        else -> stringResource(R.string.cd_system_mode)
    }
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(fillColor)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(
                        width = borderWidth,
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape
                    )
                } else {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                }
            )
            .bounceClick(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
            .semantics {
                contentDescription = contentDesc
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            showIcon -> {
                Icon(
                    painter = painterResource(R.drawable.sync),
                    contentDescription = null,
                    tint = modeColorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
            isSelected -> {
                androidx.compose.animation.AnimatedVisibility(
                    visible = isSelected,
                    enter = fadeIn(animationSpec = tween(300)) + scaleIn(
                        initialScale = 0.3f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ),
                    exit = fadeOut(animationSpec = tween(150)) + scaleOut(
                        targetScale = 0.3f,
                        animationSpec = tween(150)
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = null,
                        tint = if (fillColor.luminance() > 0.5f) Color(0xFF1C1C1E) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
    }
}

@Composable
fun ThemeMockup(
    darkMode: DarkMode,
    pureBlack: Boolean,
    themeColor: Color
) {
    val isSystemDark = isSystemInDarkTheme()
    val useDark = when (darkMode) {
        DarkMode.AUTO -> isSystemDark
        DarkMode.ON -> true
        DarkMode.OFF -> false
    }

    vivimusicTheme(
        darkTheme = useDark,
        pureBlack = pureBlack,
        themeColor = themeColor
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .aspectRatio(9f / 18f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(MaterialTheme.colorScheme.secondary, CircleShape)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Aa",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp))
                    )
                    
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1.2f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(6.dp))
                        )
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(6.dp))
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
fun ThemeMockupPortrait(
    darkMode: DarkMode,
    pureBlack: Boolean,
    themeColor: Color
) {
    val isSystemDark = isSystemInDarkTheme()
    val useDark = when (darkMode) {
        DarkMode.AUTO -> isSystemDark
        DarkMode.ON -> true
        DarkMode.OFF -> false
    }

    vivimusicTheme(
        darkTheme = useDark,
        pureBlack = pureBlack,
        themeColor = themeColor
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Header (20% of height)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.2f)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(MaterialTheme.colorScheme.secondary, CircleShape)
                        )
                    }
                }

                // Main Content (60% of height)
                Column(
                    modifier = Modifier
                        .weight(0.6f)
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Aa",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(4.dp))
                    )
                    
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1.2f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(4.dp))
                        )
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(4.dp))
                        )
                    }
                }

                // FAB Area (20% of height)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.2f)
                        .padding(6.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    )
                }
            }
        }
    }
}
