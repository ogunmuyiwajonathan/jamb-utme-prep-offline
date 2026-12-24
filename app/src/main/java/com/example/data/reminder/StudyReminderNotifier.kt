package com.example.data.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R

/** Builds and posts the high-importance study reminder notifications and their actions. */
object StudyReminderNotifier {
    const val CHANNEL_ID_V2 = "jamb_study_reminders_v2"
    const val CHANNEL_ID_LEGACY = "jamb_study_reminders"
    const val NOTIFICATION_ID = 2026

    /** Single source of truth for the reminder deep-link extra read by MainActivity. */
    const val EXTRA_NAVIGATE_TO = "navigate_to"
    const val NAV_DAILY_SPRINT = "daily_sprint"

    private const val TAG = "StudyReminderNotifier"
    private const val REQUEST_CONTENT = 3000
    private const val REQUEST_START_SPRINT = 3001
    private const val REQUEST_SNOOZE = 3002
    private const val REQUEST_DONE = 3003

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID_LEGACY) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID_LEGACY,
                    "Daily Study & Streak Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Gentle daily reminders for your JAMB sprint" }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_ID_V2) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID_V2,
                "Study Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Smart reminders and follow-ups until today's JAMB sprint is done"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 200, 250)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(
                    Settings.System.DEFAULT_NOTIFICATION_URI,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun dailySprintActivityIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAVIGATE_TO, NAV_DAILY_SPRINT)
        }

    private fun activityPendingIntent(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            dailySprintActivityIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun actionPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, StudyReminderActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showReminder(
        context: Context,
        title: String,
        body: String,
        includeSnooze: Boolean = true
    ) {
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID_V2)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(activityPendingIntent(context, REQUEST_CONTENT))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                0,
                "Start Sprint",
                activityPendingIntent(context, REQUEST_START_SPRINT)
            )
            .addAction(
                0,
                "Done for Today",
                actionPendingIntent(
                    context,
                    StudyReminderScheduler.ACTION_DONE_FOR_TODAY,
                    REQUEST_DONE
                )
            )
        if (includeSnooze) {
            builder.addAction(
                0,
                "Snooze 15 min",
                actionPendingIntent(context, StudyReminderScheduler.ACTION_SNOOZE, REQUEST_SNOOZE)
            )
        }
        val notification = builder.build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS has not been granted yet; the reminder stays silent.
            Log.w(TAG, "Notification permission missing; reminder not shown", e)
        }
    }

    fun dismiss(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to dismiss reminder notification", e)
        }
    }
}
