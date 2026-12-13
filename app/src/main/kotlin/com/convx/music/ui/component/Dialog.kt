/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.R

import kotlinx.coroutines.delay

/** When true inside a Player popover flow, dialogs adopt Convx's translucent dark-glass surface. */
val LocalDialogDarkGlass = staticCompositionLocalOf { false }

/** When true inside an [OverlayMenu] glass surface, menu groups and action grids use translucent glass pills. */
val LocalGlassPopupSurface = staticCompositionLocalOf { false }

private val DarkGlassDialogShape = RoundedCornerShape(24.dp)
private val DarkGlassDialogContainer = Color(0xFF1C1C1E).copy(alpha = 0.94f)
private val DarkGlassDialogRim = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.34f),
        Color.White.copy(alpha = 0.10f),
    )
)

@Composable
internal fun ProvideDarkGlassDialogTheme(
    darkGlass: Boolean,
    content: @Composable () -> Unit,
) {
    if (!darkGlass) {
        content()
        return
    }
    val glassScheme = MaterialTheme.colorScheme.copy(
        primary = Color.White,
        onPrimary = Color(0xFF141416),
        primaryContainer = Color.White.copy(alpha = 0.16f),
        onPrimaryContainer = Color.White,
        secondary = Color.White.copy(alpha = 0.85f),
        onSecondary = Color(0xFF141416),
        secondaryContainer = Color.White.copy(alpha = 0.14f),
        onSecondaryContainer = Color.White,
        surface = Color(0xFF1C1C1E),
        surfaceContainerLow = Color(0xFF1F1F22),
        surfaceContainer = Color(0xFF242428),
        surfaceContainerHigh = Color(0xFF242428),
        surfaceContainerHighest = Color.White.copy(alpha = 0.08f),
        surfaceVariant = Color(0xFF2C2C2E),
        background = Color(0xFF1C1C1E),
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color.White.copy(alpha = 0.72f),
        outline = Color.White.copy(alpha = 0.32f),
        outlineVariant = Color.White.copy(alpha = 0.16f),
        error = Color(0xFFFF6961),
        onError = Color(0xFF141416),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )
    MaterialTheme(colorScheme = glassScheme) {
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}

/**
 * Adaptive MaterialTheme provider for Mini & Large Glass Popups:
 * Dark Smoked Glass in Dark Mode / Full Player, and crisp Light Frosted Glass in Light Mode.
 */
@Composable
internal fun ProvideGlassPopupTheme(
    isLight: Boolean,
    content: @Composable () -> Unit,
) {
    if (!isLight) {
        ProvideDarkGlassDialogTheme(darkGlass = true, content = content)
        return
    }
    val lightGlassScheme = MaterialTheme.colorScheme.copy(
        primary = Color(0xFF1C1C1E),
        onPrimary = Color.White,
        primaryContainer = Color.Black.copy(alpha = 0.08f),
        onPrimaryContainer = Color(0xFF1C1C1E),
        secondary = Color(0xFF48484A),
        onSecondary = Color.White,
        secondaryContainer = Color.Black.copy(alpha = 0.06f),
        onSecondaryContainer = Color(0xFF1C1C1E),
        surface = Color(0xFFF5F5F7),
        surfaceContainerLow = Color(0xFFEEEEF2),
        surfaceContainer = Color(0xFFE8E8ED),
        surfaceContainerHigh = Color(0xFFE5E5EA),
        surfaceContainerHighest = Color.Black.copy(alpha = 0.06f),
        surfaceVariant = Color(0xFFE5E5EA),
        background = Color(0xFFF5F5F7),
        onBackground = Color(0xFF1C1C1E),
        onSurface = Color(0xFF1C1C1E),
        onSurfaceVariant = Color(0xFF6C6C70),
        outline = Color.Black.copy(alpha = 0.22f),
        outlineVariant = Color.Black.copy(alpha = 0.10f),
        error = Color(0xFFD32F2F),
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
    MaterialTheme(colorScheme = lightGlassScheme) {
        CompositionLocalProvider(LocalContentColor provides Color(0xFF1C1C1E), content = content)
    }
}

@Composable
fun DefaultDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    buttons: (@Composable RowScope.() -> Unit)? = null,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit,
) {
    val darkGlass = LocalDialogDarkGlass.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ProvideDarkGlassDialogTheme(darkGlass) {
            Surface(
                modifier = Modifier.widthIn(max = 480.dp).padding(24.dp),
                shape = if (darkGlass) DarkGlassDialogShape else AlertDialogDefaults.shape,
                color = if (darkGlass) DarkGlassDialogContainer else AlertDialogDefaults.containerColor,
                contentColor = if (darkGlass) Color.White else MaterialTheme.colorScheme.onSurface,
                border = if (darkGlass) BorderStroke(0.75.dp, DarkGlassDialogRim) else null,
                tonalElevation = if (darkGlass) 0.dp else AlertDialogDefaults.TonalElevation
            ) {
                Column(
                    horizontalAlignment = horizontalAlignment,
                    modifier = modifier
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (icon != null) {
                        CompositionLocalProvider(
                            LocalContentColor provides if (darkGlass) Color.White else AlertDialogDefaults.iconContentColor
                        ) {
                            Box(
                                Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                icon()
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                    }
                    if (title != null) {
                        CompositionLocalProvider(
                            LocalContentColor provides if (darkGlass) Color.White else AlertDialogDefaults.titleContentColor
                        ) {
                            ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                                Box(
                                    // Align the title to the center when an icon is present.
                                    Modifier.align(if (icon == null) Alignment.Start else Alignment.CenterHorizontally)
                                ) {
                                    title()
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                    }

                    content()

                    if (buttons != null) {
                        Spacer(Modifier.height(24.dp))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            CompositionLocalProvider(
                                LocalContentColor provides if (darkGlass) Color.White else MaterialTheme.colorScheme.primary
                            ) {
                                ProvideTextStyle(
                                    value = MaterialTheme.typography.labelLarge
                                ) {
                                    buttons()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionPromptDialog(
    title: String? = null,
    titleBar: @Composable (RowScope.() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onReset: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    DefaultDialog(
        onDismiss = onDismiss,
        title = if (titleBar != null) {
            { Row { titleBar() } }
        } else if (title != null) {
            {
                Text(
                    text = title,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        } else null,
        buttons = {
            if (onReset != null) {
                Row(modifier = Modifier.weight(1f)) {
                    TextButton(
                        onClick = { onReset() },
                    ) {
                        Text(stringResource(R.string.reset))
                    }
                }
            }

            if (onCancel != null) {
                TextButton(
                    onClick = { onCancel() }
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            }

            TextButton(
                onClick = { onConfirm() }
            ) {
                Text(stringResource(android.R.string.ok))
            }
        }
    ) {
        content()
    }
}

@Composable
fun ListDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val darkGlass = LocalDialogDarkGlass.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        ProvideDarkGlassDialogTheme(darkGlass) {
            val dialogBackdrop = rememberLayerBackdrop()
            CompositionLocalProvider(
                LocalAppPopoverHost provides null,
                LocalAppBackdrop provides dialogBackdrop,
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 480.dp).padding(24.dp),
                    shape = if (darkGlass) DarkGlassDialogShape else AlertDialogDefaults.shape,
                    color = if (darkGlass) DarkGlassDialogContainer else AlertDialogDefaults.containerColor,
                    contentColor = if (darkGlass) Color.White else MaterialTheme.colorScheme.onSurface,
                    border = if (darkGlass) BorderStroke(0.75.dp, DarkGlassDialogRim) else null,
                    tonalElevation = if (darkGlass) 0.dp else AlertDialogDefaults.TonalElevation,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = modifier
                            .padding(vertical = 24.dp)
                            .imePadding(),
                    ) {
                        header?.invoke(this)
                        LazyColumn(content = content)
                    }
                }
            }
        }
    }
}

@Composable
fun InfoLabel(
    text: String
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(horizontal = 8.dp)
) {
    Icon(
        painter = painterResource(id = R.drawable.info),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(4.dp)
    )
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
fun TextFieldDialog(
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    initialTextFieldValue: TextFieldValue = TextFieldValue(),
    placeholder: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    autoFocus: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 10,
    isInputValid: (String) -> Boolean = { it.isNotEmpty() },
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: (String) -> Unit = {},

    // new multi-field support
    textFields: List<Pair<String, TextFieldValue>>? = null,
    onTextFieldsChange: ((Int, TextFieldValue) -> Unit)? = null,
    onDoneMultiple: ((List<String>) -> Unit)? = null,

    onDismiss: () -> Unit,
    autoDismiss: Boolean = true,
    extraContent: (@Composable () -> Unit)? = null,
) {
    val legacyFieldState = remember { mutableStateOf(initialTextFieldValue) }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (autoFocus) {
            delay(300)
            focusRequester.requestFocus()
        }
    }

    DefaultDialog(
        onDismiss = onDismiss,
        modifier = modifier,
        icon = icon,
        title = title,
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }

            val isValid = textFields?.all { isInputValid(it.second.text) }
                ?: isInputValid(legacyFieldState.value.text)

            TextButton(
                enabled = isValid,
                onClick = {
                    if (autoDismiss) onDismiss()
                    if (textFields != null && onDoneMultiple != null) {
                        onDoneMultiple(textFields.map { it.second.text })
                    } else {
                        onDone(legacyFieldState.value.text)
                    }
                }
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            if (textFields != null) {
                textFields.forEachIndexed { index, (label, value) ->
                    TextField(
                        value = value,
                        onValueChange = { onTextFieldsChange?.invoke(index, it) },
                        placeholder = { Text(label) },
                        singleLine = singleLine,
                        maxLines = maxLines,
                        colors = OutlinedTextFieldDefaults.colors(),
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (singleLine) ImeAction.Done else ImeAction.None,
                            keyboardType = keyboardType
                        ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (onDoneMultiple != null) {
                                onDoneMultiple(textFields.map { it.second.text })
                                if (autoDismiss) onDismiss()
                            }
                        }
                    ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (index < textFields.size - 1) 12.dp else 0.dp)
                            .then(if (index == 0) Modifier.focusRequester(focusRequester) else Modifier)
                    )
                }
            } else {
                TextField(
                    value = legacyFieldState.value,
                    onValueChange = { legacyFieldState.value = it },
                    placeholder = placeholder,
                    singleLine = singleLine,
                    maxLines = maxLines,
                    colors = OutlinedTextFieldDefaults.colors(),
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (singleLine) ImeAction.Done else ImeAction.None,
                        keyboardType = keyboardType
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onDone(legacyFieldState.value.text)
                            if (autoDismiss) onDismiss()
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }

            extraContent?.invoke()
        }
    }
}
