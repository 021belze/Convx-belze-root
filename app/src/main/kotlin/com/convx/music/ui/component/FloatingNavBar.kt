/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.convx.music.ui.component

import androidx.activity.compose.BackHandler
import com.convx.music.constants.AppBackgroundColorKey
import com.convx.music.constants.AppTextColorKey
import com.convx.music.utils.rememberPreference
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateColorAsState
import com.convx.music.ui.utils.Motion
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.convx.music.R
import com.convx.music.constants.SearchSource
import com.convx.music.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.convx.music.ui.component.backdrop.isRenderEffectSupported
import com.convx.music.ui.player.FloatingMiniPlayer
import com.convx.music.ui.screens.Screens
import com.convx.music.ui.screens.search.DynamicSearchPlaceholder
import com.convx.music.ui.component.floatingtabbar.FloatingTabBar
import com.convx.music.ui.component.floatingtabbar.LocalTabBarBackdropFrozen
import com.convx.music.ui.component.floatingtabbar.FloatingTabBarDefaults
import com.convx.music.ui.component.floatingtabbar.FloatingTabBarScrollConnection
import com.convx.music.ui.component.floatingtabbar.clipWhilePressed
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.theme.LocalAccentTextColor
import com.convx.music.ui.theme.resolveAdaptiveCustomTextColor
import com.convx.music.ui.utils.bounceClick
import kotlinx.coroutines.delay

// Kyant0/Capsule's continuous (superellipse) capsule instead of a circular-arc
// RoundedCornerShape — smoother corners, and lerp-able for the puck's
// drag-to-search morph (see FloatingTabBar's ExpandedTabs).
private val NavBarShape = ContinuousRoundedRectangle(percent = 50)

// Matches FloatingTabBar's own SearchBarRowHeight (the search-expanded row's
// height, itself matched to the inline mini player's shrunk height) so the
// bar doesn't visibly resize the moment the keyboard opens.
private val NavBarSearchBarHeight = 48.dp

// Width the expanded row needs for everything that is NOT a tab slot: the
// standalone search circle (a square as tall as the row — ~57dp at fontScale 1,
// more as the label grows) plus the gap before it and the pill's own horizontal
// content padding. Whatever is left is split between the tabs. Deliberately a
// couple of dp generous: under-reserving starves the circle, and the Row hands
// it the leftover width, which is what made the search icon render smaller than
// the bar it sits beside.
private val NavBarStandaloneReserve = 80.dp

// Floor for a tab slot. Below this the icon and its label stop reading as one
// target; a phone narrow enough to hit this floor gets a bar that overflows
// slightly instead of tabs that are unusable.
private val NavBarMinTabWidth = 56.dp

// How long the mini player/icon hide transition (AnimatedContent in
// AppFloatingNavBar) takes to clear the screen before the keyboard pulls up.
private const val KeyboardOpenDelayMs = 260L

/**
 * The iOS 26 style floating navigation bar — the app's only bottom bar.
 *
 * Collapses to an inline pill while scrolling down (driven by [scrollConnection]) and
 * expands back on scroll up. The search destination is rendered as the standalone
 * circular tab. When the liquid glass effect is enabled for the navigation bar, the tab
 * bar surfaces sample the app backdrop through [Modifier.liquidGlass].
 *
 * When [showPlayerAccessory] is true the now playing controls dock into the bar as an
 * accessory (a pill above the tabs when expanded, inline between the tab pill and the
 * search tab when collapsed) and [onAccessoryClick] opens the full player.
 *
 * Search mode (whenever [currentRoute] is `search_input` or `search/{query}`) is driven
 * by [LocalNavSearchState]: the tab group shrinks to the current screen's own icon and
 * the search circle expands into a search bar (see [FloatingTabBar]'s searchMode). A
 * second tap on that bar flips [NavSearchState.keyboardActive], swapping the whole bar
 * for [NavBarSearchInputBar] — a real text field docked above the keyboard.
 */
@Composable
fun AppFloatingNavBar(
    navigationItems: List<Screens>,
    currentRoute: String?,
    onItemClick: (Screens, Boolean) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    modifier: Modifier = Modifier,
    pureBlack: Boolean = false,
    showPlayerAccessory: Boolean = false,
    onAccessoryClick: () -> Unit = {},
    onAccessoryLyricsClick: (() -> Unit)? = null,
    onAccessoryQueueClick: (() -> Unit)? = null,
    // Live fractional tab index while the main tabs pager is moving, null otherwise --
    // see FloatingTabBar's own `tabPosition`. This is what makes the puck travel WITH
    // the page instead of springing to it once the page has already arrived.
    tabPosition: (() -> Float?)? = null,
) {
    val navSearch = LocalNavSearchState.current

    // Slide + spring bounce instead of a flat Crossfade: the mini player/current-
    // screen icon side drops down and out, the keyboard pill rises up and in
    // (and reverses on the way back). Bouncier (Medium) coming in, no-bounce
    // going out — matches how the rest of the bar's own spring transitions
    // read (settle in, not settle out).
    AnimatedContent(
        targetState = navSearch.keyboardActive,
        modifier = modifier,
        transitionSpec = {
            if (targetState) {
                (slideInVertically(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                ) { it / 2 } + fadeIn()) togetherWith
                    (slideOutVertically(
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                    ) { it } + fadeOut())
            } else {
                (slideInVertically(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                ) { it } + fadeIn()) togetherWith
                    (slideOutVertically(
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                    ) { it / 2 } + fadeOut())
            }
        },
        label = "navBarKeyboardActive",
    ) { keyboardActive ->
        if (keyboardActive) {
            NavBarSearchInputBar(
                state = navSearch,
                pureBlack = pureBlack,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            AppFloatingNavBarChrome(
                navigationItems = navigationItems,
                currentRoute = currentRoute,
                onItemClick = onItemClick,
                scrollConnection = scrollConnection,
                pureBlack = pureBlack,
                showPlayerAccessory = showPlayerAccessory,
                onAccessoryClick = onAccessoryClick,
                onAccessoryLyricsClick = onAccessoryLyricsClick,
                onAccessoryQueueClick = onAccessoryQueueClick,
                searchModeActive = navSearch.visualActive,
                navSearch = navSearch,
                tabPosition = tabPosition,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AppFloatingNavBarChrome(
    navigationItems: List<Screens>,
    currentRoute: String?,
    onItemClick: (Screens, Boolean) -> Unit,
    scrollConnection: FloatingTabBarScrollConnection,
    pureBlack: Boolean,
    showPlayerAccessory: Boolean,
    onAccessoryClick: () -> Unit,
    onAccessoryLyricsClick: (() -> Unit)?,
    onAccessoryQueueClick: (() -> Unit)?,
    searchModeActive: Boolean,
    navSearch: NavSearchState,
    tabPosition: (() -> Float?)?,
    modifier: Modifier,
) {
    // System back while search-expanded/search-inline (keyboard not active yet,
    // that state has its own BackHandler in NavBarSearchInputBar) -> same
    // animate-then-navigate exit as the bar's own back arrow / icon tap.
    BackHandler(enabled = searchModeActive, onBack = navSearch.onExit)

    // Last measured width of the normal (all-tabs) expanded row, held across
    // the switch into search mode so the bar doesn't visibly widen — search
    // mode's row targets this same width instead of filling all available space.
    var expandedContentWidthPx by remember { mutableStateOf<Int?>(null) }

    val glassConfig = LocalGlassEffectConfig.current
    val useGlass = glassConfig.isEnabledFor(GlassComponent.NAV_BAR) && isGlassAllowed()
    val useMiniPlayerGlass = glassConfig.isEnabledFor(GlassComponent.MINI_PLAYER) && isGlassAllowed()
    val appleMusicUi = LocalAppleMusicUi.current

    val (appBackgroundColorInt) = rememberPreference(AppBackgroundColorKey, 0)
    val (appTextColorInt) = rememberPreference(AppTextColorKey, 0)
    val glassAllowed = isGlassAllowed()
    val useCustomSolidNavTint = glassConfig.globalEnabled && glassAllowed && !useGlass && glassConfig.surfaceTintColor.isSpecified
    val useCustomSolidMiniTint = glassConfig.globalEnabled && glassAllowed && !useMiniPlayerGlass && glassConfig.surfaceTintColor.isSpecified
    val solidPillBackgroundColor = when {
        useCustomSolidNavTint -> glassConfig.surfaceTintColor.copy(alpha = 1f)
        pureBlack -> Color.Black
        appBackgroundColorInt != 0 -> {
            val bg = Color(appBackgroundColorInt)
            if (bg.luminance() > 0.5f) {
                if (bg.luminance() > 0.96f) Color.White else lerp(bg, Color.White, 0.65f)
            } else {
                lerp(bg, Color.White, 0.08f)
            }
        }
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val solidMiniPlayerBackgroundColor = when {
        useCustomSolidMiniTint -> glassConfig.surfaceTintColor.copy(alpha = 1f)
        pureBlack -> Color.Black
        appBackgroundColorInt != 0 -> {
            val bg = Color(appBackgroundColorInt)
            if (bg.luminance() > 0.5f) {
                if (bg.luminance() > 0.96f) Color.White else lerp(bg, Color.White, 0.65f)
            } else {
                lerp(bg, Color.White, 0.08f)
            }
        }
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val backgroundColor = if (useGlass) Color.Transparent else solidPillBackgroundColor
    val navRefBg = if (useGlass) MaterialTheme.colorScheme.surface else solidPillBackgroundColor
    val miniRefBg = if (useMiniPlayerGlass) MaterialTheme.colorScheme.surface else solidMiniPlayerBackgroundColor
    val solidPillTextColor = when {
        appTextColorInt != 0 -> resolveAdaptiveCustomTextColor(appTextColorInt, navRefBg.toArgb())
        useCustomSolidNavTint ->
            if (solidPillBackgroundColor.luminance() > 0.30f) Color.Black else Color.White
        pureBlack -> Color.White
        appBackgroundColorInt != 0 -> {
            if (solidPillBackgroundColor.luminance() > 0.30f) Color.Black else Color.White
        }
        else -> MaterialTheme.colorScheme.onSurface
    }
    val solidMiniPlayerTextColor = when {
        appTextColorInt != 0 -> resolveAdaptiveCustomTextColor(appTextColorInt, miniRefBg.toArgb())
        useCustomSolidMiniTint ->
            if (solidMiniPlayerBackgroundColor.luminance() > 0.30f) Color.Black else Color.White
        pureBlack -> Color.White
        appBackgroundColorInt != 0 -> {
            if (solidMiniPlayerBackgroundColor.luminance() > 0.30f) Color.Black else Color.White
        }
        else -> MaterialTheme.colorScheme.onSurface
    }
    val resolvedBarTextColor = if (appTextColorInt == 0 && useGlass) glassConfig.textColor else solidPillTextColor
    val rawMiniPlayerContentColor = if (appTextColorInt == 0 && useMiniPlayerGlass) glassConfig.textColor else solidMiniPlayerTextColor
    val miniPlayerContentColor by animateColorAsState(
        targetValue = rawMiniPlayerContentColor,
        animationSpec = Motion.appear(),
        label = "miniPlayerContentColor",
    )
    val rawTabTextColor = if (useCustomSolidNavTint && appTextColorInt == 0) {
        solidPillTextColor
    } else {
        resolvedTabTextColor(
            appTextColorInt = appTextColorInt,
            useGlass = useGlass,
            glassTextColor = glassConfig.textColor,
            pureBlack = pureBlack,
            appBackgroundColorInt = appBackgroundColorInt,
            referenceBackgroundColor = navRefBg,
            fallback = MaterialTheme.colorScheme.onSurface,
        )
    }
    val tabTextColor by animateColorAsState(
        targetValue = rawTabTextColor,
        animationSpec = Motion.appear(),
        label = "navBarTextColor",
    )
    val fallbackBgLum = when {
        pureBlack -> 0f
        appBackgroundColorInt != 0 -> Color(appBackgroundColorInt).luminance()
        else -> MaterialTheme.colorScheme.surface.luminance()
    }
    val navMaterial = NavBarMaterialTokens.resolveNavBarSurfaceColors(
        useGlass = useGlass,
        solidSurfaceColor = solidPillBackgroundColor,
        surfaceTintColor = glassConfig.surfaceTintColor,
        surfaceOpacity = glassConfig.surfaceOpacity,
        fallbackBackgroundLuminance = fallbackBgLum,
        customPuckColor = glassConfig.puckColor,
        configuredPuckOpacity = glassConfig.puckOpacity,
        baseContentColor = tabTextColor,
        accentColor = LocalAccentTextColor.current,
    )
    val miniPlayerMaterial = NavBarMaterialTokens.resolveNavBarSurfaceColors(
        useGlass = useMiniPlayerGlass,
        solidSurfaceColor = solidMiniPlayerBackgroundColor,
        surfaceTintColor = glassConfig.surfaceTintColor,
        surfaceOpacity = glassConfig.surfaceOpacity,
        fallbackBackgroundLuminance = fallbackBgLum,
        customPuckColor = glassConfig.puckColor,
        configuredPuckOpacity = glassConfig.puckOpacity,
        baseContentColor = miniPlayerContentColor,
        accentColor = Color.Unspecified,
    )
    val selectedContentColor = navMaterial.selectedContentColor
    val unselectedContentColor = navMaterial.unselectedContentColor

    val tabBarFrozen = LocalTabBarBackdropFrozen.current
    val appBackdropFrozen = LocalAppBackdropFrozen.current
    val combinedFrozen = remember(tabBarFrozen, appBackdropFrozen) {
        { tabBarFrozen() || appBackdropFrozen() || com.convx.music.ui.player.PlayerMorph.glassFrozen }
    }
    val tabBarContentModifier = if (useGlass) {
        Modifier.liquidGlass(
            config = glassConfig,
            shape = NavBarShape,
            highlightAlpha = 0.3f,
            frozen = combinedFrozen,
        )
    } else {
        Modifier.border(0.75.dp, navMaterial.islandRimColor, NavBarShape)
    }
    val miniPlayerContentModifier = if (useMiniPlayerGlass) {
        Modifier.liquidGlass(
            config = glassConfig,
            shape = NavBarShape,
            highlightAlpha = 0.3f,
            frozen = combinedFrozen,
        )
    } else {
        Modifier.border(0.75.dp, miniPlayerMaterial.islandRimColor, NavBarShape)
    }

    val searchScreen = navigationItems.firstOrNull { it == Screens.Search }
    val tabScreens = remember(navigationItems) { navigationItems.filter { it != Screens.Search } }

    val selectedTabKey = rememberStickySelectedRoute(currentRoute, tabScreens)

    val sharedAccessory: (@Composable (Modifier, Boolean) -> Unit)? =
        if (showPlayerAccessory) {
            { accessoryModifier, isInline ->
                FloatingMiniPlayer(
                    isInline = isInline,
                    contentColor = miniPlayerContentColor,
                    onClick = onAccessoryClick,
                    onLyricsClick = onAccessoryLyricsClick,
                    onQueueClick = onAccessoryQueueClick,
                    modifier = accessoryModifier.then(miniPlayerContentModifier),
                )
            }
        } else {
            null
        }

    BoxWithConstraints(modifier) {
        val tabWidth = if (tabScreens.isEmpty()) {
            FloatingTabBarDefaults.TabWidth
        } else {
            ((maxWidth - NavBarStandaloneReserve) / tabScreens.size)
                .coerceIn(NavBarMinTabWidth, FloatingTabBarDefaults.TabWidth)
        }

        val puckGlassMode = NavBarMaterialTokens.resolveNavBarPuckGlassMode(
            globalGlassEnabled = glassConfig.globalEnabled && isGlassAllowed(),
            navBarGlassEnabled = glassConfig.navBarEnabled,
            style = glassConfig.style,
            renderEffectSupported = isRenderEffectSupported(),
            surfaceOpacity = glassConfig.surfaceOpacity,
        )

        FloatingTabBar(
            selectedTabKey = selectedTabKey,
            tabPosition = tabPosition,
            scrollConnection = scrollConnection,
            modifier = Modifier.fillMaxWidth(),
            tabBarContentModifier = tabBarContentModifier,
            sharedAccessory = sharedAccessory,
            colors = FloatingTabBarDefaults.colors(
                backgroundColor = backgroundColor,
                accessoryBackgroundColor = if (useMiniPlayerGlass) Color.Transparent else solidMiniPlayerBackgroundColor,
            ),
            sizes = FloatingTabBarDefaults.sizes(
                tabBarContentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp),
                tabExpandedContentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp),
                tabInlineContentPadding = PaddingValues(8.dp),
                tabWidth = tabWidth,
            ),
            backdrop = if (puckGlassMode == NavBarPuckGlassMode.COMBINED_BACKDROP) {
                LocalAppBackdrop.current
            } else {
                null
            },
            puckGlassMode = puckGlassMode,
            tabsBackdropSurfaceColor = if (useGlass) {
                val resolvedTint = if (glassConfig.surfaceTintColor.isSpecified) {
                    glassConfig.surfaceTintColor
                } else if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                    Color(0xFFFAFAFA)
                } else {
                    Color(0xFF4A4A4E)
                }
                resolvedTint.copy(alpha = glassConfig.surfaceOpacity.coerceIn(0f, 1f))
            } else {
                solidPillBackgroundColor
            },
            // The puck tints its whole sampled icon row with this one colour, and a
            // second crisp copy of the icon (below, "the selected icon drawn a second
            // time") is redrawn on top in tabTextColor as the drag settles. The two
            // must match exactly — the lens warp offsets this sampled copy slightly
            // from the crisp one, so any color mismatch between them reads as a
            // doubled/ghosted icon, not just a subtle glow. tabTextColor is already
            // the contrast-correct choice (global text color when set, else the
            // glass system's own computed contrast) — reuse it instead of deriving
            // a second, different "correct" color.
            accentColor = navMaterial.selectedContentColor,
            puckColor = navMaterial.puckFillColor,
            puckRestAlpha = navMaterial.puckRestAlpha,
            puckRimColor = navMaterial.puckRimColor,
            searchMode = searchModeActive,
            searchBarContent = if (searchModeActive) {
                { contentModifier ->
                    SearchBarPlaceholder(
                        state = navSearch,
                        contentColor = resolvedBarTextColor,
                        modifier = contentModifier,
                    )
                }
            } else {
                null
            },
            expandedContentWidthPx = expandedContentWidthPx,
            onExpandedWidthChanged = { expandedContentWidthPx = it },
        ) {
            tabScreens.forEach { screen ->
                val isSelected = screen.route == selectedTabKey
                tab(
                    key = screen.route,
                    title = {
                        Text(
                            text = stringResource(screen.titleId),
                            color = if (isSelected) selectedContentColor else unselectedContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 10.sp,
                        )
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                screen.icon(appleMusicUi)
                            ),
                            contentDescription = stringResource(screen.titleId),
                            tint = if (isSelected) selectedContentColor else unselectedContentColor,
                            modifier = Modifier.size(30.dp),
                        )
                    },
                    onClick = {
                        // In search mode this is the shrunk current-screen icon —
                        // tapping it exits (animate back, then navigate) rather than
                        // re-navigating to itself.
                        if (searchModeActive) {
                            navSearch.onExit()
                        } else {
                            onItemClick(screen, isRouteSelected(currentRoute, screen.route, navigationItems))
                        }
                    },
                )
            }

            if (searchScreen != null) {
                val screen = searchScreen
                val isSelected = screen.route == selectedTabKey
                standaloneTab(
                    key = screen.route,
                    title = {
                        Text(
                            text = stringResource(screen.titleId),
                            color = if (isSelected) selectedContentColor else unselectedContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 10.sp,
                        )
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                screen.icon(appleMusicUi)
                            ),
                            contentDescription = stringResource(screen.titleId),
                            tint = if (isSelected) selectedContentColor else unselectedContentColor,
                            modifier = Modifier.size(30.dp),
                        )
                    },
                    onClick = {
                        when {
                            !searchModeActive -> navSearch.onTapSearchIcon()
                            scrollConnection.isInline -> scrollConnection.expand()
                            else -> navSearch.onTapBar()
                        }
                    },
                )
            }
        }
    }
}

/**
 * Pre-keyboard search bar content — the wide slot [FloatingTabBar] expands the
 * search circle into once [searchMode] is on. Unfocused, placeholder-only; a tap
 * anywhere but the leading back arrow / trailing source toggle requests focus via
 * [NavSearchState.onTapBar], which flips [NavSearchState.keyboardActive] and swaps
 * the whole nav bar for [NavBarSearchInputBar]. Same back arrow / placeholder /
 * source-toggle layout as that keyboard-active pill, just unfocused — reads as
 * one continuous bar rather than a different-looking intermediate step.
 */
@Composable
private fun SearchBarPlaceholder(
    state: NavSearchState,
    contentColor: Color,
    modifier: Modifier,
) {
    // Same finger-tracking glow as the keyboard-active pill (NavBarSearchInputBar)
    // and the normal search circle (ExpandedStandaloneTab/InlineStandaloneTab).
    val glowScope = rememberCoroutineScope()
    val glow = remember(glowScope) { InteractiveHighlight(animationScope = glowScope) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .then(glow.gestureModifier)
            .then(glow.modifier)
            .bounceClick(onClick = state.onTapBar)
            .padding(start = 4.dp, end = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .bounceClick { state.onExit() }
                .padding(8.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_back),
                contentDescription = stringResource(R.string.dismiss),
                tint = contentColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.weight(1f)) {
            DynamicSearchPlaceholder(
                searchSource = state.searchSource,
                style = TextStyle(color = contentColor.copy(alpha = 0.6f), fontSize = 15.sp),
            )
        }
        if (state.canToggleSource) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .bounceClick { state.onToggleSource() }
                    .padding(9.dp)
            ) {
                Icon(
                    painter = painterResource(
                        when (state.searchSource) {
                            SearchSource.LOCAL -> R.drawable.library_music
                            SearchSource.ONLINE -> R.drawable.globe_search
                        }
                    ),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * Keyboard-active search state — replaces the whole nav bar (mini player and
 * current-screen icon included) while focused, since the keyboard covers that
 * screen space anyway. Docked above the keyboard via [Modifier.imePadding].
 * Relocated from the old [com.convx.music.ui.screens.search.SearchScreen]
 * bottomBar pill — same markup, now driven by hoisted [NavSearchState].
 */
@Composable
private fun resolvedTabTextColor(
    appTextColorInt: Int,
    useGlass: Boolean,
    glassTextColor: Color,
    pureBlack: Boolean,
    appBackgroundColorInt: Int,
    referenceBackgroundColor: Color,
    fallback: Color,
): Color = when {
    appTextColorInt != 0 -> resolveAdaptiveCustomTextColor(appTextColorInt, referenceBackgroundColor.toArgb())
    useGlass -> glassTextColor
    pureBlack -> Color.White
    appBackgroundColorInt != 0 -> if (referenceBackgroundColor.luminance() > 0.30f) Color.Black else Color.White
    else -> fallback
}

@Composable
fun NavBarSearchInputBar(
    state: NavSearchState,
    pureBlack: Boolean,
    modifier: Modifier,
    applyNavigationBarPadding: Boolean = true,
    autoFocusOnEnter: Boolean = true,
) {
    val glassConfig = LocalGlassEffectConfig.current
    val glassAllowed = isGlassAllowed()
    val useGlass = glassConfig.isEnabledFor(GlassComponent.NAV_BAR) && glassAllowed
    val useCustomSolidSearchTint = glassConfig.globalEnabled && glassAllowed && !useGlass && glassConfig.surfaceTintColor.isSpecified
    val (appTextColorInt) = rememberPreference(AppTextColorKey, 0)
    val (appBackgroundColorInt) = rememberPreference(AppBackgroundColorKey, 0)
    val solidSearchBg = when {
        useCustomSolidSearchTint -> glassConfig.surfaceTintColor.copy(alpha = 1f)
        pureBlack -> Color.Black
        appBackgroundColorInt != 0 -> {
            val bg = Color(appBackgroundColorInt)
            if (bg.luminance() > 0.5f) {
                if (bg.luminance() > 0.96f) Color.White else lerp(bg, Color.White, 0.65f)
            } else {
                lerp(bg, Color.White, 0.08f)
            }
        }
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    // On glass, take the adaptive glass content colour rather than a flat white —
    // the search field is the one piece of chrome the user is actively reading.
    val searchRefBg = if (useGlass) MaterialTheme.colorScheme.surface else solidSearchBg
    val onTint = if (useCustomSolidSearchTint && appTextColorInt == 0) {
        if (solidSearchBg.luminance() > 0.5f) Color.Black else Color.White
    } else {
        resolvedTabTextColor(
            appTextColorInt = appTextColorInt,
            useGlass = useGlass,
            glassTextColor = glassConfig.textColor,
            pureBlack = pureBlack,
            appBackgroundColorInt = appBackgroundColorInt,
            referenceBackgroundColor = searchRefBg,
            fallback = MaterialTheme.colorScheme.onSurface,
        )
    }
    val fallbackSearchBgLum = when {
        pureBlack -> 0f
        appBackgroundColorInt != 0 -> Color(appBackgroundColorInt).luminance()
        else -> MaterialTheme.colorScheme.surface.luminance()
    }
    val searchPillMaterial = NavBarMaterialTokens.resolveNavBarSurfaceColors(
        useGlass = useGlass,
        solidSurfaceColor = solidSearchBg,
        surfaceTintColor = glassConfig.surfaceTintColor,
        surfaceOpacity = glassConfig.surfaceOpacity,
        fallbackBackgroundLuminance = fallbackSearchBgLum,
        customPuckColor = glassConfig.puckColor,
        configuredPuckOpacity = glassConfig.puckOpacity,
        baseContentColor = onTint,
        accentColor = Color.Unspecified,
    )
    val pillShape = ContinuousRoundedRectangle(percent = 50)
    val coroutineScope = rememberCoroutineScope()
    // Finger-tracking glow, same as the nav bar puck's InteractiveHighlight: a
    // soft radial light follows the touch point across the glass pill.
    val pillGlow = remember(coroutineScope) { InteractiveHighlight(animationScope = coroutineScope) }

    // Keyboard's own back press just closes the keyboard (back to search-expanded)
    // rather than exiting search entirely — the visible back arrow does that.
    BackHandler(enabled = state.keyboardActive, onBack = state.onCloseKeyboard)

    // Let the mini player/icon finish sliding down and out (the AnimatedContent
    // transition in AppFloatingNavBar) before pulling the keyboard up — opening
    // it immediately made the two animations fight for the same screen space.
    LaunchedEffect(Unit) {
        if (autoFocusOnEnter || state.keyboardActive) {
            delay(KeyboardOpenDelayMs)
            state.focusRequester.requestFocus()
        }
    }
    LaunchedEffect(state.keyboardActive) {
        if (state.keyboardActive && !autoFocusOnEnter) {
            state.focusRequester.requestFocus()
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .imePadding()
            .then(if (applyNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
            // Tight above the keyboard (top-only breathing room) rather than
            // padded on both sides — it should read as docked to the keyboard,
            // not floating with a gap above it.
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 2.dp)
            .height(NavBarSearchBarHeight)
            .then(
                if (useGlass) {
                    Modifier.liquidGlass(
                        config = glassConfig,
                        shape = pillShape,
                        highlightAlpha = 0.3f,
                        frozen = { state.query.text.isNotEmpty() },
                    )
                } else {
                    Modifier
                        .shadow(elevation = 6.dp, shape = pillShape, clip = false)
                        .clip(pillShape)
                        .background(solidSearchBg)
                        .border(0.75.dp, searchPillMaterial.islandRimColor, pillShape)
                }
            )
            .then(pillGlow.gestureModifier)
            .clipWhilePressed(pillGlow, pillShape)
            .then(pillGlow.modifier)
            .padding(horizontal = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .bounceClick { state.onExit() }
                .padding(12.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_back),
                contentDescription = stringResource(R.string.dismiss),
                tint = onTint,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (state.query.text.isEmpty()) {
                DynamicSearchPlaceholder(
                    searchSource = state.searchSource,
                    style = TextStyle(color = onTint.copy(alpha = 0.6f), fontSize = 16.sp),
                )
            }
            BasicTextField(
                value = state.query,
                onValueChange = state.onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = onTint, fontSize = 16.sp),
                cursorBrush = SolidColor(onTint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // Some IMEs render the requested Search action as Done/Go instead
                // (or don't reliably report it at all) — handle every plausible
                // submit action so the button always does something.
                keyboardActions = KeyboardActions(
                    onSearch = { state.onSubmit(state.query.text) },
                    onDone = { state.onSubmit(state.query.text) },
                    onGo = { state.onSubmit(state.query.text) },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(state.focusRequester)
                    // Some OEM keyboards (Samsung's included) don't reliably report
                    // the IME search action through KeyboardActions.onSearch — catch
                    // the raw Enter key too so submit isn't only reachable by tapping
                    // a suggestion.
                    .onKeyEvent {
                        if (it.key == Key.Enter) {
                            state.onSubmit(state.query.text)
                            true
                        } else {
                            false
                        }
                    }
            )
        }
        if (state.query.text.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .bounceClick { state.onQueryChange(TextFieldValue("")) }
                    .padding(12.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = null,
                    tint = onTint,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (state.canToggleSource) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .bounceClick { state.onToggleSource() }
                    .padding(12.dp)
            ) {
                Icon(
                    painter = painterResource(
                        when (state.searchSource) {
                            SearchSource.LOCAL -> R.drawable.library_music
                            SearchSource.ONLINE -> R.drawable.globe_search
                        }
                    ),
                    contentDescription = null,
                    tint = onTint,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
