package com.example

import com.example.data.reminder.QuietHours
import com.example.data.reminder.ReminderMath
import com.example.data.reminder.ReminderTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReminderMathTest {

    private val lagos = TimeZone.getTimeZone("Africa/Lagos")
    private val defaultQuiet = QuietHours(enabled = true, startMinute = 21 * 60, endMinute = 7 * 60)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(lagos).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis
    }

    @Test
    fun `reminder times parse encode and deduplicate in sorted order`() {
        val parsed = ReminderTime.parseList("18:30, 06:30,18:30, bad, 25:00, 07:00")
        assertEquals(
            listOf(ReminderTime(6, 30), ReminderTime(7, 0), ReminderTime(18, 30)),
            parsed
        )
        assertEquals("06:30,07:00,18:30", ReminderTime.encodeList(parsed))
        assertEquals(emptyList<ReminderTime>(), ReminderTime.parseList(""))
        assertEquals(ReminderTime(19, 30), ReminderTime.fromMinuteOfDay(19 * 60 + 30))
    }

    @Test
    fun `quiet hours support windows that wrap midnight`() {
        assertTrue(defaultQuiet.contains(22 * 60))
        assertTrue(defaultQuiet.contains(6 * 60 + 59))
        assertFalse(defaultQuiet.contains(7 * 60))
        assertFalse(defaultQuiet.contains(20 * 60 + 59))
        assertFalse(defaultQuiet.contains(12 * 60))

        val daytime = QuietHours(enabled = true, startMinute = 12 * 60, endMinute = 14 * 60)
        assertTrue(daytime.contains(13 * 60))
        assertFalse(daytime.contains(14 * 60))
        assertFalse(daytime.contains(11 * 60))

        assertFalse(defaultQuiet.copy(enabled = false).contains(22 * 60))
    }

    @Test
    fun `next trigger picks today or tomorrow for normal times`() {
        val morning = at(2026, 12, 22, 10, 0)
        assertEquals(
            at(2026, 12, 22, 18, 30),
            ReminderMath.nextTriggerAtMillis(18, 30, morning, defaultQuiet, lagos)
        )

        val evening = at(2026, 12, 22, 20, 0)
        assertEquals(
            at(2026, 12, 23, 18, 30),
            ReminderMath.nextTriggerAtMillis(18, 30, evening, defaultQuiet, lagos)
        )
    }

    @Test
    fun `explicit reminder time inside quiet hours shifts to quiet end`() {
        val morning = at(2026, 12, 22, 10, 0)
        assertEquals(
            at(2026, 12, 23, 7, 0),
            ReminderMath.nextTriggerAtMillis(21, 30, morning, defaultQuiet, lagos)
        )

        val beforeDawn = at(2026, 12, 22, 5, 0)
        assertEquals(
            at(2026, 12, 22, 7, 0),
            ReminderMath.nextTriggerAtMillis(6, 30, beforeDawn, defaultQuiet, lagos)
        )

        val earlyMorning = at(2026, 12, 22, 6, 0)
        assertEquals(
            at(2026, 12, 23, 7, 0),
            ReminderMath.nextTriggerAtMillis(22, 0, earlyMorning, defaultQuiet, lagos)
        )
    }

    @Test
    fun `follow up chain stops when the next nudge would land in quiet hours`() {
        val beforeQuiet = at(2026, 12, 22, 20, 40)
        assertNull(
            ReminderMath.followUpTriggerOrNull(
                beforeQuiet,
                30,
                defaultQuiet,
                lagos
            )
        )

        val daytime = at(2026, 12, 22, 18, 0)
        assertEquals(
            at(2026, 12, 22, 18, 30),
            ReminderMath.followUpTriggerOrNull(daytime, 30, defaultQuiet, lagos)
        )

        val nearQuietEnd = at(2026, 12, 22, 6, 40)
        assertEquals(
            at(2026, 12, 22, 7, 10),
            ReminderMath.followUpTriggerOrNull(nearQuietEnd, 30, defaultQuiet, lagos)
        )
    }

    @Test
    fun `snooze shifts out of quiet hours instead of dropping the reminder`() {
        val daytime = at(2026, 12, 22, 10, 0)
        assertEquals(
            at(2026, 12, 22, 10, 15),
            ReminderMath.snoozeTriggerMillis(daytime, 15, defaultQuiet, lagos)
        )

        val nearQuiet = at(2026, 12, 22, 20, 50)
        assertEquals(
            at(2026, 12, 23, 7, 0),
            ReminderMath.snoozeTriggerMillis(nearQuiet, 15, defaultQuiet, lagos)
        )
    }

    @Test
    fun `local epoch day rolls over at local midnight and end of day stays same day`() {
        val late = at(2026, 12, 22, 23, 59)
        val early = at(2026, 12, 23, 0, 1)
        assertEquals(
            ReminderMath.localEpochDay(late, lagos) + 1,
            ReminderMath.localEpochDay(early, lagos)
        )
        val endOfDay = ReminderMath.endOfLocalDayMillis(late, lagos)
        assertTrue(ReminderMath.isSameLocalDay(late, endOfDay, lagos))
        assertFalse(ReminderMath.isSameLocalDay(late, early, lagos))
    }

    @Test
    fun `inactivity threshold clamps configured hours between six and one hundred sixty eight`() {
        val hourMillis = 60L * 60L * 1000L
        assertEquals(24L * hourMillis, ReminderMath.inactivityThresholdMillis(24))
        assertEquals(72L * hourMillis, ReminderMath.inactivityThresholdMillis(72))
        assertEquals(6L * hourMillis, ReminderMath.inactivityThresholdMillis(1))
        assertEquals(6L * hourMillis, ReminderMath.inactivityThresholdMillis(0))
        assertEquals(168L * hourMillis, ReminderMath.inactivityThresholdMillis(1000))
        assertTrue(ReminderMath.MIN_INACTIVITY_HOURS == 6)
        assertTrue(ReminderMath.MAX_INACTIVITY_HOURS == 168)
    }
}
