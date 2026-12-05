package com.example.data.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

class StudyReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
        if (inputData.getBoolean(KEY_TEST, false)) {
            showNotification(
                "Study reminder test \uD83D\uDD14",
                "This is how your daily JAMB sprint reminder will look. Tap it to start practising."
            )
            return Result.success()
        }
        val prefs = UserPreferencesRepository(applicationContext)
        val (enabled, _, _) = prefs.reminderSettings.first()
        if (!enabled) return Result.success()

        // Smart skip: don't disturb students who already studied today.
        if (prefs.sprintInfo.first().completedToday) return Result.success()

        val profile = prefs.studentProfile.first()
        val streak = prefs.studyStreakInfo.first()
        val name = profile.studentName.ifBlank { "Student" }
        val target = profile.targetJambScore

        val (title, body) = if (streak.currentStreak > 0) {
            "Keep your ${streak.currentStreak}-day streak alive! \uD83D\uDD25" to
                "Hey $name, take 5 minutes to knock out today's 10-question JAMB sprint toward your $target/400 goal."
        } else {
            "Ready for a quick JAMB warm-up? \uD83D\uDCDA" to
                "Hi $name, solve 10 quick questions in English, Maths, or Science today — every point counts toward $target!"
        }

        showNotification(title, body)
        Result.success()
        } catch (e: Exception) {
            Result.success() // A reminder must never break the app.
        }
    }

    private fun showNotification(title: String, body: String) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily Study & Streak Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Gentle daily reminders for your JAMB sprint" }
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAVIGATE_TO, "daily_sprint")
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "jamb_study_reminders"
        const val EXTRA_NAVIGATE_TO = "navigate_to"
        private const val NOTIFICATION_ID = 2026
        private const val WORK_NAME = "naijaprep_daily_study_reminder"
        private const val KEY_TEST = "test"

        fun sendTest(context: Context) {
            val request = androidx.work.OneTimeWorkRequestBuilder<StudyReminderWorker>()
                .setInputData(androidx.work.Data.Builder().putBoolean(KEY_TEST, true).build())
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun schedule(context: Context, hour: Int, minute: Int) {
            val now = Calendar.getInstance()
            val next = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
            }
            if (next.before(now)) next.add(Calendar.DAY_OF_YEAR, 1)
            val delay = next.timeInMillis - now.timeInMillis
            val request = PeriodicWorkRequestBuilder<StudyReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
