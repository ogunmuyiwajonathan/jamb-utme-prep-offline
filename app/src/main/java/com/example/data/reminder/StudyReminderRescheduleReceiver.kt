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

/**
 * Reschedules all enabled reminders after boot, time/timezone changes, or app updates.
 * The intent-filter only listens for system broadcasts; no custom actions are exported.
 */
class StudyReminderRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val rescheduleActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON"
        )
        if (action !in rescheduleActions) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                StudyReminderNotifier.ensureChannels(appContext)
                val prefs = UserPreferencesRepository(appContext)
                val settings = prefs.reminderSettings.first()
                StudyReminderScheduler.rescheduleAll(
                    appContext,
                    settings,
                    cancelChains = true
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to reschedule reminders after $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ReminderReschedule"
    }
}
