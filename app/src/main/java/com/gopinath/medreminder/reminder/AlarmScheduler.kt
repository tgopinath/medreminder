package com.gopinath.medreminder.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** DOSE and UPCOMING alarms carry a dose id; APPOINTMENT alarms carry an appointment id. */
enum class AlarmKind { DOSE, UPCOMING, APPOINTMENT }

interface AlarmScheduler {
    /** Schedules (or replaces) the alarm for a dose. Returns true if an exact alarm was used. */
    fun schedule(doseId: String, triggerAtMillis: Long, kind: AlarmKind = AlarmKind.DOSE): Boolean
    fun cancel(doseId: String, kind: AlarmKind = AlarmKind.DOSE)
    fun canScheduleExact(): Boolean
}

/**
 * One PendingIntent per dose and kind, identified by a unique data URI, so rescheduling the same
 * dose replaces its alarm instead of adding a duplicate. Uses exact, Doze-aware alarms when the
 * user has granted the exact-alarm permission, and falls back to inexact while-idle alarms
 * (which Android may delay by several minutes) when it hasn't.
 */
@Singleton
class AndroidAlarmScheduler @Inject constructor(@ApplicationContext private val context: Context) : AlarmScheduler {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    override fun schedule(doseId: String, triggerAtMillis: Long, kind: AlarmKind): Boolean {
        val pi = pendingIntent(doseId, kind, create = true)!!
        val exact = canScheduleExact()
        try {
            if (exact) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } catch (e: SecurityException) {
            // Permission revoked between the check and the call: degrade to an inexact alarm.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            return false
        }
        return exact
    }

    override fun cancel(doseId: String, kind: AlarmKind) {
        pendingIntent(doseId, kind, create = false)?.let { alarmManager.cancel(it); it.cancel() }
    }

    private fun pendingIntent(doseId: String, kind: AlarmKind, create: Boolean): PendingIntent? {
        val intent = Intent(context, DoseAlarmReceiver::class.java).apply {
            action = ACTION_ALARM
            data = doseUri(doseId, kind)
            putExtra(EXTRA_DOSE_ID, doseId)
            putExtra(EXTRA_KIND, kind.name)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    companion object {
        const val ACTION_ALARM = "com.gopinath.medreminder.DOSE_ALARM"
        const val EXTRA_DOSE_ID = "dose_id"
        const val EXTRA_KIND = "kind"
        fun doseUri(doseId: String, kind: AlarmKind): Uri = Uri.parse("medreminder://dose/${Uri.encode(doseId)}/${kind.name.lowercase()}")
    }
}
