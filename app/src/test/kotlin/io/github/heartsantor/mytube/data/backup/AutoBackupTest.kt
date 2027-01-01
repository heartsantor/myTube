package io.github.heartsantor.mytube.data.backup

import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoBackupTest {
    private val now = TimeUnit.DAYS.toMillis(20_000)
    private fun days(count: Int) = TimeUnit.DAYS.toMillis(count.toLong())

    @Test
    fun `the next backup follows the last one`() {
        assertEquals(days(7), untilBackup(now, 7, now))
        assertEquals(days(4), untilBackup(now - days(3), 7, now))
        assertEquals("it is overdue", 0, untilBackup(now - days(3), 1, now))
        assertEquals("the folder does not tell when", 0, untilBackup(null, 30, now))
        assertEquals("the clock was wrong", days(1), untilBackup(now + days(400), 1, now))
    }
}
