package com.example.data.reminder

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.Calendar

/**
 * Kept for notification test requests and the periodic inactivity nudge.
 * Daily and follow-up reminders are driven by AlarmManager (see StudyReminderScheduler).
 */
class StudyReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val appContext = applicationContext
            StudyReminderNotifier.ensureChannels(appContext)
            if (inputData.getBoolean(KEY_TEST, false)) {
                StudyReminderNotifier.showReminder(
                    appContext,
                    "Study reminder test \uD83D\uDD14",
                    "This is how your smart JAMB sprint reminder will look. Tap Start Sprint to begin.",
                    includeSnooze = true
                )
                return Result.success()
            }
            // Only test requests (above) and the periodic inactivity nudge are enqueued;
            // daily/follow-up reminders are driven by AlarmManager.
            if (inputData.getString(KEY_MODE) == MODE_INACTIVITY) {
                val prefs = UserPreferencesRepository(appContext)
                val settings = prefs.reminderSettings.first()
                runInactivityCheck(appContext, prefs, settings)
            }
            Result.success()
        } catch (e: Exception) {
            // A reminder must never break the app.
            Log.w(TAG, "Reminder work failed", e)
            Result.success()
        }
    }

    private suspend fun runInactivityCheck(
        context: Context,
        prefs: UserPreferencesRepository,
        settings: UserPreferencesRepository.ReminderSettings
    ) {
        val now = System.currentTimeMillis()
        val today = ReminderMath.localEpochDay(now)
        if (!settings.enabled || !settings.inactivityNudgeEnabled) return
        if (settings.isDismissedOn(today)) return
        if (settings.wasInactivityNotifiedOn(today)) return
        if (prefs.sprintInfo.first().completedToday) return
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (settings.quietHours.contains(minuteOfDay)) return
        val lastActive = settings.lastActiveEpochMillis
        if (lastActive <= 0L) return
        if (now - lastActive < ReminderMath.inactivityThresholdMillis(settings.inactivityHours)) return

        val profile = prefs.studentProfile.first()
        val name = profile.studentName.ifBlank { "Student" }
        val target = profile.targetJambScore
        StudyReminderNotifier.showReminder(
            context,
            "Ready to get back on track?",
            "It's been over ${settings.inactivityHours} hours since your last practice, $name. Take 5 minutes for today's JAMB sprint toward $target/400.",
            includeSnooze = false
        )
        prefs.markInactivityNotified(now)
    }

    companion object {
        const val CHANNEL_ID = "jamb_study_reminders"
        const val KEY_TEST = "test"
        const val KEY_MODE = "mode"
        const val MODE_INACTIVITY = "inactivity"

        private const val TAG = "StudyReminderWorker"

        fun sendTest(context: Context) {
            val request = OneTimeWorkRequestBuilder<StudyReminderWorker>()
                .setInputData(Data.Builder().putBoolean(KEY_TEST, true).build())
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        @Deprecated("Use StudyReminderScheduler.rescheduleAll with full ReminderSettings")
        fun schedule(context: Context, hour: Int, minute: Int) {
            try {
                kotlinx.coroutines.runBlocking {
                    val appContext = context.applicationContext
                    val prefs = UserPreferencesRepository(appContext)
                    val current = prefs.reminderSettings.first()
                    val updated = current.copy(
                        enabled = true,
                        times = listOf(ReminderTime(hour, minute).normalized())
                    )
                    prefs.saveReminderSettings(updated)
                    StudyReminderScheduler.rescheduleAll(appContext, updated)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to schedule reminder", e)
            }
        }

        fun cancel(context: Context) {
            StudyReminderScheduler.cancelAll(context.applicationContext)
        }
    }
}
