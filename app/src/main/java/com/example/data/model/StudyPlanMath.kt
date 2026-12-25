package com.example.data.model

/**
 * Pure, deterministic math for the fixed 16-week study plan.
 *
 * Epoch days follow the app's local-calendar-day convention
 * ([com.example.data.reminder.ReminderMath.localEpochDay]): one integer step is
 * one local calendar day. A start day below 0 means "not started yet".
 */
object StudyPlanMath {
    const val TOTAL_WEEKS = 16
    const val DAYS_PER_WEEK = 7L

    /**
     * One-based week index (1..[TOTAL_WEEKS]) for [todayEpochDay].
     *
     * - Returns `null` when the plan has not started ([startEpochDay] < 0) or
     *   when [todayEpochDay] is before the start day.
     * - Otherwise returns `((today - start) / 7 + 1)` clamped to 1..16, so the
     *   last week stays week 16 after the 16 weeks elapse. Use
     *   [isPlanFinished] to tell whether the plan has run its full course.
     */
    fun currentPlanWeekIndex(startEpochDay: Long, todayEpochDay: Long): Int? {
        if (startEpochDay < 0L) return null
        if (todayEpochDay < startEpochDay) return null
        val elapsedDays = todayEpochDay - startEpochDay
        val week = (elapsedDays / DAYS_PER_WEEK) + 1L
        return week.toInt().coerceIn(1, TOTAL_WEEKS)
    }

    /** True once the plan has started and reached the end of all 16 weeks (day 112+). */
    fun isPlanFinished(startEpochDay: Long, todayEpochDay: Long): Boolean =
        startEpochDay >= 0L && todayEpochDay >= startEpochDay + TOTAL_WEEKS * DAYS_PER_WEEK

    /** Alias for [currentPlanWeekIndex] for callers working with a specific date's epoch day. */
    fun planWeekForDate(startEpochDay: Long, dateEpochDay: Long): Int? =
        currentPlanWeekIndex(startEpochDay, dateEpochDay)
}
