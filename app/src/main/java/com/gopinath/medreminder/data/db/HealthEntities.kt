package com.gopinath.medreminder.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Health records added in schema v2. They stay on this device (they aren't synced) and are only
 * shared when the user exports a doctor report.
 */

/**
 * One reading. Blood pressure uses value1 = systolic, value2 = diastolic, value3 = pulse (optional).
 * Blood sugar uses value1 = mg/dL and [context] = a [SugarContext] name. Weight uses value1 = kg.
 */
@Entity(tableName = "health_logs", indices = [Index("familyMemberId"), Index("measuredAt")])
data class HealthLogEntity(
    @PrimaryKey val id: String,
    val familyMemberId: String,
    val type: HealthLogType,
    val measuredAt: Long,
    val value1: Double,
    val value2: Double? = null,
    val value3: Double? = null,
    val context: String? = null,
    val notes: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val sugarContext: SugarContext? get() = context?.let { c -> SugarContext.entries.firstOrNull { it.name == c } }
}

/** A mood and symptom diary entry. Mood is 1 (very low) to 5 (very good), or null if not recorded. */
@Entity(tableName = "diary_entries", indices = [Index("familyMemberId"), Index("entryAt")])
data class DiaryEntryEntity(
    @PrimaryKey val id: String,
    val familyMemberId: String,
    val entryAt: Long,
    val mood: Int? = null,
    /** Comma separated symptom labels, e.g. "Headache,Tiredness". */
    val symptoms: String = "",
    val notes: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val symptomList: List<String> get() = symptoms.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

@Entity(tableName = "appointments", indices = [Index("familyMemberId"), Index("startsAt")])
data class AppointmentEntity(
    @PrimaryKey val id: String,
    val familyMemberId: String,
    val doctorName: String,
    val reason: String? = null,
    val place: String? = null,
    val startsAt: Long,
    /** Remind this many minutes before; null means no reminder. */
    val remindMinutesBefore: Int? = null,
    val notes: String? = null,
    val status: AppointmentStatus = AppointmentStatus.UPCOMING,
    /** When the reminder was shown, so a restored alarm never reminds twice. */
    val notifiedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val remindAt: Long? get() = remindMinutesBefore?.let { startsAt - it * 60_000L }
}
