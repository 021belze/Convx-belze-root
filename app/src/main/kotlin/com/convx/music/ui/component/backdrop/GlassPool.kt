/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component.backdrop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import android.os.Build
import com.convx.music.ui.component.backdrop.internal.MultiRefractionMaxShapes
import com.convx.music.ui.component.backdrop.internal.MultiRefractionShaderString
import com.convx.music.ui.component.backdrop.internal.RuntimeShaderEffect
import com.convx.music.ui.component.backdrop.internal.chain
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import com.convx.music.ui.component.backdrop.backdrops.LayerBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop

/** Fraction of screen size the shared blur is computed at; the blur hides the upscale. */
// Lowered from 0.5 after scrolling profiles showed fewer janky frames.
// Recheck lens edge sharpness if changing it.
const val GlassPoolScale = 0.5f

/**
 * Requests refraction from the shared pool instead of chaining a per-surface lens. The pool
 * applies it for every sampler in one pass; this surface's own layer then carries no effect.
 */
fun BackdropEffectScope.poolLens(refractionHeight: Float, refractionAmount: Float, depthEffect: Boolean) {
    if (refractionHeight <= 0f || refractionAmount <= 0f) return
    poolLens = PoolLens(refractionHeight, refractionAmount, depthEffect)
}

/** Kept around every sampler's rect in the pool capture: covers the blur's reach and press stretch. */
private const val CoverageMarginDp = 32f

@Composable
fun rememberGlassPool(): LayerBackdrop = rememberLayerBackdrop()

/**
 * Records [source] into [pooled], with [effects] applied, at [scale] of screen size.
 * Draws nothing itself: put it on a full-screen Box that sits above the content whose
 * blur it is, and it just keeps [pooled] current.
 */
fun Modifier.glassPool(
    source: Backdrop,
    pooled: LayerBackdrop,
    effects: BackdropEffectScope.() -> Unit,
    scale: Float,
    coverageMarginDp: Float = CoverageMarginDp,
): Modifier = this then GlassPoolElement(
    source,
    pooled,
    effects,
    scale.coerceIn(0.05f, 1f),
    coverageMarginDp.coerceIn(CoverageMarginDp, 128f),
)

private class GlassPoolElement(
    val source: Backdrop,
    val pooled: LayerBackdrop,
    val effects: BackdropEffectScope.() -> Unit,
    val scale: Float,
    val coverageMarginDp: Float,
) : ModifierNodeElement<GlassPoolNode>() {

    override fun create(): GlassPoolNode = GlassPoolNode(source, pooled, effects, scale, coverageMarginDp)

    override fun update(node: GlassPoolNode) {
        node.update(source, pooled, effects, scale, coverageMarginDp)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassPool"
        properties["scale"] = scale
        properties["coverageMarginDp"] = coverageMarginDp
    }

    override fun equals(other: Any?): Boolean =
        other is GlassPoolElement && source == other.source && pooled == other.pooled &&
            effects == other.effects && scale == other.scale &&
            coverageMarginDp == other.coverageMarginDp

    override fun hashCode(): Int {
        var result = source.hashCode()
        result = 31 * result + pooled.hashCode()
        result = 31 * result + effects.hashCode()
        result = 31 * result + scale.hashCode()
        result = 31 * result + coverageMarginDp.hashCode()
        return result
    }
}

private class GlassPoolNode(
    var source: Backdrop,
    var pooled: LayerBackdrop,
    var effects: BackdropEffectScope.() -> Unit,
    var scale: Float,
    var coverageMarginDp: Float,
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

    private val effectScope = object : BackdropEffectScopeImpl() {
        override val shape get() = androidx.compose.ui.graphics.RectangleShape
    }

    /** Holds the capture; the render effect lives here so it runs once, on the flatten below. */
    private var captureLayer: GraphicsLayer? = null

    private var coordinates: LayoutCoordinates? = null
    private var recordedSize: IntSize = IntSize.Zero
    private var recordedSourceVersion: Int? = null
    private var recordedScale = Float.NaN
    private var captureDirty = true

    /**
     * Area (pool-local px, unscaled) the samplers actually read, grown on demand through
     * [LayerBackdrop.coverageRequest] and never shrunk. The capture keeps its full-screen
     * size and coordinate space -- only its replay is clipped to this, so Skia quick-rejects
     * every op outside the bar region instead of re-rendering the whole screen. That full
     * second render (every op, just at a third of the pixels) was the dominant RenderThread
     * cost of glass: scale cuts GPU fill, not op submission.
     */
    private var region = Rect.Zero
    private var effectsReady = false

    /** Saturation + blur, before the samplers' refraction is chained on. */
    private var baseEffect: androidx.compose.ui.graphics.RenderEffect? = null

    private class LensTarget(val rect: Rect, val lens: PoolLens?, val radii: FloatArray?, val outline: Outline)

    /**
     * Every pooled sampler: its refraction, applied here in ONE pass instead of each sampler
     * promoting its own layer and running its own lens (two render passes per surface, four
     * surfaces on the bar), and its outline, which the flatten masks the glass to (see
     * [recordFlatten]). Keyed by the sampler's effect scope; rects are the exact regions the
     * samplers draw from, so refraction and silhouette land where each one shows them.
     */
    private val lensTargets = LinkedHashMap<Any, LensTarget>()

    private val lensRequest: (Any, Rect, PoolLens?, FloatArray?, Outline?) -> Unit = { key, rect, lens, radii, outline ->
        if (outline == null || rect.isEmpty) {
            if (lensTargets.remove(key) != null) {
                shrinkRegionIfPossible()
                applyLens()
            }
        } else {
            val old = lensTargets[key]
            val lensChanged = old == null || old.rect != rect || old.lens != lens ||
                !(old.radii contentEquals radii)
            if (lensChanged) {
                lensTargets[key] = LensTarget(rect, lens, radii, outline)
                applyLens()
            }
        }
    }

    /** Recomputes [region] from active samplers so leaving a top-bar screen shrinks the blur target back to just the bottom bar. */
    private fun shrinkRegionIfPossible() {
        if (!isAttached || !effectsReady || lensTargets.isEmpty()) return
        val bounds = coordinates?.takeIf { it.isAttached }?.size ?: return
        val margin = requireDensity().run { coverageMarginDp.dp.toPx() }
        val boundsRect = Rect(0f, 0f, bounds.width.toFloat(), bounds.height.toFloat())
        var union = Rect.Zero
        for (target in lensTargets.values) {
            val want = target.rect.inflate(margin).intersect(boundsRect)
            if (want.isEmpty) continue
            union = if (union.isEmpty) want else Rect(
                minOf(union.left, want.left), minOf(union.top, want.top),
                maxOf(union.right, want.right), maxOf(union.bottom, want.bottom),
            )
        }
        if (!union.isEmpty && union != region &&
            (union.width * union.height) < (region.width * region.height * 0.85f)
        ) {
            region = union
            record()
            pooled.geometryChanged()
        }
    }

    /**
     * Sets the capture's effect: the base chain plus the multi-shape refraction. A RenderNode
     * property, so a call from a sampler's own draw still lands in this frame.
     */
    private fun applyLens() {
        val capture = captureLayer ?: return
        val scale = recordedScale
        if (lensTargets.values.none { it.lens != null } || scale.isNaN() ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        ) {
            capture.renderEffect = baseEffect
            return
        }
        val origin = region
        val max = MultiRefractionMaxShapes
        val rects = FloatArray(max * 4)
        val radii = FloatArray(max * 4)
        val lens = FloatArray(max * 4)
        var n = 0
        for (t in lensTargets.values) {
            if (n == max) break
            if (t.lens == null || t.radii == null) continue
            val o = n * 4
            // In capture pixels: the capture starts at the region's corner.
            rects[o] = (t.rect.left - origin.left) * scale
            rects[o + 1] = (t.rect.top - origin.top) * scale
            rects[o + 2] = (t.rect.right - origin.left) * scale
            rects[o + 3] = (t.rect.bottom - origin.top) * scale
            for (c in 0 until 4) radii[o + c] = t.radii[c] * scale
            lens[o] = t.lens.refractionHeight * scale
            lens[o + 1] = -t.lens.refractionAmount * scale
            lens[o + 2] = if (t.lens.depthEffect) 1f else 0f
            n++
        }
        val shader = effectScope.obtainRuntimeShader("MultiRefraction", MultiRefractionShaderString)
        shader.setFloatUniform("rects", rects)
        shader.setFloatUniform("radii", radii)
        shader.setFloatUniform("lens", lens)
        shader.setIntUniform("count", n)
        capture.renderEffect = baseEffect.chain(RuntimeShaderEffect(shader, "content"))
    }

    private val coverage: (Rect) -> Unit = coverage@{ rect ->
        if (!effectsReady || rect.isEmpty) return@coverage
        val margin = requireDensity().run { coverageMarginDp.dp.toPx() }
        // Off-screen sampler rects (hidden tab row, morph overshoot) grew the region to ~1.4x
        // the screen width; the capture there is empty anyway, so clip to the pool's bounds.
        val bounds = coordinates?.size ?: return@coverage
        val want = rect.inflate(margin)
            .intersect(Rect(0f, 0f, bounds.width.toFloat(), bounds.height.toFloat()))
        if (want.isEmpty) return@coverage
        val r = region
        if (!r.isEmpty && r.left <= want.left && r.top <= want.top &&
            r.right >= want.right && r.bottom >= want.bottom
        ) return@coverage
        region = if (r.isEmpty) want else Rect(
            minOf(r.left, want.left), minOf(r.top, want.top),
            maxOf(r.right, want.right), maxOf(r.bottom, want.bottom),
        )
        // The layers now start at the new region's corner: the sampler asking reads the new
        // origin right after this call; the rest re-record on the version bump next frame.
        record()
        applyLens()
        pooled.geometryChanged()
    }

    private var observedSource: LayerBackdrop? = null
    private val sourceGeometryListener: () -> Unit = {
        captureDirty = true
        if (isAttached) invalidateDraw()
    }

    private fun syncSourceListener() {
        val next = source as? LayerBackdrop
        if (observedSource !== next) {
            observedSource?.geometryListeners?.remove(sourceGeometryListener)
            observedSource = next
        }
        if (isAttached) {
            observedSource?.geometryListeners?.add(sourceGeometryListener)
        }
    }

    fun update(
        source: Backdrop,
        pooled: LayerBackdrop,
        effects: BackdropEffectScope.() -> Unit,
        scale: Float,
        coverageMarginDp: Float,
    ) {
        if (this.pooled !== pooled) {
            if (this.pooled.coverageRequest === coverage) this.pooled.coverageRequest = null
            if (this.pooled.lensRequest === lensRequest) this.pooled.lensRequest = null
            this.pooled.layerCoordinates = null
            lensTargets.clear()
            region = Rect.Zero
            this.pooled.sourceOrigin = Offset.Zero
        }
        val marginChanged = this.coverageMarginDp != coverageMarginDp
        val changed = this.source != source || this.pooled !== pooled ||
            this.effects !== effects || this.scale != scale || marginChanged
        if (changed) {
            captureDirty = true
        }
        this.source = source
        this.pooled = pooled
        this.effects = effects
        this.scale = scale
        this.coverageMarginDp = coverageMarginDp
        syncSourceListener()
        if (marginChanged) {
            recomputeRegionForNewMargin()
        }
        if (changed && isAttached) {
            invalidateDraw()
        }
    }

    private fun recomputeRegionForNewMargin() {
        if (!isAttached || lensTargets.isEmpty()) return
        val bounds = coordinates?.takeIf { it.isAttached }?.size ?: return
        val margin = requireDensity().run { coverageMarginDp.dp.toPx() }
        val boundsRect = Rect(0f, 0f, bounds.width.toFloat(), bounds.height.toFloat())
        var union = Rect.Zero
        for (target in lensTargets.values) {
            val want = target.rect.inflate(margin).intersect(boundsRect)
            if (want.isEmpty) continue
            union = if (union.isEmpty) want else Rect(
                minOf(union.left, want.left), minOf(union.top, want.top),
                maxOf(union.right, want.right), maxOf(union.bottom, want.bottom),
            )
        }
        if (!union.isEmpty) {
            region = union
        }
    }

    override fun ContentDrawScope.draw() {
        // Nothing of this node is visible; it exists to keep [pooled] current.
        val capture = captureLayer ?: return
        val coordinates = coordinates ?: return
        if (size.width <= 0f || size.height <= 0f) return

        val recordSize = IntSize(
            (size.width * scale).toInt().coerceAtLeast(1),
            (size.height * scale).toInt().coerceAtLeast(1),
        )
        if (recordedSize != IntSize.Zero && recordSize != recordedSize) {
            region = Rect.Zero
            lensTargets.clear()
            pooled.sourceOrigin = Offset.Zero
        }
        // RenderNode references keep source content live; re-record only when its geometry changes.
        val sourceGeometry = (source as? LayerBackdrop)?.geometryVersion
        val sourceChanged = sourceGeometry == null || sourceGeometry != recordedSourceVersion
        if (!captureDirty && !sourceChanged && recordSize == recordedSize &&
            scale == recordedScale && pooled.hasRecording
        ) {
            return
        }

        effectScope.update(this, scale)
        effectScope.apply(effects)
        baseEffect = effectScope.renderEffect
        capture.colorFilter = effectScope.compositeColorFilter
        effectsReady = true

        recordedSize = recordSize
        recordedScale = scale
        applyLens()
        record()
        pooled.sourceScale = scale
        pooled.layerCoordinates = coordinates
        pooled.coverageRequest = coverage
        pooled.lensRequest = lensRequest
        pooled.contentRecorded()
        pooled.geometryChanged()

        val sourceLayer = source as? LayerBackdrop
        val sourceReady = sourceLayer == null ||
            (sourceLayer.layerCoordinates?.isAttached == true && sourceLayer.hasRecording)

        recordedSourceVersion = sourceGeometry
        captureDirty = !sourceReady
    }

    /**
     * Pool layers are sized to [region], not the screen: on a tiled GPU every pass loads and
     * stores its whole render target, so full-screen capture + flatten targets cost the
     * screen's pixels per pass even though only the bar region was ever drawn into them.
     */
    private fun regionSize(): IntSize {
        val clip = region
        if (clip.isEmpty || recordedScale.isNaN()) return IntSize(1, 1)
        return IntSize(
            ceil(clip.width * recordedScale).toInt().coerceAtLeast(1),
            ceil(clip.height * recordedScale).toInt().coerceAtLeast(1),
        )
    }

    private fun record() {
        if (!isAttached) return
        val capture = captureLayer ?: return
        val coordinates = coordinates?.takeIf { it.isAttached } ?: return
        val scale = recordedScale
        val clip = region
        capture.record(requireDensity(), requireLayoutDirection(), regionSize()) {
            // Nothing sampled yet: record nothing rather than the whole screen.
            if (clip.isEmpty) return@record
            scale(scale, scale, Offset.Zero) {
                translate(-clip.left, -clip.top) {
                    with(source) {
                        drawBackdrop(
                            density = effectScope,
                            coordinates = coordinates,
                            layerBlock = null,
                        )
                    }
                }
            }
        }
        pooled.sourceOrigin = if (clip.isEmpty) Offset.Zero else clip.topLeft
        recordFlatten()
    }

    /** Draws the blur + multi-refraction pass once into a shared offscreen texture; each sampler clips itself with native Outline.Rounded. */
    private fun recordFlatten() {
        if (!isAttached) return
        val capture = captureLayer ?: return
        if (recordedScale.isNaN()) return
        val clip = region
        capture.blendMode = BlendMode.SrcOver
        pooled.graphicsLayer.compositingStrategy =
            androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        pooled.graphicsLayer.record(requireDensity(), requireLayoutDirection(), regionSize()) {
            if (clip.isEmpty) return@record
            drawLayer(capture)
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            val changed = this.coordinates != coordinates
            this.coordinates = coordinates
            if (changed) {
                captureDirty = true
                if (isAttached) invalidateDraw()
            }
        }
    }

    override fun onAttach() {
        captureLayer = requireGraphicsContext().createGraphicsLayer()
        captureDirty = true
        syncSourceListener()
    }

    override fun onDetach() {
        observedSource?.geometryListeners?.remove(sourceGeometryListener)
        observedSource = null
        captureLayer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        captureLayer = null
        if (pooled.coverageRequest === coverage) pooled.coverageRequest = null
        if (pooled.lensRequest === lensRequest) pooled.lensRequest = null
        pooled.layerCoordinates = null
        lensTargets.clear()
        baseEffect = null
        region = Rect.Zero
        pooled.sourceOrigin = Offset.Zero
        effectsReady = false
        coordinates = null
        recordedSize = IntSize.Zero
        recordedScale = Float.NaN
        recordedSourceVersion = null
        captureDirty = true
        effectScope.reset()
    }
}
