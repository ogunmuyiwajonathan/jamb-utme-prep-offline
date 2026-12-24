package com.example.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.local.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Handles reminder alarms and notification actions (Snooze, Done for Today).
 * Exported=false; all PendingIntents are explicit and immutable.
 */
class StudyReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val handled = action == StudyReminderScheduler.ACTION_REMINDER ||
            action == StudyReminderScheduler.ACTION_FOLLOW_UP ||
            action == StudyReminderScheduler.ACTION_SNOOZE ||
            action == StudyReminderScheduler.ACTION_SNOOZE_ALARM ||
            action == StudyReminderScheduler.ACTION_DONE_FOR_TODAY
        if (!handled) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val pendingIntent = intent
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handle(appContext, pendingIntent, action)
            } catch (e: Exception) {
                Log.w(TAG, "Reminder action failed: $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent, action: String) {
        val prefs = UserPreferencesRepository(context)
        val now = System.currentTimeMillis()
        val today = ReminderMath.localEpochDay(now)
        StudyReminderNotifier.ensureChannels(context)

        when (action) {
            StudyReminderScheduler.ACTION_DONE_FOR_TODAY -> {
                prefs.markRemindersDoneForToday(now)
                StudyReminderNotifier.dismiss(context)
                val settings = prefs.reminderSettings.first().copy(dismissedEpochDay = today)
                // Reschedule daily alarms for tomorrow and cancel any active chain.
                StudyReminderScheduler.rescheduleAll(
                    context,
                    settings,
                    nowMillis = now,
                    cancelChains = true
                )
            }

            StudyReminderScheduler.ACTION_SNOOZE -> {
                StudyReminderNotifier.dismiss(context)
                StudyReminderScheduler.cancelFollowUp(context)
                val settings = prefs.reminderSettings.first()
                val sprint = prefs.sprintInfo.first()
                if (!settings.enabled) return
                if (settings.isDismissedOn(today)) return
                if (sprint.completedToday) {
                    StudyReminderScheduler.cancelSnoozeAlarm(context)
                    return
                }
                StudyReminderScheduler.scheduleSnoozeAlarm(context, settings, now)
            }

            StudyReminderScheduler.ACTION_REMINDER -> {
                val minuteOfDay = intent.getIntExtra(
                    StudyReminderScheduler.EXTRA_TIME_MINUTE_OF_DAY,
                    -1
                )
                val time = if (minuteOfDay >= 0) ReminderTime.fromMinuteOfDay(minuteOfDay) else null
                val settings = prefs.reminderSettings.first()
                if (!settings.enabled) {
                    time?.let { StudyReminderScheduler.cancelDailyAlarm(context, it) }
                    StudyReminderScheduler.cancelFollowUp(context)
                    StudyReminderNotifier.dismiss(context)
                    return
                }
                // Drop stale alarms whose time is no longer enabled: no notify,
                // no re-arm and no follow-up chain.
                val validTime = time?.takeIf { candidate ->
                    settings.times.any { it.minuteOfDay == candidate.minuteOfDay }
                } ?: run {
                    time?.let { StudyReminderScheduler.cancelDailyAlarm(context, it) }
                    return
                }
                val sprint = prefs.sprintInfo.first()
                // Re-arm this time for the next eligible day while it is still enabled.
                StudyReminderScheduler.scheduleDailyAlarm(context, validTime, settings, now)
                if (settings.isDismissedOn(today)) {
                    StudyReminderNotifier.dismiss(context)
                    StudyReminderScheduler.cancelFollowUp(context)
                    return
                }
                if (sprint.completedToday) {
                    StudyReminderScheduler.cancelFollowUp(context)
                    StudyReminderScheduler.cancelSnoozeAlarm(context)
                    StudyReminderNotifier.dismiss(context)
                    return
                }
                if (settings.quietHours.contains(currentMinuteOfDay(now))) return
                showReminderNotification(context, prefs, isFollowUp = false)
                if (settings.followUpEnabled) {
                    StudyReminderScheduler.scheduleFollowUp(context, 1, settings, now)
                }
            }

            StudyReminderScheduler.ACTION_SNOOZE_ALARM -> {
                val settings = prefs.reminderSettings.first()
                val sprint = prefs.sprintInfo.first()
                if (!settings.enabled || settings.isDismissedOn(today) || sprint.completedToday) {
                    StudyReminderScheduler.cancelFollowUp(context)
                    StudyReminderNotifier.dismiss(context)
                    return
                }
                if (settings.quietHours.contains(currentMinuteOfDay(now))) return
                showReminderNotification(context, prefs, isFollowUp = false)
                if (settings.followUpEnabled) {
                    StudyReminderScheduler.scheduleFollowUp(context, 1, settings, now)
                }
            }

            StudyReminderScheduler.ACTION_FOLLOW_UP -> {
                val count = intent.getIntExtra(
                    StudyReminderScheduler.EXTRA_FOLLOW_UP_COUNT,
                    1
                )
                val settings = prefs.reminderSettings.first()
                val sprint = prefs.sprintInfo.first()
                if (!settings.enabled || settings.isDismissedOn(today) || sprint.completedToday) {
                    StudyReminderScheduler.cancelFollowUp(context)
                    StudyReminderScheduler.cancelSnoozeAlarm(context)
                    StudyReminderNotifier.dismiss(context)
                    return
                }
                if (settings.quietHours.contains(currentMinuteOfDay(now))) {
                    StudyReminderScheduler.cancelFollowUp(context)
                    return
                }
                showReminderNotification(context, prefs, isFollowUp = true)
                if (count < ReminderMath.MAX_FOLLOW_UPS) {
                    StudyReminderScheduler.scheduleFollowUp(context, count + 1, settings, now)
                } else {
                    StudyReminderScheduler.cancelFollowUp(context)
                }
            }
        }
    }

    private suspend fun showReminderNotification(
        context: Context,
        prefs: UserPreferencesRepository,
        isFollowUp: Boolean
    ) {
        val profile = prefs.studentProfile.first()
        val streak = prefs.studyStreakInfo.first()
        val name = profile.studentName.ifBlank { "Student" }
        val target = profile.targetJambScore
        val title: String
        val body: String
        if (isFollowUp) {
            title = "Still time to study"
            body = "Today's JAMB sprint is still waiting, $name. Just 5 minutes now keeps your streak going toward $target/400."
        } else if (streak.currentStreak > 0) {
            title = "Keep your ${streak.currentStreak}-day streak alive! \uD83D\uDD25"
            body = "Hey $name, today's JAMB sprint is waiting \u2014 take 5 minutes to knock out 10 questions toward your $target/400 goal."
        } else {
            title = "Time to study"
            body = "Hi $name, today's JAMB sprint is waiting. Solve 10 quick questions in English, Maths, or Science toward $target/400."
        }
        StudyReminderNotifier.showReminder(context, title, body, includeSnooze = true)
    }

    private fun currentMinuteOfDay(nowMillis: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    companion object {
        private const val TAG = "StudyReminderAction"
    }
}
