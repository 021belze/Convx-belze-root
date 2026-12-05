package com.convx.music.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueScrollVisibilityTest {

    @Test
    fun initiallyVisibleWhenOpenedInMiddleOfQueue() {
        val result = resolveQueueControlsVisible(
            currentlyVisible = true,
            canScrollForward = true,
            canScrollBackward = true,
            firstVisibleItemIndex = 6,
            firstVisibleItemScrollOffset = 40,
            userScrollDeltaY = 0f,
        )
        assertTrue(result)
    }

    @Test
    fun hidesImmediatelyWhenUserScrollsDown() {
        val result = resolveQueueControlsVisible(
            currentlyVisible = true,
            canScrollForward = true,
            canScrollBackward = false,
            firstVisibleItemIndex = 1,
            firstVisibleItemScrollOffset = 20,
            userScrollDeltaY = -18f,
        )
        assertFalse(result)
    }

    @Test
    fun staysHiddenWhenUserScrollsUpInMiddleBeforeReachingTop() {
        val result = resolveQueueControlsVisible(
            currentlyVisible = false,
            canScrollForward = true,
            canScrollBackward = true,
            firstVisibleItemIndex = 2,
            firstVisibleItemScrollOffset = 80,
            userScrollDeltaY = 24f,
        )
        assertFalse(result)
    }

    @Test
    fun reappearsOnceScrollReachesAbsoluteTop() {
        val result = resolveQueueControlsVisible(
            currentlyVisible = false,
            canScrollForward = true,
            canScrollBackward = false,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 0,
            userScrollDeltaY = 12f,
        )
        assertTrue(result)
    }

    @Test
    fun remainsHiddenWhenAtIndexZeroWithNonZeroOffset() {
        val result = resolveQueueControlsVisible(
            currentlyVisible = false,
            canScrollForward = true,
            canScrollBackward = true,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 15,
            userScrollDeltaY = 8f,
        )
        assertFalse(result)
    }

    @Test
    fun alwaysVisibleForShortNonScrollableQueue() {
        val result = resolveQueueControlsVisible(
            currentlyVisible = false,
            canScrollForward = false,
            canScrollBackward = false,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 12,
            userScrollDeltaY = -30f,
        )
        assertTrue(result)
    }
}
