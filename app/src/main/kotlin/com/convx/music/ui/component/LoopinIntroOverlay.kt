/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Process-scoped guard so the cold-start intro plays once per app launch and
 * never replays on configuration changes, rotation, or dark/light theme toggle.
 */
object LoopinIntroSessionState {
    @Volatile
    var hasPlayed: Boolean = false
}

private const val LOOPIN_VIEWBOX_W = 300f
private const val LOOPIN_VIEWBOX_H = 450f

// Exact master vector geometry from loopin.svg (viewBox 0 0 300 450)
private const val LOOPIN_FOLD_PATH_DATA =
    "M150 300C118.323 300 87.4593 289.972 61.8321 271.352C36.2052 252.733 17.1302 226.479 7.34152 196.352" +
        "L78.6708 173.176C83.565 188.24 93.1026 201.367 105.916 210.676C118.73 219.986 134.162 225 150 225V300Z"

private const val LOOPIN_MAIN_PATH_DATA =
    "M270 450H0V375C0.000003 335.217 15.8031 297.064 43.9335 268.934C72.0642 240.803 110.218 225 150 225" +
        "L151.482 224.985C166.799 224.683 181.67 219.695 194.083 210.677C206.896 201.367 216.435 188.24 221.329 173.177" +
        "C226.223 158.114 226.223 141.886 221.329 126.823C216.435 111.76 206.896 98.6328 194.083 89.3232" +
        "C181.27 80.0139 165.838 75 150 75C134.162 75 118.73 80.0139 105.917 89.3232C93.1035 98.6328 83.5653 111.76 78.6708 126.823" +
        "C73.7766 141.886 73.7766 158.114 78.6708 173.177L7.34181 196.354C-2.44691 166.227 -2.44689 133.773 7.34181 103.646" +
        "C17.1305 73.5204 36.2043 47.2656 61.8312 28.6465C87.4581 10.0273 118.323 0.000007 150 0" +
        "C181.677 0 212.542 10.0273 238.169 28.6465C263.796 47.2656 282.869 73.5204 292.658 103.646" +
        "C302.448 133.773 302.448 166.227 292.658 196.354C282.869 226.48 263.796 252.734 238.169 271.354" +
        "C213.343 289.391 183.601 299.365 152.968 299.971L150 300C130.109 300 111.032 307.902 96.9669 321.966" +
        "C82.9017 336.033 75 355.11 75 375H270V450Z"

private val LoopinCoral = Color(0xFFFA2D48)
private val LoopinDeepFold = Color(0xFF620000)
private val LoopinSoftPink = Color(0xFFFFC3C4)

// Master single-clock timeline (1850ms total)
private const val TOTAL_MS = 1850f
private const val RIBBON_HEAD_START = 0f
private const val RIBBON_HEAD_END = 760f
private const val RIBBON_TAIL_START = 160f
private const val RIBBON_TAIL_END = 820f
private const val ARCH_SWEEP_START = 320f
private const val ARCH_SWEEP_END = 740f
private const val EMBLEM_REVEAL_START = 560f
private const val EMBLEM_REVEAL_END = 860f
private const val BEAT_MS = 820f
private const val PULSE_MS = 280f
private const val RIPPLE_MS = 620f
private const val ZOOM_START = 1140f
private const val ZOOM_END = 1850f
private const val PORTAL_IRIS_START = 1180f
private const val PORTAL_IRIS_END = 1420f

/** Cap per-frame advancement (~2 frames at 60Hz) so cold-start stalls pause instead of skipping the intro. */
private const val MAX_STEP_MS = 34f

/**
 * Cold-start Loopin intro drawn over the live app using a single frame-capped clock
 * (zero Compose recompositions during playback):
 *
 * 1. Two C1-smooth diagonal ribbons sweep in from top-right and bottom-left corners,
 *    wrapping seamlessly into the exact Loopin emblem geometry.
 * 2. The exact vector emblem from `loopin.svg` locks in with a tactile haptic tick,
 *    subtle breathing pulse, and an expanding coral ripple ring.
 * 3. Centered strictly on the Loopin upper ring hole `(150, 150)`, the logo zooms past
 *    the camera while `ClipOp.Difference` opens the live app directly through the ring's
 *    circular aperture.
 */
@Composable
fun LoopinIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    val clock = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) {
            var last = withFrameNanos { it }
            var beatFired = false
            while (clock.floatValue < TOTAL_MS) {
                val now = withFrameNanos { it }
                val step = ((now - last) / 1e6f).coerceIn(0f, MAX_STEP_MS)
                last = now
                val next = (clock.floatValue + step).coerceAtMost(TOTAL_MS)
                clock.floatValue = next
                if (!beatFired && next >= BEAT_MS) {
                    beatFired = true
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
        }
        LoopinIntroSessionState.hasPlayed = true
        onFinished()
    }

    if (reduceMotion) return

    // Parse & cache exact loopin.svg paths and gradients once
    val foldPath = remember { PathParser().parsePathString(LOOPIN_FOLD_PATH_DATA).toPath() }
    val mainPath = remember { PathParser().parsePathString(LOOPIN_MAIN_PATH_DATA).toPath() }
    val foldBrush = remember {
        Brush.linearGradient(
            colors = listOf(LoopinCoral, LoopinDeepFold),
            start = Offset(50.5923f, 196.104f),
            end = Offset(89.9989f, 324f),
        )
    }
    val mainBrush = remember {
        Brush.linearGradient(
            colors = listOf(LoopinCoral, LoopinSoftPink),
            start = Offset(193.5f, 292.5f),
            end = Offset(267f, 499.5f),
        )
    }

    // Reusable draw-phase buffers (zero allocations per frame)
    val topRibbonFull = remember { Path() }
    val bottomRibbonFull = remember { Path() }
    val archRibbonFull = remember { Path() }
    val topSegment = remember { Path() }
    val bottomSegment = remember { Path() }
    val archSegment = remember { Path() }
    val topMeasure = remember { PathMeasure() }
    val bottomMeasure = remember { PathMeasure() }
    val archMeasure = remember { PathMeasure() }
    val portalHole = remember { Path() }

    // [0]=w, [1]=h, [2]=topEntryFraction, [3]=bottomEntryFraction
    val cachedGeom = remember { FloatArray(4) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            // Swallow stray touches while the intro covers the screen
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (clock.floatValue < PORTAL_IRIS_END) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = clock.floatValue
        val logoHeight = min(w, h) * 0.24f
        val s = logoHeight / LOOPIN_VIEWBOX_H
        val logoWidth = LOOPIN_VIEWBOX_W * s
        val originX = (w - logoWidth) / 2f
        val originY = (h - logoHeight) / 2f
        val strokeW = 75f * s

        // Center and inner hole radius of the upper Loopin ring (150, 150, r_in = 75 in 300x450 viewBox)
        val ringCx = originX + 150f * s
        val ringCy = originY + 150f * s
        val ringCenter = Offset(ringCx, ringCy)
        val ringR = 112.5f * s
        val innerHoleR = 75f * s

        // Rebuild C1-smooth ribbon paths only when canvas size changes
        if (cachedGeom[0] != w || cachedGeom[1] != h) {
            cachedGeom[0] = w
            cachedGeom[1] = h

            val ringRect = Rect(ringCx - ringR, ringCy - ringR, ringCx + ringR, ringCy + ringR)
            val offPad = strokeW * 1.6f

            // 1. Top-right diagonal ribbon -> exact C1-tangent arrival at top of ring -> wraps CCW around full ring
            topRibbonFull.reset()
            topRibbonFull.moveTo(w + offPad, -offPad)
            topRibbonFull.cubicTo(
                w * 0.72f,
                originY - logoHeight * 0.42f,
                ringCx + ringR * 1.45f,
                ringCy - ringR,
                ringCx,
                ringCy - ringR,
            )
            topMeasure.setPath(topRibbonFull, forceClosed = false)
            val topEntryLen = topMeasure.length

            topRibbonFull.arcTo(ringRect, startAngleDegrees = -90f, sweepAngleDegrees = -335f, forceMoveTo = false)
            topMeasure.setPath(topRibbonFull, forceClosed = false)
            cachedGeom[2] = if (topMeasure.length > 0f) (topEntryLen / topMeasure.length) else 0.5f

            // 2. Bottom-left diagonal ribbon -> exact C1-tangent arrival into the horizontal bottom bar
            val footY = originY + 412.5f * s
            val footStartX = originX + 37.5f * s
            val footEndX = originX + 270f * s

            bottomRibbonFull.reset()
            bottomRibbonFull.moveTo(-offPad, h + offPad)
            bottomRibbonFull.cubicTo(
                w * 0.16f,
                originY + logoHeight * 1.38f,
                originX - logoWidth * 0.52f,
                footY,
                footStartX,
                footY,
            )
            bottomMeasure.setPath(bottomRibbonFull, forceClosed = false)
            val bottomEntryLen = bottomMeasure.length

            bottomRibbonFull.lineTo(footEndX, footY)
            bottomMeasure.setPath(bottomRibbonFull, forceClosed = false)
            cachedGeom[3] = if (bottomMeasure.length > 0f) (bottomEntryLen / bottomMeasure.length) else 0.5f

            // 3. Lower curved shoulder joining bottom of upper ring (150, 262.5) down-left to (37.5, 412.5)
            val archCx = originX + 150f * s
            val archCy = originY + 375f * s
            val archRect = Rect(archCx - ringR, archCy - ringR, archCx + ringR, archCy + ringR)
            archRibbonFull.reset()
            archRibbonFull.moveTo(archCx, originY + 262.5f * s)
            archRibbonFull.arcTo(archRect, startAngleDegrees = -90f, sweepAngleDegrees = -90f, forceMoveTo = false)
            archRibbonFull.lineTo(footStartX, footY)
            archMeasure.setPath(archRibbonFull, forceClosed = false)
        }

        // Compute farthest corner distance from ring hole center so the portal always clears the entire screen
        val coverR = hypot(max(ringCx, w - ringCx), max(ringCy, h - ringCy)) * 1.06f
        val neededZoomScale = (coverR / (innerHoleR * 0.96f)).coerceAtLeast(14f)

        val headP = outQuart(phase(t, RIBBON_HEAD_START, RIBBON_HEAD_END))
        val tailP = outCubic(phase(t, RIBBON_TAIL_START, RIBBON_TAIL_END))
        val archP = outCubic(phase(t, ARCH_SWEEP_START, ARCH_SWEEP_END))
        val revealP = smoothStep(phase(t, EMBLEM_REVEAL_START, EMBLEM_REVEAL_END))
        val beatPulse = pulse(t - BEAT_MS)
        val zoomP = inCubic(phase(t, ZOOM_START, ZOOM_END))
        val portalIrisP = outCubic(phase(t, PORTAL_IRIS_START, PORTAL_IRIS_END))

        val emblemScale = (0.94f + 0.06f * outBackSoft(revealP)) *
            (1f + 0.065f * beatPulse) *
            (1f + (neededZoomScale - 1f) * zoomP.pow(1.75f))

        // Hole radius matches the scaling Loopin ring's inner aperture so the live app opens right through the loop
        val ringHoleR = innerHoleR * 1.01f * emblemScale * portalIrisP
        val safetyCoverR = coverR * inCubic(phase(t, ZOOM_START + 220f, TOTAL_MS))
        val holeR = max(ringHoleR, safetyCoverR)

        // Layer 1: Black canvas, subtle ambient glow, and coral lock-in ripple — clipped cleanly by the ring portal
        portalHole.reset()
        if (holeR > 0.5f) {
            portalHole.addOval(Rect(ringCenter, holeR))
        }

        clipPath(portalHole, ClipOp.Difference) {
            drawRect(Color.Black)

            // Soft coral ambient halo behind the formed logo (no GPU blur cost)
            val glowAlpha = revealP * (1f - zoomP * 0.9f).coerceIn(0f, 1f) * 0.19f
            if (glowAlpha > 0.004f) {
                val haloR = min(w, h) * 0.36f * (1f + 0.12f * beatPulse)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(LoopinCoral.copy(alpha = glowAlpha), Color.Transparent),
                        center = ringCenter,
                        radius = haloR,
                    ),
                    radius = haloR,
                    center = ringCenter,
                )
            }

            // Tactile coral ripple radiating from the loop center on lock-in beat
            val rippleP = (t - BEAT_MS) / RIPPLE_MS
            if (rippleP in 0f..1f) {
                val rippleEased = outCubic(rippleP)
                val rippleAlpha = 0.44f * (1f - rippleP) * (1f - zoomP)
                if (rippleAlpha > 0.005f) {
                    drawCircle(
                        color = LoopinCoral.copy(alpha = rippleAlpha),
                        radius = innerHoleR * (1.7f + 3.2f * rippleEased),
                        center = ringCenter,
                        style = Stroke(width = (2.2f - 1.4f * rippleP).dp.toPx()),
                    )
                }
            }
        }

        // Layer 2: Sweeping diagonal ribbons + exact loopin.svg emblem (zooming centered on the ring hole)
        val emblemExitAlpha = (1f - phase(t, ZOOM_END - 130f, ZOOM_END)).coerceIn(0f, 1f)
        if (emblemExitAlpha <= 0.004f) return@Canvas

        withTransform({
            scale(scaleX = emblemScale, scaleY = emblemScale, pivot = ringCenter)
        }) {
            val ribbonAlpha = (1f - revealP) * emblemExitAlpha
            if (ribbonAlpha > 0.008f && headP > 0.004f) {
                // Upper diagonal ribbon -> upper ring
                val topLen = topMeasure.length
                val topEnd = topLen * headP
                val topStart = (topLen * cachedGeom[2] * tailP).coerceAtMost(topEnd)
                if (topEnd > topStart + 0.5f) {
                    topSegment.reset()
                    topMeasure.getSegment(topStart, topEnd, topSegment, true)
                    drawPath(
                        path = topSegment,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                LoopinDeepFold.copy(alpha = ribbonAlpha),
                                LoopinCoral.copy(alpha = ribbonAlpha),
                            ),
                            start = Offset(w, 0f),
                            end = Offset(originX, originY + logoHeight * 0.65f),
                        ),
                        style = Stroke(
                            width = strokeW,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }

                // Curved connecting shoulder
                val archLen = archMeasure.length
                val archEnd = archLen * archP
                if (archEnd > 0.5f) {
                    archSegment.reset()
                    archMeasure.getSegment(0f, archEnd, archSegment, true)
                    drawPath(
                        path = archSegment,
                        color = LoopinCoral.copy(alpha = ribbonAlpha),
                        style = Stroke(
                            width = strokeW,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }

                // Lower diagonal ribbon -> horizontal foot
                val bottomLen = bottomMeasure.length
                val bottomEnd = bottomLen * headP
                val bottomStart = (bottomLen * cachedGeom[3] * tailP).coerceAtMost(bottomEnd)
                if (bottomEnd > bottomStart + 0.5f) {
                    bottomSegment.reset()
                    bottomMeasure.getSegment(bottomStart, bottomEnd, bottomSegment, true)
                    drawPath(
                        path = bottomSegment,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                LoopinCoral.copy(alpha = ribbonAlpha),
                                LoopinSoftPink.copy(alpha = ribbonAlpha),
                            ),
                            start = Offset(0f, h),
                            end = Offset(originX + logoWidth, originY + logoHeight),
                        ),
                        style = Stroke(
                            width = strokeW,
                            cap = StrokeCap.Butt,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }

            // Exact loopin.svg emblem with fold shadow and coral-pink gradient
            val vectorAlpha = revealP * emblemExitAlpha
            if (vectorAlpha > 0.005f) {
                withTransform({
                    translate(left = originX, top = originY)
                    scale(scaleX = s, scaleY = s, pivot = Offset.Zero)
                }) {
                    drawPath(path = foldPath, brush = foldBrush, alpha = vectorAlpha)
                    drawPath(path = mainPath, brush = mainBrush, alpha = vectorAlpha)
                }
            }
        }
    }
}

private fun phase(t: Float, start: Float, end: Float): Float =
    ((t - start) / (end - start)).coerceIn(0f, 1f)

private fun pulse(dt: Float): Float =
    if (dt in 0f..PULSE_MS) sin(PI.toFloat() * dt / PULSE_MS) else 0f

private fun outCubic(x: Float): Float = 1f - (1f - x).pow(3)

private fun outQuart(x: Float): Float = 1f - (1f - x).pow(4)

private fun inCubic(x: Float): Float = x * x * x

private fun smoothStep(x: Float): Float = x * x * (3f - 2f * x)

private fun outBackSoft(x: Float): Float {
    val c1 = 1.15f
    val c3 = c1 + 1f
    return 1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
}
