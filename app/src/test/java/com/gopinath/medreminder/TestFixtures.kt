package com.gopinath.medreminder

import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DosageUnit
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.MedicineType
import com.gopinath.medreminder.data.db.ScheduleType
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.reminder.AlarmKind
import com.gopinath.medreminder.reminder.AlarmScheduler
import com.gopinath.medreminder.reminder.DoseNotifier
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class FakeTime(var nowMillis: Long, var zoneId: ZoneId = ZoneId.of("Asia/Kolkata")) : TimeProvider {
    override fun now() = nowMillis
    override fun zone() = zoneId
    fun set(local: LocalDateTime) { nowMillis = local.atZone(zoneId).toInstant().toEpochMilli() }
    fun advanceMinutes(m: Long) { nowMillis += m * 60_000 }
    companion object { fun at(local: LocalDateTime, zone: ZoneId = ZoneId.of("Asia/Kolkata")) = FakeTime(local.atZone(zone).toInstant().toEpochMilli(), zone) }
}

class FakeAlarms(var exact: Boolean = true) : AlarmScheduler {
    val scheduled = linkedMapOf<Pair<String, AlarmKind>, Long>()
    var scheduleCalls = 0
    override fun schedule(doseId: String, triggerAtMillis: Long, kind: AlarmKind): Boolean { scheduled[doseId to kind] = triggerAtMillis; scheduleCalls++; return exact }
    override fun cancel(doseId: String, kind: AlarmKind) { scheduled.remove(doseId to kind) }
    override fun canScheduleExact() = exact
    fun doseAlarms() = scheduled.filterKeys { it.second == AlarmKind.DOSE }
}

class FakeNotifier : DoseNotifier {
    val shown = mutableListOf<String>()
    val late = mutableListOf<String>()
    val missedBatches = mutableListOf<List<String>>()
    val cancelled = mutableListOf<String>()
    override fun showDose(item: DoseItem, settings: AppSettings, late: Boolean) { shown += item.dose.id; if (late) this.late += item.dose.id }
    override fun showUpcoming(item: DoseItem, settings: AppSettings) {}
    override fun showMissed(items: List<DoseItem>, settings: AppSettings) { missedBatches += items.map { it.dose.id } }
    val alerts = mutableListOf<String>()
    override fun showAlert(key: String, channel: String, title: String, body: String, settings: AppSettings) { alerts += key }
    override fun cancelDose(doseId: String) { cancelled += doseId }
    override fun notificationsAllowed() = true
}

object Samples {
    fun medicine(id: String = "m1", memberId: String = "self", start: LocalDate, end: LocalDate? = null) = MedicineEntity(
        id = id, familyMemberId = memberId, medicineName = "Paracetamol", medicineType = MedicineType.TABLET, strength = "500 mg",
        dosageQuantity = 1.0, dosageUnit = DosageUnit.TABLET, startDate = start.toEpochDay(), endDate = end?.toEpochDay(), createdAt = 0, updatedAt = 0,
    )

    fun schedule(
        id: String = "s1", medicineId: String = "m1", type: ScheduleType = ScheduleType.TWICE_DAILY, times: String = "08:00,20:00", start: LocalDate,
        end: LocalDate? = null, days: String = "", hours: Int? = null, everyDays: Int? = null, qty: Double = 1.0,
    ) = MedicineScheduleEntity(id, medicineId, type, times, days, hours, everyDays, qty, start.toEpochDay(), end?.toEpochDay(), updatedAt = 0)
}
