package com.gopinath.medreminder.reminder

import androidx.room.withTransaction
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseAuditEntity
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.NotificationEntity
import com.gopinath.medreminder.data.db.NotificationType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.domain.ScheduleGenerator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class ReconcileReport(val created: Int, val removed: Int, val retimed: Int, val markedMissed: Int, val alarmsScheduled: Int, val exact: Boolean)

/**
 * The single place that turns schedules into dose rows and alarms. It is idempotent: run it after
 * any edit, on boot, after an app update, on time / time-zone changes and periodically, and it
 * converges to the same state (one row per occurrence, one alarm per upcoming open dose).
 */
@Singleton
class ReminderEngine @Inject constructor(
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val settings: SettingsRepository,
    private val alarms: AlarmScheduler,
    private val notifier: DoseNotifier,
) {
    private val mutex = Mutex()

    /**
     * Alarms armed by this process (dose id + kind -> trigger time). Lets reconcile skip system
     * calls for alarms that are already correct; it starts empty after a reboot or process death,
     * so everything is re-armed once.
     */
    private val armed = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun arm(doseId: String, at: Long, kind: AlarmKind): Boolean {
        val key = "$doseId|$kind"
        if (armed[key] == at) return false
        alarms.schedule(doseId, at, kind)
        armed[key] = at
        return true
    }

    private fun disarmIfArmed(doseId: String) {
        if (armed.containsKey("$doseId|${AlarmKind.DOSE}") || armed.containsKey("$doseId|${AlarmKind.UPCOMING}")) cancelAll(doseId)
    }

    suspend fun reconcile(reason: String): ReconcileReport = mutex.withLock {
        val now = time.now()
        val zone = time.zone()
        val today = time.today()
        val s = settings.current()
        val medicines = db.medicineDao().getAllIncludingDeleted().associateBy { it.id }
        val schedules = db.scheduleDao().getAll()

        // 1. Desired future occurrences.
        val wanted = HashMap<String, DoseRecordEntity>()
        for (sch in schedules) {
            val med = medicines[sch.medicineId] ?: continue
            if (!sch.isActive || med.deleted || med.status != MedicineStatus.ACTIVE || med.asNeeded) continue
            ScheduleGenerator.generate(med, sch, today, today.plusDays(HORIZON_DAYS), zone, s.meals)
                .filter { it.instantMillis > now }
                .forEach { o ->
                    wanted[o.doseId] = DoseRecordEntity(
                        id = o.doseId, medicineId = med.id, scheduleId = sch.id, familyMemberId = med.familyMemberId,
                        scheduledAt = o.instantMillis, localDateTime = o.local.toString(), dosageQuantity = o.quantity, updatedAt = now,
                    )
                }
        }

        // 2. Reconcile against open future rows: re-time (zone change), remove obsolete, insert new.
        val existingFuture = db.doseDao().openFrom(now)
        var retimed = 0
        val obsolete = mutableListOf<DoseRecordEntity>()
        db.withTransaction {
            for (row in existingFuture) {
                val want = wanted[row.id]
                if (want == null) { obsolete += row; continue }
                if (want.scheduledAt != row.scheduledAt || want.dosageQuantity != row.dosageQuantity || want.familyMemberId != row.familyMemberId) {
                    db.doseDao().upsert(row.copy(scheduledAt = want.scheduledAt, dosageQuantity = want.dosageQuantity, familyMemberId = want.familyMemberId, updatedAt = now))
                    retimed++
                }
            }
            if (obsolete.isNotEmpty()) db.doseDao().deleteOpen(obsolete.map { it.id })
            // Rows that already exist (e.g. taken early) are kept untouched by IGNORE.
            db.doseDao().insertIgnore(wanted.values.toList())
        }
        obsolete.forEach { cancelAll(it.id) }
        val created = wanted.size - existingFuture.count { it.id in wanted }

        // 3. Missed-dose detection for open doses past their grace period.
        val missedDelay = s.missedDelayMinutes * 60_000L
        val open = db.doseDao().allOpen()
        val newlyMissed = mutableListOf<DoseRecordEntity>()
        db.withTransaction {
            for (d in open) {
                val due = d.snoozedUntil ?: d.scheduledAt
                if (due + missedDelay < now) {
                    db.doseDao().upsert(d.copy(status = DoseStatus.MISSED, updatedAt = now))
                    db.doseDao().insertAudit(DoseAuditEntity(Ids.new(), d.id, d.status, DoseStatus.MISSED, "MedReminder", now, "Not recorded within ${s.missedDelayMinutes} min"))
                    newlyMissed += d
                }
            }
        }
        if (newlyMissed.isNotEmpty()) {
            newlyMissed.forEach { cancelAll(it.id) }
            val items = newlyMissed.mapNotNull { db.doseDao().getItem(it.id) }
            items.forEach { item ->
                db.notificationDao().insert(
                    NotificationEntity("missed-${item.dose.id}", db.userDao().get()?.id ?: "", item.dose.familyMemberId, item.dose.medicineId,
                        NotificationType.MISSED_DOSE, "Missed: ${item.medicineName}", "${Fmt.dose(item.dose.dosageQuantity, item.dosageUnit)} for ${item.memberName}, scheduled ${Fmt.time(item.dose.scheduledAt, s.use24h)}", now),
                )
            }
            // Only interrupt for doses that went missed recently, not a backlog after a long power-off.
            notifier.showMissed(items.filter { now - it.dose.scheduledAt < 12 * 3_600_000L }, s)
        }

        // 4. Alarms for open doses within the alarm window; late notification for any we never showed.
        val reminderOff = schedules.filter { !it.reminderEnabled }.map { it.id }.toSet()
        // Profiles shared with this user are tracked here, but the owner's device rings for them.
        val sharedMembers = db.familyDao().getAll().filter { it.isShared }.map { it.id }.toSet()
        var scheduled = 0
        val stillOpen = db.doseDao().allOpen()
        for (d in stillOpen) {
            val effective = d.snoozedUntil ?: d.scheduledAt
            if (d.scheduleId in reminderOff || d.familyMemberId in sharedMembers) { disarmIfArmed(d.id); continue }
            when {
                effective > now && effective <= now + ALARM_WINDOW_MS -> {
                    arm(d.id, effective, AlarmKind.DOSE); scheduled++
                    if (s.upcomingLeadMinutes > 0 && d.snoozedUntil == null) {
                        val lead = effective - s.upcomingLeadMinutes * 60_000L
                        if (lead > now) arm(d.id, lead, AlarmKind.UPCOMING)
                    }
                }
                effective <= now && (d.notifiedAt == null || d.notifiedAt < effective) -> {
                    // Alarm was lost (device off, app killed before reboot): notify now, once.
                    db.doseDao().getItem(d.id)?.let { notifier.showDose(it, s, late = now - effective > 2 * 60_000L) }
                    db.doseDao().upsert(d.copy(notifiedAt = now))
                }
            }
        }

        reconcileAppointments(now, s)

        db.notificationDao().deleteOlderThan(now - 90L * 24 * 3_600_000L)
        ReconcileReport(created.coerceAtLeast(0), obsolete.size, retimed, newlyMissed.size, scheduled, alarms.canScheduleExact())
    }

    /** Called when an alarm fires. Shows the notification only if the dose still needs action. */
    suspend fun onAlarm(doseId: String, kind: AlarmKind) {
        val item = db.doseDao().getItem(doseId) ?: return
        val d = item.dose
        if (!d.status.isOpen) return
        // An alarm armed before reminders were switched off or the profile became shared: stay quiet.
        if (item.reminderEnabled == false || db.familyDao().get(d.familyMemberId)?.isShared == true) return
        val s = settings.current()
        if (kind == AlarmKind.UPCOMING) { if (s.upcomingLeadMinutes > 0) notifier.showUpcoming(item, s); return }
        val effective = d.snoozedUntil ?: d.scheduledAt
        if (d.notifiedAt != null && d.notifiedAt >= effective) return // already shown for this occurrence
        notifier.showDose(item, s, late = time.now() - effective > 5 * 60_000L)
        db.doseDao().upsert(d.copy(notifiedAt = time.now()))
        db.notificationDao().insert(
            NotificationEntity("reminder-${d.id}-${effective}", db.userDao().get()?.id ?: "", d.familyMemberId, d.medicineId, NotificationType.MEDICINE_REMINDER,
                "Medicine time: ${item.medicineName}", "${Fmt.dose(d.dosageQuantity, item.dosageUnit)} for ${item.memberName} at ${Fmt.time(d.scheduledAt, s.use24h)}", time.now()),
        )
    }

    /** Arms appointment reminders due within the alarm window; shows any that were missed while the phone was off. */
    private suspend fun reconcileAppointments(now: Long, s: com.gopinath.medreminder.data.prefs.AppSettings) {
        for (a in db.appointmentDao().upcoming(now)) {
            val at = a.remindAt ?: continue
            if (a.notifiedAt != null) continue
            when {
                at > now && at <= now + ALARM_WINDOW_MS -> arm(a.id, at, AlarmKind.APPOINTMENT)
                at <= now -> showAppointment(a, s)
            }
        }
    }

    suspend fun onAppointmentAlarm(appointmentId: String) {
        val a = db.appointmentDao().get(appointmentId) ?: return
        armed.remove("$appointmentId|${AlarmKind.APPOINTMENT}")
        if (a.status != com.gopinath.medreminder.data.db.AppointmentStatus.UPCOMING || a.notifiedAt != null || a.startsAt <= time.now()) return
        showAppointment(a, settings.current())
    }

    private suspend fun showAppointment(a: com.gopinath.medreminder.data.db.AppointmentEntity, s: com.gopinath.medreminder.data.prefs.AppSettings) {
        val now = time.now()
        val who = db.familyDao().get(a.familyMemberId)?.name
        val whenText = "${if (time.zoned(a.startsAt).toLocalDate() == time.today()) "Today" else Fmt.dateOfMillis(a.startsAt, time.zone())} at ${Fmt.time(a.startsAt, s.use24h, time.zone())}"
        val title = "Appointment: ${a.doctorName}"
        val body = listOfNotNull(whenText, a.place, who?.let { "For $it" }).joinToString(" · ")
        db.appointmentDao().upsert(a.copy(notifiedAt = now))
        db.notificationDao().insert(NotificationEntity("appt-${a.id}-${a.startsAt}", db.userDao().get()?.id ?: "", a.familyMemberId, null, NotificationType.APPOINTMENT, title, body, now))
        notifier.showAlert("appt-${a.id}", AndroidDoseNotifier.CH_APPOINTMENTS, if (s.hideNamesOnLockScreen) "Doctor appointment" else title, body, s)
    }

    /** Cancels an appointment's reminder (after an edit, cancel or delete). */
    fun cancelAppointment(appointmentId: String) {
        armed.remove("$appointmentId|${AlarmKind.APPOINTMENT}")
        alarms.cancel(appointmentId, AlarmKind.APPOINTMENT)
    }

    fun armSnooze(doseId: String, until: Long) { arm(doseId, until, AlarmKind.DOSE) }

    fun cancelAll(doseId: String) {
        armed.remove("$doseId|${AlarmKind.DOSE}")
        armed.remove("$doseId|${AlarmKind.UPCOMING}")
        alarms.cancel(doseId, AlarmKind.DOSE)
        alarms.cancel(doseId, AlarmKind.UPCOMING)
        notifier.cancelDose(doseId)
    }

    companion object {
        /** Dose rows are generated this many days ahead. */
        const val HORIZON_DAYS = 14L
        /** Alarms are armed for doses due within this window; the periodic worker tops it up. */
        const val ALARM_WINDOW_MS = 48L * 3_600_000L
    }
}
