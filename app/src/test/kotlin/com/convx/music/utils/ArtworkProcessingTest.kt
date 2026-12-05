package com.convx.music.utils

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkProcessingTest {

    @Test
    fun `overlapping requests for identical key coalesce to single computation`() = runBlocking {
        val cache = AtomicReference<String?>(null)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var computations = 0

        val results = coroutineScope {
            val requests = List(12) {
                async {
                    ArtworkProcessing.cached("shared", cache::get) {
                        computations++
                        started.complete(Unit)
                        finish.await()
                        "pixels".also(cache::set)
                    }
                }
            }
            started.await()
            yield()
            finish.complete(Unit)
            requests.awaitAll()
        }

        assertEquals(1, computations)
        assertEquals(List(12) { "pixels" }, results)
    }

    @Test
    fun `cancelling an in-flight computation releases stripe mutex cleanly and allows retry`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val first = launch {
            ArtworkProcessing.cached<String>("cancelled", { null }) {
                started.complete(Unit)
                CompletableDeferred<Unit>().await()
                "unreachable"
            }
        }
        started.await()
        first.cancelAndJoin()

        assertEquals("retry", ArtworkProcessing.cached("cancelled", { null }) { "retry" })
    }

    @Test
    fun `null computation result does not poison subsequent retries`() = runBlocking {
        assertNull(ArtworkProcessing.cached<String>("missing", { null }) { null })
        assertEquals("loaded", ArtworkProcessing.cached("missing", { null }) { "loaded" })
    }

    @Test
    fun `dispatcher limits parallel workers to at most 2`() = runBlocking {
        val active = AtomicInteger(0)
        val maxSeen = AtomicInteger(0)

        coroutineScope {
            val jobs = List(12) { idx ->
                async {
                    withContext(ArtworkProcessing.dispatcher) {
                        val current = active.incrementAndGet()
                        maxSeen.accumulateAndGet(current, ::maxOf)
                        try {
                            Thread.sleep(25)
                            idx
                        } finally {
                            active.decrementAndGet()
                        }
                    }
                }
            }
            val completed = jobs.awaitAll()
            assertEquals((0 until 12).toList(), completed)
        }

        assertTrue("Expected max concurrent workers <= 2, got ${maxSeen.get()}", maxSeen.get() <= 2)
    }
}
