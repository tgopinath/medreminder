package com.gopinath.medreminder.reminder

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.gopinath.medreminder.data.prefs.AppSettings

data class DiagnosticCheck(val title: String, val ok: Boolean, val explanation: String, val fixLabel: String?, val fixIntent: Intent?)

/** Explains, honestly, what could stop reminders from arriving on time on this device. */
object ReminderDiagnostics {
    fun run(context: Context, settings: AppSettings, alarms: AlarmScheduler, notifier: DoseNotifier): List<DiagnosticCheck> {
        val pkg = context.packageName
        val nm = context.getSystemService(NotificationManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        val am = context.getSystemService(ActivityManager::class.java)
        val appNotif = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        val channel = nm.getNotificationChannel(AndroidDoseNotifier.doseChannelId(settings))
        val channelOk = channel == null || channel.importance >= NotificationManager.IMPORTANCE_DEFAULT
        val exact = alarms.canScheduleExact()
        val batteryOk = pm.isIgnoringBatteryOptimizations(pkg)
        val restricted = Build.VERSION.SDK_INT >= 28 && am.isBackgroundRestricted
        val fullScreenOk = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        val alarmCheck = if (settings.alarmStyle) listOf(
            DiagnosticCheck(
                "Full-screen alarm", fullScreenOk,
                if (fullScreenOk) "When a dose is due, the alarm screen can open over the lock screen."
                else "Android hasn't allowed full-screen alarms, so the alarm rings but only shows as a notification. Allow it so the alarm screen opens over the lock screen.",
                "Allow full-screen alarms",
                if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$pkg")) else null,
            ),
        ) else emptyList()
        return listOf(
            DiagnosticCheck(
                "Notifications", notifier.notificationsAllowed(),
                if (notifier.notificationsAllowed()) "MedReminder can show reminders." else "Notifications are turned off, so reminders can't appear. Turn them on to get dose alerts.",
                "Open notification settings", appNotif,
            ),
            DiagnosticCheck(
                "Reminder channel", channelOk,
                if (channelOk) "Medicine reminders use a high-priority channel." else "The \"Medicine reminders\" channel was muted or lowered. Raise it so reminders make sound and appear on screen.",
                "Open channel settings", appNotif,
            ),
            DiagnosticCheck(
                "Exact alarms", exact,
                if (exact) "Reminders are scheduled for the exact minute, even in battery-saving Doze mode."
                else "Exact alarms aren't allowed, so Android may deliver reminders several minutes late. Allow \"Alarms & reminders\" for on-time doses.",
                "Allow alarms & reminders",
                if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg")) else null,
            ),
            DiagnosticCheck(
                "Battery optimisation", batteryOk,
                if (batteryOk) "MedReminder is exempt from battery optimisation."
                else "Battery optimisation is on. Most phones still deliver alarms, but some manufacturers stop background apps aggressively. Exempting MedReminder makes reminders more dependable.",
                "Change battery setting", Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            ),
            DiagnosticCheck(
                "Background activity", !restricted,
                if (!restricted) "Background activity isn't restricted." else "Background activity is restricted for MedReminder. Reminders may not be delivered until you remove the restriction.",
                "Open app settings", Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")),
            ),
        ) + alarmCheck
    }
}
