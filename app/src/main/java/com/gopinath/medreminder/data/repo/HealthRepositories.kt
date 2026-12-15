package com.gopinath.medreminder.data.repo

import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.AppointmentEntity
import com.gopinath.medreminder.data.db.AppointmentStatus
import com.gopinath.medreminder.data.db.DiaryEntryEntity
import com.gopinath.medreminder.data.db.HealthLogEntity
import com.gopinath.medreminder.data.db.HealthLogType
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.domain.HealthInput
import com.gopinath.medreminder.reminder.ReminderEngine
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** BP, blood sugar and weight readings plus the mood and symptom diary. Kept on this device only. */
@Singleton
class HealthRepository @Inject constructor(private val db: MedDatabase, private val time: TimeProvider) {
    fun logs(memberId: String, type: HealthLogType): Flow<List<HealthLogEntity>> = db.healthDao().observe(memberId, type)
    fun diary(memberId: String): Flow<List<DiaryEntryEntity>> = db.healthDao().observeDiary(memberId)

    suspend fun addLog(memberId: String, type: HealthLogType, measuredAt: Long, v1: Double?, v2: Double?, v3: Double?, context: String?, notes: String?) {
        HealthInput.validate(type, v1, v2, v3)?.let { throw IllegalArgumentException(it) }
        val now = time.now()
        db.healthDao().upsert(
            HealthLogEntity(Ids.new(), memberId, type, measuredAt, v1!!, v2, v3, context, notes?.trim()?.ifBlank { null }, createdAt = now, updatedAt = now),
        )
    }

    suspend fun deleteLog(id: String) = db.healthDao().delete(id)

    suspend fun addDiary(memberId: String, at: Long, mood: Int?, symptoms: List<String>, notes: String?) {
        require(mood != null || symptoms.isNotEmpty() || !notes.isNullOrBlank()) { "Pick a mood, a symptom or write a note." }
        val now = time.now()
        db.healthDao().upsertDiary(
            DiaryEntryEntity(Ids.new(), memberId, at, mood?.coerceIn(1, 5), symptoms.map { it.trim().replace(",", " ") }.filter { it.isNotEmpty() }.distinct().joinToString(","),
                notes?.trim()?.ifBlank { null }, createdAt = now, updatedAt = now),
        )
    }

    suspend fun deleteDiary(id: String) = db.healthDao().deleteDiary(id)
}

/** Doctor appointments with an optional reminder before each one. */
@Singleton
class AppointmentRepository @Inject constructor(private val db: MedDatabase, private val time: TimeProvider, private val engine: ReminderEngine) {
    val all: Flow<List<AppointmentEntity>> = db.appointmentDao().observeAll()
    suspend fun get(id: String) = db.appointmentDao().get(id)

    suspend fun save(existing: AppointmentEntity?, memberId: String, doctor: String, reason: String?, place: String?, startsAt: Long, remindMinutesBefore: Int?, notes: String?): String {
        require(doctor.isNotBlank()) { "Enter the doctor or clinic." }
        val now = time.now()
        val id = existing?.id ?: Ids.new()
        // A new time or reminder means the reminder should fire again.
        val retimed = existing == null || existing.startsAt != startsAt || existing.remindMinutesBefore != remindMinutesBefore
        db.appointmentDao().upsert(
            AppointmentEntity(
                id = id, familyMemberId = memberId, doctorName = doctor.trim(), reason = reason?.trim()?.ifBlank { null }, place = place?.trim()?.ifBlank { null },
                startsAt = startsAt, remindMinutesBefore = remindMinutesBefore, notes = notes?.trim()?.ifBlank { null },
                status = existing?.status ?: AppointmentStatus.UPCOMING, notifiedAt = if (retimed) null else existing?.notifiedAt,
                createdAt = existing?.createdAt ?: now, updatedAt = now,
            ),
        )
        engine.cancelAppointment(id)
        engine.reconcile("appointment-saved")
        return id
    }

    suspend fun setStatus(id: String, status: AppointmentStatus) {
        val a = db.appointmentDao().get(id) ?: return
        db.appointmentDao().upsert(a.copy(status = status, updatedAt = time.now()))
        engine.cancelAppointment(id)
        engine.reconcile("appointment-${status.name.lowercase()}")
    }

    suspend fun delete(id: String) {
        db.appointmentDao().delete(id)
        engine.cancelAppointment(id)
    }
}
