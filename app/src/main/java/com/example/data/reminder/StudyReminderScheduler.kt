package com.example.data.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.UserPreferencesRepository
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Encodes minute-of-day values armed as daily alarms for persistence.
 * Invalid values are dropped, deduplicated and sorted for a stable CSV.
 */
internal fun encodeArmedMinutes(minutes: Collection<Int>): String =
    minutes.filter { it in 0..1439 }.distinct().sorted().joinToString(",")

/** Parses the persisted CSV of armed minute-of-day values. */
internal fun parseArmedMinutes(raw: String?): Set<Int> =
    raw.orEmpty().split(",")
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 0..1439 }
        .toSet()

/**
 * Schedules exact (or inexact fallback) RTC_WAKEUP alarms for reminder times and follow-ups.
 * All request codes are stable so rescheduling never duplicates an alarm chain.
 */
object StudyReminderScheduler {
    const val ACTION_REMINDER = "com.example.action.STUDY_REMINDER"
    const val ACTION_FOLLOW_UP = "com.example.action.STUDY_FOLLOW_UP"
    const val ACTION_SNOOZE = "com.example.action.STUDY_SNOOZE"
    const val ACTION_SNOOZE_ALARM = "com.example.action.STUDY_SNOOZE_ALARM"
    const val ACTION_DONE_FOR_TODAY = "com.example.action.STUDY_DONE_FOR_TODAY"

    const val EXTRA_TIME_MINUTE_OF_DAY = "time_minute_of_day"
    const val EXTRA_FOLLOW_UP_COUNT = "follow_up_count"

    private const val TIME_REQUEST_BASE = 1000
    private const val REQUEST_FOLLOW_UP = 2001
    private const val REQUEST_SNOOZE_ALARM = 2002

    private const val LEGACY_WORK_NAME = "naijaprep_daily_study_reminder"
    private const val INACTIVITY_WORK_NAME = "naijaprep_inactivity_nudge"
    private const val ARMED_PREFS_NAME = "study_reminder_alarms"
    private const val KEY_ARMED_MINUTES = "armed_minutes"

    private fun armedPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(ARMED_PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    private fun armedMinutes(context: Context): Set<Int> =
        parseArmedMinutes(armedPrefs(context).getString(KEY_ARMED_MINUTES, null))

    @Synchronized
    private fun recordArmedTime(context: Context, time: ReminderTime) {
        val updated = armedMinutes(context) + time.minuteOfDay
        armedPrefs(context).edit()
            .putString(KEY_ARMED_MINUTES, encodeArmedMinutes(updated))
            .apply()
    }

    @Synchronized
    private fun removeArmedTime(context: Context, minuteOfDay: Int) {
        val current = armedMinutes(context)
        if (minuteOfDay !in current) return
        val updated = current - minuteOfDay
        val edit = armedPrefs(context).edit()
        if (updated.isEmpty()) {
            edit.remove(KEY_ARMED_MINUTES)
        } else {
            edit.putString(KEY_ARMED_MINUTES, encodeArmedMinutes(updated))
        }
        edit.apply()
    }

    @Synchronized
    private fun clearArmedTimes(context: Context) {
        armedPrefs(context).edit().remove(KEY_ARMED_MINUTES).apply()
    }

    fun timeRequestCode(time: ReminderTime): Int = TIME_REQUEST_BASE + time.minuteOfDay

    private fun alarmManager(context: Context): AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun setAlarm(
        context: Context,
        triggerAtMillis: Long,
        requestCode: Int,
        intent: Intent
    ) {
        val manager = alarmManager(context)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }
        try {
            if (canExact) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            // Exact alarm access was revoked between the check and the call.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun cancelAlarm(context: Context, requestCode: Int, intent: Intent) {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager(context).cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun reminderIntent(context: Context): Intent =
        Intent(context, StudyReminderActionReceiver::class.java).setAction(ACTION_REMINDER)

    private fun followUpIntent(context: Context): Intent =
        Intent(context, StudyReminderActionReceiver::class.java).setAction(ACTION_FOLLOW_UP)

    private fun snoozeAlarmIntent(context: Context): Intent =
        Intent(context, StudyReminderActionReceiver::class.java).setAction(ACTION_SNOOZE_ALARM)

    @Synchronized
    fun scheduleDailyAlarm(
        context: Context,
        time: ReminderTime,
        settings: UserPreferencesRepository.ReminderSettings,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        if (!settings.enabled) return
        val quiet = settings.quietHours
        var trigger = ReminderMath.nextTriggerAtMillis(
            time.hour, time.minute, nowMillis, quiet, timeZone
        )
        val today = ReminderMath.localEpochDay(nowMillis, timeZone)
        if (settings.isDismissedOn(today) &&
            ReminderMath.localEpochDay(trigger, timeZone) == today
        ) {
            // "Done for Today" pushes today's remaining occurrences to tomorrow.
            trigger = ReminderMath.nextTriggerAtMillis(
                time.hour,
                time.minute,
                ReminderMath.endOfLocalDayMillis(nowMillis, timeZone),
                quiet,
                timeZone
            )
        }
        val intent = reminderIntent(context).putExtra(EXTRA_TIME_MINUTE_OF_DAY, time.minuteOfDay)
        setAlarm(context, trigger, timeRequestCode(time), intent)
        recordArmedTime(context, time)
    }

    /** Cancels the alarm for one time and stops tracking it as armed. */
    @Synchronized
    fun cancelDailyAlarm(context: Context, time: ReminderTime) {
        cancelAlarm(context, timeRequestCode(time), reminderIntent(context))
        removeArmedTime(context, time.minuteOfDay)
    }

    @Synchronized
    fun cancelDailyAlarms(
        context: Context,
        times: List<ReminderTime> = ReminderTime.PRESETS
    ) {
        // Include persisted armed minutes so a previously armed custom time is
        // cancelled even after it was removed from the current settings.
        val armed = armedMinutes(context).map { ReminderTime.fromMinuteOfDay(it) }
        val all = (times + ReminderTime.PRESETS + armed).distinctBy { it.minuteOfDay }
        all.forEach { time ->
            cancelAlarm(context, timeRequestCode(time), reminderIntent(context))
        }
        clearArmedTimes(context)
    }

    /**
     * Cancels existing daily alarms and re-arms all enabled reminder times.
     * When [cancelChains] is true, active follow-up/snooze chains are also cleared
     * (settings change, boot/time change, Done for Today). App launch passes false to
     * keep an active chain alive.
     *
     * All mutating entry points on this object are @Synchronized (object monitor,
     * reentrant) so cancel -> record -> arm sequences from concurrent callers
     * (onResume, settings save, broadcast receivers) never interleave. The
     * methods are synchronous and do not block on suspending work.
     */
    @Synchronized
    fun rescheduleAll(
        context: Context,
        settings: UserPreferencesRepository.ReminderSettings,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        cancelChains: Boolean = true
    ) {
        StudyReminderNotifier.ensureChannels(context)
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK_NAME)
        cancelDailyAlarms(context, settings.times)
        if (cancelChains) {
            cancelFollowUp(context)
            cancelSnoozeAlarm(context)
        }
        if (!settings.enabled) {
            cancelFollowUp(context)
            cancelSnoozeAlarm(context)
            StudyReminderNotifier.dismiss(context)
            ensureInactivityWork(context, false)
            return
        }
        settings.times.forEach { time ->
            scheduleDailyAlarm(context, time, settings, nowMillis, timeZone)
        }
        ensureInactivityWork(context, settings.inactivityNudgeEnabled)
    }

    /**
     * Schedules the next follow-up alarm with a stable request code, replacing any previous one.
     * Returns false when follow-ups are disabled, exhausted, or would land in quiet hours.
     */
    @Synchronized
    fun scheduleFollowUp(
        context: Context,
        nextCount: Int,
        settings: UserPreferencesRepository.ReminderSettings,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        cancelFollowUp(context)
        if (!settings.enabled || !settings.followUpEnabled) return false
        if (nextCount !in 1..ReminderMath.MAX_FOLLOW_UPS) return false
        val trigger = ReminderMath.followUpTriggerOrNull(
            nowMillis,
            settings.followUpIntervalMinutes,
            settings.quietHours,
            timeZone
        ) ?: return false
        val intent = followUpIntent(context).putExtra(EXTRA_FOLLOW_UP_COUNT, nextCount)
        setAlarm(context, trigger, REQUEST_FOLLOW_UP, intent)
        return true
    }

    @Synchronized
    fun cancelFollowUp(context: Context) {
        cancelAlarm(context, REQUEST_FOLLOW_UP, followUpIntent(context))
    }

    @Synchronized
    fun scheduleSnoozeAlarm(
        context: Context,
        settings: UserPreferencesRepository.ReminderSettings,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ) {
        cancelSnoozeAlarm(context)
        if (!settings.enabled) return
        val trigger = ReminderMath.snoozeTriggerMillis(
            nowMillis,
            ReminderMath.SNOOZE_MINUTES,
            settings.quietHours,
            timeZone
        )
        setAlarm(context, trigger, REQUEST_SNOOZE_ALARM, snoozeAlarmIntent(context))
    }

    @Synchronized
    fun cancelSnoozeAlarm(context: Context) {
        cancelAlarm(context, REQUEST_SNOOZE_ALARM, snoozeAlarmIntent(context))
    }

    @Synchronized
    fun cancelAll(context: Context) {
        cancelDailyAlarms(context)
        cancelFollowUp(context)
        cancelSnoozeAlarm(context)
        WorkManager.getInstance(context).cancelUniqueWork(LEGACY_WORK_NAME)
        ensureInactivityWork(context, false)
        StudyReminderNotifier.dismiss(context)
    }

    @Synchronized
    fun ensureInactivityWork(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(INACTIVITY_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<StudyReminderWorker>(12, TimeUnit.HOURS)
            .setInputData(
                androidx.work.Data.Builder()
                    .putString(StudyReminderWorker.KEY_MODE, StudyReminderWorker.MODE_INACTIVITY)
                    .build()
            )
            .build()
        workManager.enqueueUniquePeriodicWork(
            INACTIVITY_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
