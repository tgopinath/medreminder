package com.gopinath.medreminder.sync

import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.DosageUnit
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedicineCategory
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineInventoryEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineType
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.db.ScheduleType

/** Explicit Firestore field maps (no reflection) so security rules can validate exact fields. Photos stay on-device. */
object Mappers {
    private fun Map<String, Any?>.str(k: String) = this[k] as? String
    private fun Map<String, Any?>.long(k: String) = (this[k] as? Number)?.toLong()
    private fun Map<String, Any?>.dbl(k: String) = (this[k] as? Number)?.toDouble()
    private fun Map<String, Any?>.bool(k: String) = this[k] as? Boolean
    private inline fun <reified E : Enum<E>> Map<String, Any?>.enum(k: String, def: E): E = str(k)?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: def

    fun member(m: FamilyMemberEntity) = mapOf(
        "id" to m.id, "ownerUserId" to m.ownerUserId, "name" to m.name, "relationship" to m.relationship.name,
        "dateOfBirth" to m.dateOfBirth, "colorIndex" to m.colorIndex, "deleted" to m.deleted, "createdAt" to m.createdAt, "updatedAt" to m.updatedAt,
    )
    fun member(d: Map<String, Any?>, shared: Boolean, role: FamilyRole) = FamilyMemberEntity(
        id = d.str("id")!!, ownerUserId = d.str("ownerUserId") ?: "", name = d.str("name") ?: "", relationship = d.enum("relationship", Relationship.OTHER),
        dateOfBirth = d.long("dateOfBirth"), colorIndex = d.long("colorIndex")?.toInt() ?: 0, myRole = role, isShared = shared,
        deleted = d.bool("deleted") ?: false, createdAt = d.long("createdAt") ?: 0, updatedAt = d.long("updatedAt") ?: 0,
    )

    fun medicine(m: MedicineEntity) = mapOf(
        "id" to m.id, "familyMemberId" to m.familyMemberId, "medicineName" to m.medicineName, "genericName" to m.genericName, "category" to m.category.name,
        "medicineType" to m.medicineType.name, "strength" to m.strength, "dosageQuantity" to m.dosageQuantity, "dosageUnit" to m.dosageUnit.name,
        "instructions" to m.instructions, "startDate" to m.startDate, "endDate" to m.endDate, "prescribedBy" to m.prescribedBy, "notes" to m.notes,
        "status" to m.status.name, "deleted" to m.deleted, "createdAt" to m.createdAt, "updatedAt" to m.updatedAt,
        "asNeeded" to m.asNeeded, "prnMinGapMinutes" to m.prnMinGapMinutes, "prnMaxPer24h" to m.prnMaxPer24h,
    )
    fun medicine(d: Map<String, Any?>) = MedicineEntity(
        id = d.str("id")!!, familyMemberId = d.str("familyMemberId")!!, medicineName = d.str("medicineName") ?: "", genericName = d.str("genericName"),
        category = d.enum("category", MedicineCategory.GENERAL), medicineType = d.enum("medicineType", MedicineType.OTHER), strength = d.str("strength"),
        dosageQuantity = d.dbl("dosageQuantity") ?: 1.0, dosageUnit = d.enum("dosageUnit", DosageUnit.OTHER), instructions = d.str("instructions"),
        startDate = d.long("startDate") ?: 0, endDate = d.long("endDate"), prescribedBy = d.str("prescribedBy"), notes = d.str("notes"),
        status = d.enum("status", MedicineStatus.ACTIVE), deleted = d.bool("deleted") ?: false, createdAt = d.long("createdAt") ?: 0, updatedAt = d.long("updatedAt") ?: 0,
        asNeeded = d.bool("asNeeded") ?: false, prnMinGapMinutes = d.long("prnMinGapMinutes")?.toInt(), prnMaxPer24h = d.long("prnMaxPer24h")?.toInt(),
    )

    fun schedule(s: MedicineScheduleEntity) = mapOf(
        "id" to s.id, "medicineId" to s.medicineId, "scheduleType" to s.scheduleType.name, "reminderTimes" to s.reminderTimes, "selectedDays" to s.selectedDays,
        "intervalHours" to s.intervalHours, "intervalDays" to s.intervalDays, "dosageQuantity" to s.dosageQuantity, "startDate" to s.startDate, "endDate" to s.endDate,
        "foodInstruction" to s.foodInstruction.name, "customInstruction" to s.customInstruction, "reminderEnabled" to s.reminderEnabled, "isActive" to s.isActive, "updatedAt" to s.updatedAt,
    )
    fun schedule(d: Map<String, Any?>) = MedicineScheduleEntity(
        id = d.str("id")!!, medicineId = d.str("medicineId")!!, scheduleType = d.enum("scheduleType", ScheduleType.ONCE_DAILY), reminderTimes = d.str("reminderTimes") ?: "",
        selectedDays = d.str("selectedDays") ?: "", intervalHours = d.long("intervalHours")?.toInt(), intervalDays = d.long("intervalDays")?.toInt(),
        dosageQuantity = d.dbl("dosageQuantity") ?: 1.0, startDate = d.long("startDate") ?: 0, endDate = d.long("endDate"),
        foodInstruction = d.enum("foodInstruction", FoodInstruction.NONE), customInstruction = d.str("customInstruction"),
        reminderEnabled = d.bool("reminderEnabled") ?: true, isActive = d.bool("isActive") ?: true, updatedAt = d.long("updatedAt") ?: 0,
    )

    fun dose(r: DoseRecordEntity) = mapOf(
        "id" to r.id, "medicineId" to r.medicineId, "scheduleId" to r.scheduleId, "familyMemberId" to r.familyMemberId, "scheduledAt" to r.scheduledAt,
        "localDateTime" to r.localDateTime, "dosageQuantity" to r.dosageQuantity, "status" to r.status.name, "actualTakenAt" to r.actualTakenAt,
        "recordedBy" to r.recordedBy, "snoozedUntil" to r.snoozedUntil, "notes" to r.notes, "stockDeducted" to r.stockDeducted, "updatedAt" to r.updatedAt,
    )
    fun dose(d: Map<String, Any?>) = DoseRecordEntity(
        id = d.str("id")!!, medicineId = d.str("medicineId")!!, scheduleId = d.str("scheduleId") ?: "", familyMemberId = d.str("familyMemberId")!!,
        scheduledAt = d.long("scheduledAt") ?: 0, localDateTime = d.str("localDateTime") ?: "", dosageQuantity = d.dbl("dosageQuantity") ?: 1.0,
        status = d.enum("status", DoseStatus.PENDING), actualTakenAt = d.long("actualTakenAt"), recordedBy = d.str("recordedBy"),
        snoozedUntil = d.long("snoozedUntil"), notes = d.str("notes"), stockDeducted = d.dbl("stockDeducted") ?: 0.0, updatedAt = d.long("updatedAt") ?: 0,
    )

    fun inventory(i: MedicineInventoryEntity) = mapOf(
        "id" to i.id, "medicineId" to i.medicineId, "currentQuantity" to i.currentQuantity, "unit" to i.unit.name, "lowStockThreshold" to i.lowStockThreshold,
        "dailyConsumptionOverride" to i.dailyConsumptionOverride, "expiryDate" to i.expiryDate, "purchaseDate" to i.purchaseDate, "batchNumber" to i.batchNumber,
        "refillReminderDate" to i.refillReminderDate, "lastConfirmedAt" to i.lastConfirmedAt, "lastConfirmedQuantity" to i.lastConfirmedQuantity, "updatedAt" to i.updatedAt,
    )
    fun inventory(d: Map<String, Any?>) = MedicineInventoryEntity(
        id = d.str("id")!!, medicineId = d.str("medicineId")!!, currentQuantity = d.dbl("currentQuantity") ?: 0.0, unit = d.enum("unit", DosageUnit.OTHER),
        lowStockThreshold = d.dbl("lowStockThreshold") ?: 0.0, dailyConsumptionOverride = d.dbl("dailyConsumptionOverride"), expiryDate = d.long("expiryDate"),
        purchaseDate = d.long("purchaseDate"), batchNumber = d.str("batchNumber"), refillReminderDate = d.long("refillReminderDate"),
        lastConfirmedAt = d.long("lastConfirmedAt"), lastConfirmedQuantity = d.dbl("lastConfirmedQuantity"), updatedAt = d.long("updatedAt") ?: 0,
    )
}
