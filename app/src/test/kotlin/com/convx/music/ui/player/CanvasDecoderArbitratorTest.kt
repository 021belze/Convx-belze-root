package com.convx.music.ui.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CanvasDecoderArbitratorTest {

    @Before
    fun setUp() {
        CanvasDecoderArbitrator.resetForTest()
    }

    @After
    fun tearDown() {
        CanvasDecoderArbitrator.resetForTest()
    }

    @Test
    fun priorityPreemptionFollowsPlayerOverForegroundOverHomeBackground() {
        val homeId = CanvasDecoderArbitrator.nextOwnerId()
        val albumId = CanvasDecoderArbitrator.nextOwnerId()
        val playerId = CanvasDecoderArbitrator.nextOwnerId()

        CanvasDecoderArbitrator.acquire(homeId, CanvasDecoderPriority.HOME_BACKGROUND)
        assertEquals(homeId, CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.acquire(albumId, CanvasDecoderPriority.FOREGROUND_SCREEN)
        assertEquals(albumId, CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.acquire(playerId, CanvasDecoderPriority.PLAYER)
        assertEquals(playerId, CanvasDecoderArbitrator.activeOwnerId.value)

        // Releasing PLAYER hands decoder back to FOREGROUND_SCREEN, not HOME_BACKGROUND.
        CanvasDecoderArbitrator.release(playerId)
        assertEquals(albumId, CanvasDecoderArbitrator.activeOwnerId.value)

        // Releasing FOREGROUND_SCREEN hands decoder back to HOME_BACKGROUND.
        CanvasDecoderArbitrator.release(albumId)
        assertEquals(homeId, CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.release(homeId)
        assertNull(CanvasDecoderArbitrator.activeOwnerId.value)
    }

    @Test
    fun equalPriorityTieBreaksToNewestAcquireAndSameOwnerReacquireIsIdempotent() {
        val first = CanvasDecoderArbitrator.nextOwnerId()
        val second = CanvasDecoderArbitrator.nextOwnerId()

        CanvasDecoderArbitrator.acquire(first, CanvasDecoderPriority.FOREGROUND_SCREEN)
        assertEquals(first, CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.acquire(second, CanvasDecoderPriority.FOREGROUND_SCREEN)
        assertEquals(second, CanvasDecoderArbitrator.activeOwnerId.value)

        // Re-acquiring the already-registered first owner with the same priority must NOT steal
        // back the lease on recomposition.
        CanvasDecoderArbitrator.acquire(first, CanvasDecoderPriority.FOREGROUND_SCREEN)
        assertEquals(second, CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.release(second)
        assertEquals(first, CanvasDecoderArbitrator.activeOwnerId.value)
    }

    @Test
    fun releaseIsIdempotentForUnknownOrAlreadyReleasedOwners() {
        val owner = CanvasDecoderArbitrator.nextOwnerId()
        CanvasDecoderArbitrator.release(999_999L)
        assertNull(CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.acquire(owner, CanvasDecoderPriority.PLAYER)
        assertEquals(owner, CanvasDecoderArbitrator.activeOwnerId.value)

        CanvasDecoderArbitrator.release(owner)
        CanvasDecoderArbitrator.release(owner)
        assertNull(CanvasDecoderArbitrator.activeOwnerId.value)
    }
}
