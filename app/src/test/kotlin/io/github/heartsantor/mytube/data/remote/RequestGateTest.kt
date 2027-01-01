package io.github.heartsantor.mytube.data.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class RequestGateTest {
    private val minute = 60_000L
    private var now = 1_000_000_000L
    private val gate = RequestGate { now }

    @Test
    fun `background lets go first what somebody waits for`() = runBlocking {
        val order = CopyOnWriteArrayList<String>()
        val opened = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val video = launch {
            gate.now {
                opened.complete(Unit)
                answer.await()
                order += "video"
            }
        }
        opened.await()
        val check = launch { gate.later { order += "check" } }
        // Another one that somebody waits for does not have to queue.
        gate.now { order += "comments" }
        delay(50)
        answer.complete(Unit)
        listOf(video, check).forEach { it.join() }
        assertEquals(listOf("comments", "video", "check"), order.toList())
    }

    @Test
    fun `background uses few connections`() = runBlocking {
        val running = AtomicInteger()
        val most = List(20) {
            async {
                gate.later { running.incrementAndGet().also { delay(5) }.also { running.decrementAndGet() } }
            }
        }.awaitAll().max()
        assertTrue("$most at once", most in 1..4)
    }

    @Test
    fun `background rests for half an hour when YouTube is refusing`() = runBlocking {
        gate.rest()
        now += 30 * minute - 1
        assertTrue(runCatching { gate.later { "asked" } }.exceptionOrNull() is ReCaptchaException)
        assertEquals("asked", gate.now { "asked" })
        now += 1
        assertEquals("asked", gate.later { "asked" })
    }

    @Test
    fun `a failure does not keep the background waiting`() = runBlocking {
        runCatching { gate.now { error("no connection") } }
        repeat(5) { runCatching { gate.later { error("no connection") } } }
        assertEquals("asked", gate.later { "asked" })
    }

    @Test
    fun `twenty in an hour`() {
        val limit = HourlyLimit(20) { now }
        repeat(20) {
            assertTrue(limit.tryStart())
            now += 2 * minute
        }
        assertFalse(limit.tryStart())
        // An hour after the first one there is room again, but not for two.
        now += 20 * minute
        assertTrue(limit.tryStart())
        assertFalse(limit.tryStart())
    }
}
