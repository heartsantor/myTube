package io.github.heartsantor.mytube.ui.player

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelFrameTest {
    private var closed = 0
    private val pull = SheetPull { closed++ }.apply { height = 1000 }

    private object Frames : MonotonicFrameClock {
        private var nanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            nanos += 16_000_000
            return onFrame(nanos)
        }
    }

    private fun release(distance: Float, velocity: Float) = runBlocking {
        pull.move(distance)
        withContext(Frames) { pull.release(velocity) }
    }

    @Test
    fun `a panel that is pulled far or fast enough closes`() {
        release(distance = 300f, velocity = 0f)
        assertEquals(1, closed)
        pull.reset()
        release(distance = 20f, velocity = 2000f)
        assertEquals(2, closed)
    }

    @Test
    fun `a short pull or a flick back up keeps it open`() {
        release(distance = 100f, velocity = 0f)
        assertEquals(0f, pull.offset)
        release(distance = 600f, velocity = -2000f)
        assertEquals(0f, pull.offset)
        assertEquals(0, closed)
    }
}
