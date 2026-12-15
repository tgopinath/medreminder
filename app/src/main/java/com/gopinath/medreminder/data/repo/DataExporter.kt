package com.gopinath.medreminder.data.repo

import android.content.Context
import android.net.Uri
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.MedDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** User-initiated exports through the system file picker. Nothing leaves the device otherwise. */
@Singleton
class DataExporter @Inject constructor(@ApplicationContext private val context: Context, private val db: MedDatabase, private val time: TimeProvider) {

    /** Full personal data export (free for everyone, part of user data rights). */
    suspend fun exportAllJson(uri: Uri) {
        fun v(x: Any?) = when (x) { null -> JsonNull; is Number -> JsonPrimitive(x); is Boolean -> JsonPrimitive(x); else -> JsonPrimitive(x.toString()) }
        fun obj(pairs: List<Pair<String, Any?>>) = JsonObject(pairs.associate { it.first to v(it.second) })
        val root = buildJsonObject {
            put("exportedAt", Instant.ofEpochMilli(time.now()).toString())
            put("app", "MedReminder")
            put("user", db.userDao().get()?.let { obj(listOf("name" to it.name, "email" to it.email, "createdAt" to it.createdAt)) } ?: JsonNull)
            put("familyMembers", JsonArray(db.familyDao().getAll().map { obj(listOf("id" to it.id, "name" to it.name, "relationship" to it.relationship, "dateOfBirth" to it.dateOfBirth, "contact" to it.contact)) }))
            put("medicines", JsonArray(db.medicineDao().getAllIncludingDeleted().map { m ->
                obj(listOf("id" to m.id, "familyMemberId" to m.familyMemberId, "name" to m.medicineName, "genericName" to m.genericName, "type" to m.medicineType, "strength" to m.strength,
                    "dosage" to m.dosageQuantity, "unit" to m.dosageUnit, "instructions" to m.instructions, "startDate" to m.startDate, "endDate" to m.endDate,
                    "prescribedBy" to m.prescribedBy, "notes" to m.notes, "status" to m.status, "deleted" to m.deleted,
                    "asNeeded" to m.asNeeded, "prnMinGapMinutes" to m.prnMinGapMinutes, "prnMaxPer24h" to m.prnMaxPer24h))
            }))
            put("schedules", JsonArray(db.scheduleDao().getAll().map { s ->
                obj(listOf("id" to s.id, "medicineId" to s.medicineId, "type" to s.scheduleType, "times" to s.reminderTimes, "days" to s.selectedDays, "intervalHours" to s.intervalHours,
                    "intervalDays" to s.intervalDays, "food" to s.foodInstruction, "active" to s.isActive))
            }))
            put("doses", JsonArray(db.doseDao().between(0, Long.MAX_VALUE).map { d ->
                obj(listOf("id" to d.id, "medicineId" to d.medicineId, "scheduledAt" to Instant.ofEpochMilli(d.scheduledAt).toString(), "status" to d.status,
                    "takenAt" to d.actualTakenAt?.let { Instant.ofEpochMilli(it).toString() }, "recordedBy" to d.recordedBy))
            }))
            put("inventory", JsonArray(db.inventoryDao().getAll().map { i -> obj(listOf("medicineId" to i.medicineId, "quantity" to i.currentQuantity, "unit" to i.unit, "expiryDate" to i.expiryDate, "batch" to i.batchNumber)) }))
            put("healthLogs", JsonArray(db.healthDao().getAll().map { l ->
                obj(listOf("id" to l.id, "familyMemberId" to l.familyMemberId, "type" to l.type, "measuredAt" to Instant.ofEpochMilli(l.measuredAt).toString(),
                    "value1" to l.value1, "value2" to l.value2, "value3" to l.value3, "context" to l.context, "notes" to l.notes))
            }))
            put("diary", JsonArray(db.healthDao().getAllDiary().map { e ->
                obj(listOf("id" to e.id, "familyMemberId" to e.familyMemberId, "entryAt" to Instant.ofEpochMilli(e.entryAt).toString(), "mood" to e.mood, "symptoms" to e.symptoms, "notes" to e.notes))
            }))
            put("appointments", JsonArray(db.appointmentDao().getAll().map { a ->
                obj(listOf("id" to a.id, "familyMemberId" to a.familyMemberId, "doctor" to a.doctorName, "reason" to a.reason, "place" to a.place,
                    "startsAt" to Instant.ofEpochMilli(a.startsAt).toString(), "remindMinutesBefore" to a.remindMinutesBefore, "status" to a.status, "notes" to a.notes))
            }))
        }
        write(uri, Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), root))
    }

    /** Medication history as CSV (Premium). */
    suspend fun exportHistoryCsv(uri: Uri, from: Long, to: Long) {
        val meds = db.medicineDao().getAllIncludingDeleted().associateBy { it.id }
        val members = db.familyDao().getAll().associateBy { it.id }
        val zone = time.zone()
        val sb = StringBuilder("Date,Time,Member,Medicine,Strength,Dose,Status,Taken at,Recorded by\n")
        db.doseDao().between(from, to).filter { it.scheduledAt <= time.now() }.sortedBy { it.scheduledAt }.forEach { d ->
            val m = meds[d.medicineId]
            val at = Instant.ofEpochMilli(d.scheduledAt).atZone(zone)
            val row = listOf(at.toLocalDate().toString(), at.toLocalTime().withNano(0).toString(), members[d.familyMemberId]?.name ?: "", m?.medicineName ?: "", m?.strength ?: "",
                "${d.dosageQuantity} ${m?.dosageUnit?.label ?: ""}", d.status.label, d.actualTakenAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().withNano(0).toString() } ?: "", d.recordedBy ?: "")
            sb.append(row.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" }).append('\n')
        }
        write(uri, sb.toString())
    }

    /**
     * Doctor report as a PDF: adherence, current medicines, as-needed use, health logs, diary and
     * upcoming appointments for one profile (or everyone) over [from]..[to].
     */
    suspend fun exportDoctorPdf(uri: Uri, memberId: String?, from: java.time.LocalDate, to: java.time.LocalDate) {
        val zone = time.zone()
        val members = db.familyDao().getAll().filter { memberId == null || it.id == memberId }
        val meds = db.medicineDao().getAllIncludingDeleted()
        val schedules = db.scheduleDao().getAll().filter { it.isActive }.groupBy { it.medicineId }
        val reportMembers = members.map { m ->
            com.gopinath.medreminder.domain.ReportMember(m, meds.filter { it.familyMemberId == m.id }.map { it to schedules[it.id].orEmpty() })
        }
        val start = time.startOfDay(from)
        val end = time.startOfDay(to.plusDays(1))
        val model = com.gopinath.medreminder.domain.DoctorReportBuilder.build(
            members = reportMembers, from = from, to = to,
            // Streaks look back further than the report period.
            doses = db.doseDao().between(minOf(start, time.startOfDay(to.minusDays(365))), end),
            logs = db.healthDao().between(start, end), diary = db.healthDao().diaryBetween(start, end),
            appointments = db.appointmentDao().getAll(), now = time.now(), zone = zone,
            scheduleText = { m, s -> com.gopinath.medreminder.domain.ScheduleText.describe(m, s, use24h = true) },
        )
        context.contentResolver.openOutputStream(uri, "wt")?.use { DoctorReportPdf.write(model, it) } ?: error("Couldn't open the file for writing.")
    }

    private fun write(uri: Uri, text: String) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("Couldn't open the file for writing.")
    }
}
