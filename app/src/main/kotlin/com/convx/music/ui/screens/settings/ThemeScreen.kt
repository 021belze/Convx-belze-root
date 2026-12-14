package com.convx.music.ui.screens.settings

import com.convx.music.ui.utils.appTopBarWindowInsets
import android.content.res.Configuration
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.convx.music.ui.utils.bounceClick
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.convx.music.ui.component.ColorPickerDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.convx.music.R
import com.convx.music.constants.DarkModeKey
import com.convx.music.constants.DynamicThemeKey
import com.convx.music.constants.PureBlackKey
import com.convx.music.constants.PureBlackMiniPlayerKey
import com.convx.music.constants.SelectedThemeColorKey
import com.convx.music.constants.AppBackgroundColorKey
import com.convx.music.constants.AppTextColorKey
import com.convx.music.ui.theme.DefaultThemeColor
import com.convx.music.ui.theme.LoopinThemeCatalog
import com.convx.music.ui.theme.resolveCuratedBackgroundColor
import com.convx.music.ui.theme.vivimusicTheme
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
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
    val (_, onTextColorChange) = rememberPreference(AppTextColorKey, defaultValue = 0)

    val selectedThemeColor = Color(selectedThemeColorInt)
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isSystemDark = isSystemInDarkTheme()
    val isDarkEffective = darkMode == DarkMode.ON || (darkMode == DarkMode.AUTO && isSystemDark)
    var showAccentPicker by rememberSaveable { mutableStateOf(false) }

    // Helper function to handle accent color selection (for active icons & controls only).
    // Keeps DynamicThemeKey enabled so upgrading users aren't stranded without player artwork glow.
    val handleColorSelection: (Color) -> Unit = { color ->
        onSelectedThemeColorChange(color.toArgb())
        onDynamicThemeChange(true)
    }

    val onThemeModeSelect: (DarkMode) -> Unit = { newMode ->
        val switchingPolarity = (newMode == DarkMode.ON) != isDarkEffective
        onDarkModeChange(newMode)
        if (switchingPolarity) {
            onPureBlackChange(false)
            onBackgroundColorChange(0)
            onTextColorChange(0)
        }
    }

    val onSelectCuratedPreset: (Color) -> Unit = { bg ->
        onBackgroundColorChange(bg.toArgb())
        onTextColorChange(0)
        onPureBlackChange(bg == Color.Black)
    }

    val onResetToConvxDefault: () -> Unit = {
        onBackgroundColorChange(0)
        onTextColorChange(0)
        onPureBlackChange(false)
    }

    val onReset: () -> Unit = {
        onDarkModeChange(DarkMode.ON)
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
            onOpenAccentPicker = { showAccentPicker = true },
            backgroundColorInt = backgroundColorInt,
            onSelectCuratedPreset = onSelectCuratedPreset,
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
            onOpenAccentPicker = { showAccentPicker = true },
            backgroundColorInt = backgroundColorInt,
            onSelectCuratedPreset = onSelectCuratedPreset,
            onResetToConvxDefault = onResetToConvxDefault,
            onReset = onReset,
        )
    }

    if (showAccentPicker) {
        ColorPickerDialog(
            initialColor = selectedThemeColor,
            title = stringResource(R.string.theme_icon_accent_color),
            defaultColor = DefaultThemeColor,
            onDismiss = { showAccentPicker = false },
            onConfirm = { picked ->
                handleColorSelection(picked)
                showAccentPicker = false
            },
            onReset = {
                handleColorSelection(DefaultThemeColor)
                showAccentPicker = false
            },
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
    onThemeModeSelect: (DarkMode) -> Unit,
    selectedThemeColor: Color,
    onSelectedThemeColorChange: (Color) -> Unit,
    onOpenAccentPicker: () -> Unit,
    backgroundColorInt: Int,
    onSelectCuratedPreset: (Color) -> Unit,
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
            selectedThemeColor = selectedThemeColor,
            onSelectedThemeColorChange = onSelectedThemeColorChange,
            onOpenAccentPicker = onOpenAccentPicker,
            backgroundColorInt = backgroundColorInt,
            onSelectCuratedPreset = onSelectCuratedPreset,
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
    onThemeModeSelect: (DarkMode) -> Unit,
    selectedThemeColor: Color,
    onSelectedThemeColorChange: (Color) -> Unit,
    onOpenAccentPicker: () -> Unit,
    backgroundColorInt: Int,
    onSelectCuratedPreset: (Color) -> Unit,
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
                selectedThemeColor = selectedThemeColor,
                onSelectedThemeColorChange = onSelectedThemeColorChange,
                onOpenAccentPicker = onOpenAccentPicker,
                backgroundColorInt = backgroundColorInt,
                onSelectCuratedPreset = onSelectCuratedPreset,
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
    onThemeModeSelect: (DarkMode) -> Unit,
    selectedThemeColor: Color,
    onSelectedThemeColorChange: (Color) -> Unit,
    onOpenAccentPicker: () -> Unit,
    backgroundColorInt: Int,
    onSelectCuratedPreset: (Color) -> Unit,
    onResetToConvxDefault: () -> Unit,
    onReset: () -> Unit,
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDarkEffective = darkMode == DarkMode.ON || (darkMode == DarkMode.AUTO && isSystemDark)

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
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top
                ) {
                    ModeCircle(
                        isSelected = !isDarkEffective,
                        isDarkOption = false,
                        label = stringResource(R.string.theme_mode_light),
                        onClick = { onThemeModeSelect(DarkMode.OFF) },
                    )

                    ModeCircle(
                        isSelected = isDarkEffective,
                        isDarkOption = true,
                        label = stringResource(R.string.theme_mode_dark),
                        onClick = { onThemeModeSelect(DarkMode.ON) },
                    )
                }
            }

            CuratedSurfacePresetsSection(
                isDarkEffective = isDarkEffective,
                pureBlack = pureBlack,
                backgroundColorInt = backgroundColorInt,
                onSelectCuratedPreset = onSelectCuratedPreset,
                onResetToConvxDefault = onResetToConvxDefault,
            )

            IconAccentColorSection(
                selectedThemeColor = selectedThemeColor,
                onSelectedThemeColorChange = onSelectedThemeColorChange,
                onOpenAccentPicker = onOpenAccentPicker,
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
 * Curated Loopin surface presets for Light and Dark modes.
 * Keeps existing curated presets while retiring free background/text pickers
 * that could break readability across cards and lists.
 */
@Composable
private fun CuratedSurfacePresetsSection(
    isDarkEffective: Boolean,
    pureBlack: Boolean,
    backgroundColorInt: Int,
    onSelectCuratedPreset: (Color) -> Unit,
    onResetToConvxDefault: () -> Unit,
) {
    val activeCuratedBg = remember(backgroundColorInt, isDarkEffective, pureBlack) {
        resolveCuratedBackgroundColor(backgroundColorInt, isDarkEffective)
            ?: if (isDarkEffective && pureBlack) Color.Black else null
    }
    val isCurrentConvxDefault = activeCuratedBg == null
    val presets = if (isDarkEffective) LoopinThemeCatalog.DarkPresets else LoopinThemeCatalog.LightPresets

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.theme_surface_presets),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.theme_surface_presets_desc),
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

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = isCurrentConvxDefault,
                onClick = onResetToConvxDefault,
                label = { Text(stringResource(R.string.convx_default)) },
                leadingIcon = if (isCurrentConvxDefault) {
                    {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else null
            )

            presets.forEach { preset ->
                ThemePresetChip(
                    name = preset.name,
                    bg = preset.background,
                    isSelected = activeCuratedBg == preset.background,
                    onSelect = { onSelectCuratedPreset(preset.background) }
                )
            }
        }
    }
}

/**
 * Icon & control accent color picker (Convx 2.0.4 style): lets users customize
 * active navigation icons, sliders, and highlights without tinting body text or cards.
 */
@Composable
private fun IconAccentColorSection(
    selectedThemeColor: Color,
    onSelectedThemeColorChange: (Color) -> Unit,
    onOpenAccentPicker: () -> Unit,
) {
    val isCustomColor = LoopinThemeCatalog.AccentPresets.none {
        it.color.toArgb() == selectedThemeColor.toArgb()
    }
    val customLabel = stringResource(R.string.theme_custom_color)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.theme_icon_accent_color),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.theme_icon_accent_color_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selectedThemeColor.toArgb() != DefaultThemeColor.toArgb()) {
                TextButton(
                    onClick = { onSelectedThemeColorChange(DefaultThemeColor) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reset),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LoopinThemeCatalog.AccentPresets.forEach { preset ->
                val isSelected = selectedThemeColor.toArgb() == preset.color.toArgb()
                AccentSwatchCircle(
                    color = preset.color,
                    label = preset.name,
                    isSelected = isSelected,
                    onClick = { onSelectedThemeColorChange(preset.color) },
                )
            }

            // Custom accent picker circle (48dp minimum touch target)
            Column(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = customLabel,
                        onClick = onOpenAccentPicker,
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val customTint = if (isCustomColor) selectedThemeColor else MaterialTheme.colorScheme.surfaceContainerHighest
                val customIconTint = if (isCustomColor) {
                    if (selectedThemeColor.luminance() > 0.5f) Color(0xFF1C1C1E) else Color.White
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(customTint)
                        .border(
                            width = if (isCustomColor) 2.5.dp else 1.dp,
                            color = if (isCustomColor) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.palette),
                        contentDescription = null,
                        tint = customIconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = customLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isCustomColor) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isCustomColor) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AccentSwatchCircle(
    color: Color,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "accentSwatchScale",
    )
    val checkTint = if (color.luminance() > 0.5f) Color(0xFF1C1C1E) else Color.White

    Column(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (isSelected) 2.5.dp else 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(18.dp),
                )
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
private fun ThemePresetChip(
    name: String,
    bg: Color,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val swatchBorder = if (bg.luminance() > 0.5f) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.35f)
    FilterChip(
        selected = isSelected,
        onClick = onSelect,
        label = { Text(name) },
        leadingIcon = {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, swatchBorder, CircleShape)
            )
        }
    )
}

@Composable
fun ModeCircle(
    isSelected: Boolean,
    isDarkOption: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val fillColor = if (isDarkOption) Color(0xFF121214) else Color(0xFFF2F2F7)

    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 3.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "borderWidth"
    )

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "scale"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val contentDesc = stringResource(if (isDarkOption) R.string.cd_dark_mode else R.string.cd_light_mode)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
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
                    modifier = Modifier.size(22.dp)
                )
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
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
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
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            }
        }
    }
}
