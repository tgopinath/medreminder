package com.gopinath.medreminder.data.db

import androidx.room.Embedded
import androidx.room.Relation

/** A dose joined with the bits of its medicine / member / schedule the UI shows. */
data class DoseItem(
    @Embedded val dose: DoseRecordEntity,
    val medicineName: String,
    val strength: String?,
    val dosageUnit: DosageUnit,
    val medicineType: MedicineType,
    val instructions: String?,
    val photoPath: String?,
    val memberName: String,
    val memberColor: Int,
    val foodInstruction: FoodInstruction?,
    val customInstruction: String?,
    val reminderEnabled: Boolean?,
)

data class MedicineWithDetails(
    @Embedded val medicine: MedicineEntity,
    @Relation(parentColumn = "familyMemberId", entityColumn = "id") val member: FamilyMemberEntity?,
    @Relation(parentColumn = "id", entityColumn = "medicineId") val schedules: List<MedicineScheduleEntity>,
    @Relation(parentColumn = "id", entityColumn = "medicineId") val inventory: MedicineInventoryEntity?,
)

data class InventoryItem(
    @Embedded val inventory: MedicineInventoryEntity,
    val medicineName: String,
    val medicineStatus: MedicineStatus,
    val familyMemberId: String,
    val memberName: String,
    val strength: String?,
)
