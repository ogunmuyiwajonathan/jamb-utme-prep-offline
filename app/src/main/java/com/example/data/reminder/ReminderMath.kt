package com.example.data.reminder

import java.util.Calendar
import java.util.TimeZone

/** A single local wall-clock reminder time. */
data class ReminderTime(val hour: Int, val minute: Int) {
    val minuteOfDay: Int get() = hour * 60 + minute

    fun format(): String = "%02d:%02d".format(hour, minute)

    fun normalized(): ReminderTime =
        ReminderTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    companion object {
        val PRESETS = listOf(
            ReminderTime(6, 30),
            ReminderTime(7, 0),
            ReminderTime(12, 30),
            ReminderTime(16, 30),
            ReminderTime(18, 30),
            ReminderTime(19, 30),
            ReminderTime(21, 0)
        )

        fun fromMinuteOfDay(minuteOfDay: Int): ReminderTime {
            val clamped = minuteOfDay.coerceIn(0, 1439)
            return ReminderTime(clamped / 60, clamped % 60)
        }

        fun parse(raw: String?): ReminderTime? {
            val parts = raw?.trim()?.split(":") ?: return null
            if (parts.size != 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            if (hour !in 0..23 || minute !in 0..59) return null
            return ReminderTime(hour, minute)
        }

        fun parseList(raw: String?): List<ReminderTime> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(",")
                .mapNotNull { parse(it) }
                .distinct()
                .sortedBy { it.minuteOfDay }
        }

        fun encodeList(times: List<ReminderTime>): String =
            times.map { it.normalized() }
                .distinct()
                .sortedBy { it.minuteOfDay }
                .joinToString(",") { it.format() }
    }
}

/** Local quiet hours window. Supports windows that wrap across midnight (e.g. 21:00-07:00). */
data class QuietHours(
    val enabled: Boolean = true,
    val startMinute: Int = 21 * 60,
    val endMinute: Int = 7 * 60
) {
    fun contains(minuteOfDay: Int): Boolean {
        if (!enabled) return false
        val start = startMinute.coerceIn(0, 1439)
        val end = endMinute.coerceIn(0, 1439)
        if (start == end) return false
        return if (start < end) {
            minuteOfDay in start until end
        } else {
            minuteOfDay >= start || minuteOfDay < end
        }
    }

    fun contains(time: ReminderTime): Boolean = contains(time.minuteOfDay)
}

/**
 * Pure scheduling math kept free of Android framework types so it can be unit tested on the JVM.
 */
object ReminderMath {
    const val DAY_MILLIS = 86_400_000L
    const val MAX_FOLLOW_UPS = 4
    const val SNOOZE_MINUTES = 15
    const val MIN_INACTIVITY_HOURS = 6
    const val MAX_INACTIVITY_HOURS = 168

    /** Inactivity threshold in milliseconds, clamping the configured hours to 6..168 (7 days). */
    fun inactivityThresholdMillis(hours: Int): Long =
        hours.coerceIn(MIN_INACTIVITY_HOURS, MAX_INACTIVITY_HOURS) * 60L * 60L * 1000L

    fun isInQuietHours(hour: Int, minute: Int, quiet: QuietHours): Boolean =
        quiet.contains(hour * 60 + minute)

    /**
     * Next local occurrence of [hour]:[minute] strictly after [nowMillis].
     * If the target time falls inside enabled quiet hours it is shifted to the quiet-hours end.
     */
    fun nextTriggerAtMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        quiet: QuietHours,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) cal.add(Calendar.DAY_OF_YEAR, 1)
        if (!quiet.enabled) return cal.timeInMillis
        if (!quiet.contains(safeHour * 60 + safeMinute)) return cal.timeInMillis

        val endMinute = quiet.endMinute.coerceIn(0, 1439)
        val endCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = cal.timeInMillis
            set(Calendar.HOUR_OF_DAY, endMinute / 60)
            set(Calendar.MINUTE, endMinute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (endCal.timeInMillis < cal.timeInMillis) endCal.add(Calendar.DAY_OF_YEAR, 1)

        var guard = 0
        while (quiet.contains(endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE)) && guard < 2) {
            endCal.add(Calendar.DAY_OF_YEAR, 1)
            guard++
        }
        if (endCal.timeInMillis <= nowMillis) endCal.add(Calendar.DAY_OF_YEAR, 1)
        return endCal.timeInMillis
    }

    /**
     * Next follow-up time. Returns null when the interval would land inside quiet hours,
     * which signals that the follow-up chain should stop instead of firing in quiet hours.
     */
    fun followUpTriggerOrNull(
        nowMillis: Long,
        intervalMinutes: Int,
        quiet: QuietHours,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (intervalMinutes <= 0) return null
        val candidate = nowMillis + intervalMinutes * 60_000L
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = candidate }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (quiet.contains(minuteOfDay)) null else candidate
    }

    /**
     * Snooze target: normally now + [minutes], but shifted to the quiet-hours end if it would
     * otherwise fire during quiet hours.
     */
    fun snoozeTriggerMillis(
        nowMillis: Long,
        minutes: Int = SNOOZE_MINUTES,
        quiet: QuietHours,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val candidate = nowMillis + minutes.coerceAtLeast(1) * 60_000L
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = candidate }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (!quiet.contains(minuteOfDay)) return candidate
        val endMinute = quiet.endMinute.coerceIn(0, 1439)
        val endCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = candidate
            set(Calendar.HOUR_OF_DAY, endMinute / 60)
            set(Calendar.MINUTE, endMinute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (endCal.timeInMillis <= candidate) endCal.add(Calendar.DAY_OF_YEAR, 1)
        return endCal.timeInMillis
    }

    /** Same local-calendar-day number convention as the existing streak/sprint storage. */
    fun localEpochDay(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val localCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
        }
        return utcMidnight.timeInMillis / DAY_MILLIS
    }

    fun endOfLocalDayMillis(
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun isSameLocalDay(
        firstMillis: Long,
        secondMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean = localEpochDay(firstMillis, timeZone) == localEpochDay(secondMillis, timeZone)
}
