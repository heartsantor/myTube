package io.github.heartsantor.mytube.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private var now = 1_000L
    private var after: Int? = 5
    private var secure = true
    private fun lock() = AppLock({ after }, { secure }) { now }

    private fun AppLock.away(minutes: Int) {
        left()
        now += minutes * 60_000L
        returned()
    }

    @Test
    fun `asks at the start and after a while away`() {
        val lock = lock()
        assertTrue(lock.isLocked)
        lock.unlock()
        lock.away(4)
        assertFalse(lock.isLocked)
        lock.away(5)
        assertTrue(lock.isLocked)
        lock.away(0)
        assertTrue("the page for the fingerprint is another app too", lock.isLocked)
    }

    @Test
    fun `can ask every time`() {
        after = 0
        val lock = lock().apply { unlock() }
        lock.returned()
        assertFalse("nobody was away", lock.isLocked)
        lock.away(0)
        assertTrue(lock.isLocked)
        lock.left()
        lock.unlock()
        lock.returned()
        assertFalse("that was the page for the PIN", lock.isLocked)
    }

    @Test
    fun `never locks when it is off or nobody could unlock it`() {
        after = null
        assertFalse(lock().apply { away(600) }.isLocked)
        after = 0
        secure = false
        assertFalse(lock().apply { away(600) }.isLocked)
    }
}
