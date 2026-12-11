/**
 * vivimusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.constants.EnableGoogleCastKey
import com.convx.music.ui.player.AudioDevicePopoverContent
import com.convx.music.utils.rememberPreference
import timber.log.Timber

/**
 * A Composable Cast button that shows available Cast devices.
 * Uses [LocalPlayerPopoverHost] when inside Player V2 for a cohesive Liquid Glass popover,
 * or falls back to [LocalMenuState] outside the player.
 */
@Composable
fun CastButton(
    modifier: Modifier = Modifier,
    tintColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    val popoverHost = LocalPlayerPopoverHost.current

    var castAvailable by remember { mutableStateOf(false) }
    var mediaRouter by remember { mutableStateOf<MediaRouter?>(null) }
    var routeSelector by remember { mutableStateOf<MediaRouteSelector?>(null) }
    var availableRoutes by remember { mutableStateOf<List<MediaRouter.RouteInfo>>(emptyList()) }
    var castAnchor by remember { mutableStateOf<PopoverAnchorRect?>(null) }

    val (enableGoogleCast) = rememberPreference(
        key = EnableGoogleCastKey,
        defaultValue = true
    )

    val castHandler by (playerConnection?.service?.castConnectionHandlerFlow?.collectAsState()
        ?: remember { mutableStateOf(null) })
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val isConnecting by castHandler?.isConnecting?.collectAsState() ?: remember { mutableStateOf(false) }
    val currentMetadata by playerConnection?.mediaMetadata?.collectAsState() ?: remember { mutableStateOf(null) }

    LaunchedEffect(enableGoogleCast) {
        if (!enableGoogleCast) {
            if (isCasting) {
                castHandler?.disconnect()
            }
            castAvailable = false
            mediaRouter = null
            routeSelector = null
            availableRoutes = emptyList()
            return@LaunchedEffect
        }
        try {
            CastContext.getSharedInstance(context)
            mediaRouter = MediaRouter.getInstance(context)
            routeSelector = MediaRouteSelector.Builder()
                .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
                .build()
            castAvailable = true
        } catch (e: Exception) {
            Timber.d("Cast not available: ${e.message}")
            castAvailable = false
        }
    }

    LaunchedEffect(enableGoogleCast, castHandler) {
        if (enableGoogleCast) {
            try {
                castHandler?.initialize()
            } catch (e: Exception) {
                Timber.d("Cast handler initialize unavailable: ${e.message}")
            }
        }
    }

    DisposableEffect(mediaRouter, routeSelector) {
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
                updateRoutes(router, routeSelector) { availableRoutes = it }
            }

            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
                updateRoutes(router, routeSelector) { availableRoutes = it }
            }

            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
                updateRoutes(router, routeSelector) { availableRoutes = it }
            }
        }

        routeSelector?.let { selector ->
            mediaRouter?.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
            updateRoutes(mediaRouter, selector) { availableRoutes = it }
        }

        onDispose {
            mediaRouter?.removeCallback(callback)
        }
    }

    if (enableGoogleCast && castAvailable) {
        Box(
            modifier = modifier.captureAnchorBounds { castAnchor = it }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable {
                        if (currentMetadata == null && !isCasting) {
                            Toast.makeText(context, "Play a song first to cast", Toast.LENGTH_SHORT).show()
                            return@clickable
                        }

                        val currentRoute = if (isCasting) {
                            mediaRouter?.routes?.find { route ->
                                routeSelector?.let { selector ->
                                    route.matchesSelector(selector) && route.isSelected
                                } == true
                            }
                        } else null

                        val anchor = castAnchor
                        if (popoverHost != null && anchor != null) {
                            popoverHost.show(anchor) { dismiss ->
                                CastRoutesPopoverContent(
                                    onOpenAudioDevices = {
                                        popoverHost.pushPage { deviceDismiss ->
                                            AudioDevicePopoverContent(
                                                onBack = { popoverHost.popPage() },
                                                onDismiss = deviceDismiss,
                                            )
                                        }
                                    },
                                    onDismiss = dismiss,
                                )
                            }
                        } else {
                            menuState.show {
                                CastPickerSheet(
                                    routes = availableRoutes,
                                    isConnecting = isConnecting,
                                    currentlyConnectedRoute = currentRoute,
                                    onRouteSelected = { route ->
                                        castHandler?.connectToRoute(route)
                                        menuState.dismiss()
                                    },
                                    onDisconnect = {
                                        castHandler?.disconnect()
                                        menuState.dismiss()
                                    }
                                )
                            }
                        }
                    }
            ) {
                Image(
                    painter = painterResource(
                        if (isCasting) R.drawable.cast_connected else R.drawable.cast
                    ),
                    contentDescription = if (isCasting) "Stop casting" else "Cast",
                    colorFilter = ColorFilter.tint(
                        if (isCasting) MaterialTheme.colorScheme.primary else tintColor
                    ),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
fun CastRoutesPopoverContent(
    onOpenAudioDevices: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onDismiss: () -> Unit = {},
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val castHandler by (playerConnection?.service?.castConnectionHandlerFlow?.collectAsState()
        ?: remember { mutableStateOf(null) })
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val isConnecting by castHandler?.isConnecting?.collectAsState() ?: remember { mutableStateOf(false) }

    var mediaRouter by remember { mutableStateOf<MediaRouter?>(null) }
    var routeSelector by remember { mutableStateOf<MediaRouteSelector?>(null) }
    var availableRoutes by remember { mutableStateOf<List<MediaRouter.RouteInfo>>(emptyList()) }

    LaunchedEffect(Unit) {
        try {
            CastContext.getSharedInstance(context)
            mediaRouter = MediaRouter.getInstance(context)
            routeSelector = MediaRouteSelector.Builder()
                .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
                .build()
        } catch (e: Exception) {
            Timber.d("Cast routes unavailable: ${e.message}")
        }
    }

    LaunchedEffect(castHandler) {
        try {
            castHandler?.initialize()
        } catch (e: Exception) {
            Timber.d("Cast handler initialize unavailable: ${e.message}")
        }
    }

    DisposableEffect(mediaRouter, routeSelector) {
        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
                updateRoutes(router, routeSelector) { availableRoutes = it }
            }

            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
                updateRoutes(router, routeSelector) { availableRoutes = it }
            }

            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
                updateRoutes(router, routeSelector) { availableRoutes = it }
            }
        }
        routeSelector?.let { selector ->
            mediaRouter?.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
            updateRoutes(mediaRouter, selector) { availableRoutes = it }
        }
        onDispose { mediaRouter?.removeCallback(callback) }
    }

    val currentRoute = remember(isCasting, availableRoutes, mediaRouter, routeSelector) {
        if (isCasting) {
            mediaRouter?.routes?.find { route ->
                routeSelector?.let { selector ->
                    route.matchesSelector(selector) && route.isSelected
                } == true
            }
        } else null
    }

    val fg = LocalContentColor.current
    Column(modifier = Modifier.fillMaxWidth()) {
        if (onBack != null) {
            PopoverSubpageHeader(
                title = stringResource(R.string.popover_cast_to_device),
                onBack = onBack,
            )
        } else {
            Text(
                text = stringResource(R.string.popover_cast_to_device),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (isConnecting) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                CircularProgressIndicator(
                    color = fg,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else if (currentRoute != null) {
            PopoverMenuItem(
                title = currentRoute.name,
                subtitle = stringResource(R.string.popover_disconnect),
                accentColor = Color(0xFFFF6961),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.cast_connected),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailing = {
                    Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = {
                    castHandler?.disconnect()
                    onDismiss()
                },
            )
        } else if (availableRoutes.isEmpty()) {
            Text(
                text = stringResource(R.string.popover_no_cast_devices),
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        } else {
            availableRoutes.forEach { route ->
                PopoverMenuItem(
                    title = route.name,
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.cast),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        castHandler?.connectToRoute(route)
                        onDismiss()
                    },
                )
            }
        }

        if (onOpenAudioDevices != null) {
            PopoverDivider()
            PopoverMenuItem(
                title = stringResource(R.string.audio_devices),
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.speaker_apple),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = onOpenAudioDevices,
            )
        }
    }
}

private fun updateRoutes(
    router: MediaRouter?,
    selector: MediaRouteSelector?,
    onUpdate: (List<MediaRouter.RouteInfo>) -> Unit
) {
    if (router == null || selector == null) {
        onUpdate(emptyList())
        return
    }
    val routes = router.routes.filter { route ->
        route.matchesSelector(selector) && !route.isDefault
    }
    onUpdate(routes)
}
