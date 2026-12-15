package com.gopinath.medreminder.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.gopinath.medreminder.data.repo.UserSession
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Runs suspend work from a receiver without blocking the main thread, keeping the process alive. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try { block() } finally { pending.finish() }
    }
}

@AndroidEntryPoint
class DoseAlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var engine: ReminderEngine
    override fun onReceive(context: Context, intent: Intent) {
        val doseId = intent.getStringExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID) ?: return
        val kind = runCatching { AlarmKind.valueOf(intent.getStringExtra(AndroidAlarmScheduler.EXTRA_KIND) ?: "DOSE") }.getOrDefault(AlarmKind.DOSE)
        runAsync { if (kind == AlarmKind.APPOINTMENT) engine.onAppointmentAlarm(doseId) else engine.onAlarm(doseId, kind) }
    }
}

/** Handles notification buttons without opening the app. */
@AndroidEntryPoint
class DoseActionReceiver : BroadcastReceiver() {
    @Inject lateinit var actions: DoseActions
    @Inject lateinit var session: UserSession

    override fun onReceive(context: Context, intent: Intent) {
        val doseId = intent.getStringExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID) ?: return
        val action = intent.action ?: return
        val app = context.applicationContext
        runAsync {
            val actor = session.actorName()
            val result = when (action) {
                ACTION_TAKEN -> actions.markTaken(doseId, actor)
                ACTION_SNOOZE_10 -> actions.snooze(doseId, 10, actor)
                ACTION_SNOOZE_15 -> actions.snooze(doseId, 15, actor)
                ACTION_SKIP -> actions.skip(doseId, actor)
                ACTION_SILENCE -> { AlarmRingService.stopIfRinging(app, doseId, keepNotification = true); null }
                else -> null
            }
            if (result is DoseActionResult.InsufficientStock) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    Toast.makeText(app, "Dose recorded. Stock is now 0 — please recount.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    companion object {
        const val ACTION_TAKEN = "com.gopinath.medreminder.ACTION_TAKEN"
        const val ACTION_SNOOZE_10 = "com.gopinath.medreminder.ACTION_SNOOZE_10"
        const val ACTION_SNOOZE_15 = "com.gopinath.medreminder.ACTION_SNOOZE_15"
        const val ACTION_SKIP = "com.gopinath.medreminder.ACTION_SKIP"
        const val ACTION_SILENCE = "com.gopinath.medreminder.ACTION_SILENCE"
    }
}

/** Re-arms alarms after reboot, app update, clock / time-zone changes and exact-alarm permission changes. */
@AndroidEntryPoint
class SystemEventReceiver : BroadcastReceiver() {
    @Inject lateinit var engine: ReminderEngine
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            "android.intent.action.QUICKBOOT_POWERON",
            -> runAsync {
                engine.reconcile(intent.action ?: "system")
                Workers.ensurePeriodic(context.applicationContext)
            }
        }
    }
}
