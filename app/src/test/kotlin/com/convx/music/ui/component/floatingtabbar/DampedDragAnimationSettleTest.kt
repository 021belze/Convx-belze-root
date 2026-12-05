package com.convx.music.ui.component.floatingtabbar

import androidx.compose.runtime.MonotonicFrameClock
import com.convx.music.ui.component.backdrop.catalog.utils.DampedDragAnimation
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.resume

class DampedDragAnimationSettleTest {

    private class SteppedFrameClock : MonotonicFrameClock {
        var frameTimeNanos = 0L
            private set
        private val waiters = ArrayList<(Long) -> Unit>()

        val hasWaiters: Boolean get() = waiters.isNotEmpty()

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine<R> { cont ->
                waiters.add { t ->
                    if (cont.isActive) cont.resume(onFrame(t))
                }
            }

        fun stepFrame(deltaNanos: Long = 16_000_000L) {
            frameTimeNanos += deltaNanos
            val batch = waiters.toList()
            waiters.clear()
            for (callback in batch) {
                callback(frameTimeNanos)
            }
        }
    }

    private suspend fun pump() {
        repeat(5) { yield() }
    }

    @Test
    fun `settleToValue deflates monotonically without re-pressing`() = runBlocking {
        val clock = SteppedFrameClock()
        val animScope = CoroutineScope(SupervisorJob() + coroutineContext[kotlinx.coroutines.CoroutineDispatcher]!! + clock)
        try {
            val anim = DampedDragAnimation(
                animationScope = animScope,
                initialValue = 0f,
                valueRange = 0f..2f,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                velocityDampingRatio = 1f,
                onDragStarted = {},
                onDragStopped = {},
                onDrag = { _, _ -> },
            )

            // 1. Press and let the pill inflate fully.
            anim.press()
            pump()
            repeat(60) {
                if (clock.hasWaiters) {
                    clock.stepFrame()
                    pump()
                }
            }
            assertEquals(1f, anim.pressProgress, 0.01f)
            assertTrue("grown toward pressedScale", anim.scaleX > 1.35f)

            // 2. Drag past midpoint toward tab 1.
            anim.updateValue(0.72f)
            pump()

            // 3. Finger lifted: settleToValue(1f) must deflate monotonically on every frame (no double-press).
            val settleStartNs = clock.frameTimeNanos
            anim.settleToValue(1f)
            pump()

            var prevPress = anim.pressProgress
            var frames = 0
            while (clock.hasWaiters && frames < 80) {
                clock.stepFrame()
                pump()
                frames++
                assertTrue(
                    "pressProgress must never re-inflate during settle (prev=$prevPress, now=${anim.pressProgress})",
                    anim.pressProgress <= prevPress + 1e-4f,
                )
                prevPress = anim.pressProgress
            }

            val elapsedMs = (clock.frameTimeNanos - settleStartNs) / 1_000_000L
            assertEquals("landed on target tab", 1f, anim.value, 0.002f)
            assertEquals("pressProgress fully deflated", 0f, anim.pressProgress, 0.002f)
            assertEquals("scaleX settled back to 1f", 1f, anim.scaleX, 0.002f)
            assertTrue("settled briskly (elapsed=${elapsedMs}ms)", elapsedMs in 16..450)
        } finally {
            animScope.cancel()
        }
    }
}
