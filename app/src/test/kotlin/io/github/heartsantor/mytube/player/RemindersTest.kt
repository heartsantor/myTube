package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.data.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersTest {
    private val reminders = Reminders()
    private var now = 1_000_000_000L
    private var minuteOfDay = 12 * 60

    private fun watch(minutes: Int, settings: Settings, video: String? = null): Reminder? {
        var reminder: Reminder? = null
        repeat(minutes * 4) {
            now += 15_000
            reminder = reminders.tick(now, minuteOfDay, settings, video)
            if (reminder != null) return reminder
        }
        return reminder
    }

    private val breaks = Settings(breakEveryMin = 30)
    private val bedtime = Settings(bedtimeStartMin = 23 * 60, bedtimeEndMin = 6 * 60)

    @Test
    fun `nothing is due unless it was asked for`() {
        minuteOfDay = 2 * 60
        assertNull(watch(600, Settings()))
        assertNull(watch(600, Settings(breakEveryMin = 0)))
    }

    @Test
    fun `a break is due after the time really watched`() {
        assertNull(watch(20, breaks))
        // Ten minutes of pause do not count, but they are no break either.
        now += 10 * 60_000
        assertNull(watch(8, breaks))
        assertEquals(Reminder.TakeBreak(30), watch(3, breaks))
    }

    @Test
    fun `a long pause was a break`() {
        assertNull(watch(20, breaks))
        now += 31 * 60_000
        assertNull(watch(29, breaks))
        assertEquals(Reminder.TakeBreak(30), watch(2, breaks))
    }

    @Test
    fun `a break can be put off or be taken`() {
        val first = watch(31, breaks)!!
        reminders.dismiss(first, snooze = true, nowMs = now)
        assertNull(watch(14, breaks))
        val second = watch(2, breaks)!!
        assertEquals(Reminder.TakeBreak(45), second)
        reminders.dismiss(second, snooze = false, nowMs = now)
        assertNull(watch(29, breaks))
        assertEquals(Reminder.TakeBreak(30), watch(2, breaks))
    }

    @Test
    fun `bedtime comes once a night unless it was put off`() {
        assertNull(watch(5, bedtime))
        minuteOfDay = 23 * 60
        assertEquals(Reminder.Bedtime, watch(1, bedtime))
        reminders.dismiss(Reminder.Bedtime, snooze = true, nowMs = now)
        assertNull(watch(14, bedtime))
        assertEquals(Reminder.Bedtime, watch(2, bedtime))
        reminders.dismiss(Reminder.Bedtime, snooze = false, nowMs = now)
        assertNull(watch(6 * 60, bedtime))
        now += 8 * 60 * 60_000
        assertEquals(Reminder.Bedtime, watch(1, bedtime))
    }

    @Test
    fun `bedtime may wait for the end of the video`() {
        val patient = bedtime.copy(bedtimeAfterVideo = true)
        assertNull(watch(5, patient, "a"))
        minuteOfDay = 23 * 60
        assertNull(watch(90, patient, "a"))
        assertEquals(Reminder.Bedtime, watch(1, patient, "b"))
        // What was started in the night, or has no end, is no reason to wait.
        assertEquals(Reminder.Bedtime, watch(1, patient, "b"))
        assertEquals(Reminder.Bedtime, watch(1, patient, video = null))
        // After "ask again" it waits for the video of that moment.
        reminders.dismiss(Reminder.Bedtime, snooze = true, nowMs = now)
        assertNull(watch(40, patient, "b"))
        assertEquals(Reminder.Bedtime, watch(1, patient, "c"))
    }

    @Test
    fun `bedtime may run past midnight`() {
        assertFalse(isBedtime(22 * 60 + 59, bedtime))
        assertTrue(isBedtime(23 * 60, bedtime))
        assertTrue(isBedtime(0, bedtime))
        assertTrue(isBedtime(5 * 60 + 59, bedtime))
        assertFalse(isBedtime(6 * 60, bedtime))

        val early = Settings(bedtimeStartMin = 60, bedtimeEndMin = 300)
        assertTrue(isBedtime(60, early))
        assertFalse(isBedtime(300, early))
        assertFalse(isBedtime(23 * 60, early))
        assertFalse(isBedtime(60, Settings(bedtimeStartMin = 60)))
    }

    @Test
    fun `a clock that was set back does no harm`() {
        assertNull(watch(20, breaks))
        now -= 24 * 60 * 60_000
        assertNull(watch(29, breaks))
        assertEquals(Reminder.TakeBreak(30), watch(2, breaks))
    }
}
