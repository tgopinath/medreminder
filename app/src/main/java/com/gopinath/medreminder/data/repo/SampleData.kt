package com.gopinath.medreminder.data.repo

import androidx.room.withTransaction
import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.DosageUnit
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.MedicineCategory
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineInventoryEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.MedicineType
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.db.ScheduleType
import com.gopinath.medreminder.data.db.StockTransactionEntity
import com.gopinath.medreminder.data.db.StockTransactionType
import com.gopinath.medreminder.domain.ScheduleGenerator
import javax.inject.Inject
import javax.inject.Singleton

/** Realistic demo data for development builds (never seeded in release builds). */
@Singleton
class SampleData @Inject constructor(private val db: MedDatabase, private val time: TimeProvider, private val session: UserSession) {

    suspend fun seed() {
        val user = session.current()
        val self = session.ensureSelfProfile(user)
        val now = time.now()
        val today = time.today()
        val mother = FamilyMemberEntity("demo-mother", user.id, "Lakshmi", Relationship.MOTHER, dateOfBirth = today.minusYears(64).toEpochDay(), colorIndex = 1, createdAt = now, updatedAt = now)
        val father = FamilyMemberEntity("demo-father", user.id, "Raman", Relationship.FATHER, dateOfBirth = today.minusYears(68).toEpochDay(), colorIndex = 2, createdAt = now, updatedAt = now)

        data class Seed(val member: FamilyMemberEntity, val name: String, val generic: String?, val cat: MedicineCategory, val type: MedicineType, val strength: String,
                        val qty: Double, val unit: DosageUnit, val sType: ScheduleType, val times: String, val food: FoodInstruction, val stock: Double, val threshold: Double,
                        val expiryDays: Long, val instructions: String?, val endDays: Long? = null, val days: String = "")

        val seeds = listOf(
            Seed(self, "Vitamin D3", "Cholecalciferol", MedicineCategory.VITAMIN, MedicineType.TABLET, "1000 IU", 1.0, DosageUnit.TABLET, ScheduleType.ONCE_DAILY, "09:00", FoodInstruction.AFTER_FOOD, 8.0, 5.0, 200, "Take with breakfast"),
            Seed(self, "Paracetamol", "Acetaminophen", MedicineCategory.PAIN_FEVER, MedicineType.TABLET, "500 mg", 1.0, DosageUnit.TABLET, ScheduleType.TWICE_DAILY, "08:00,20:00", FoodInstruction.AFTER_FOOD, 14.0, 4.0, 400, null, endDays = 4),
            Seed(mother, "Metformin", "Metformin hydrochloride", MedicineCategory.DIABETES, MedicineType.TABLET, "500 mg", 1.0, DosageUnit.TABLET, ScheduleType.TWICE_DAILY, "08:30,20:30", FoodInstruction.WITH_FOOD, 40.0, 10.0, 300, null),
            Seed(mother, "Amlodipine", null, MedicineCategory.HEART, MedicineType.TABLET, "5 mg", 1.0, DosageUnit.TABLET, ScheduleType.ONCE_DAILY, "08:00", FoodInstruction.NONE, 6.0, 7.0, 20, null),
            Seed(father, "Atorvastatin", null, MedicineCategory.HEART, MedicineType.TABLET, "10 mg", 1.0, DosageUnit.TABLET, ScheduleType.ONCE_DAILY, "21:00", FoodInstruction.AFTER_FOOD, 25.0, 7.0, 500, "Avoid grapefruit juice"),
            Seed(father, "Timolol eye drops", "Timolol maleate", MedicineCategory.OTHER, MedicineType.DROPS, "0.5%", 1.0, DosageUnit.DROPS, ScheduleType.SPECIFIC_DAYS, "07:30,19:30", FoodInstruction.NONE, 90.0, 20.0, -5, "One drop in each eye", days = "1,2,3,4,5,6,7"),
        )

        db.withTransaction {
            db.familyDao().upsert(mother)
            db.familyDao().upsert(father)
            seeds.forEachIndexed { i, s ->
                val medId = "demo-med-$i"
                val start = today.minusDays(10).toEpochDay()
                val med = MedicineEntity(medId, s.member.id, s.name, s.generic, s.cat, s.type, s.strength, s.qty, s.unit, s.instructions, start,
                    s.endDays?.let { today.plusDays(it).toEpochDay() }, if (i % 2 == 0) "Dr. Anand" else null, null, createdAt = now, updatedAt = now)
                val sch = MedicineScheduleEntity("demo-sch-$i", medId, s.sType, s.times, s.days, dosageQuantity = s.qty, startDate = start, endDate = med.endDate, foodInstruction = s.food, updatedAt = now)
                db.medicineDao().upsert(med)
                db.scheduleDao().upsert(sch)
                db.inventoryDao().upsert(MedicineInventoryEntity("demo-inv-$i", medId, s.stock, s.unit, s.threshold, expiryDate = today.plusDays(s.expiryDays).toEpochDay(),
                    purchaseDate = today.minusDays(10).toEpochDay(), batchNumber = "B${2400 + i}", lastConfirmedAt = now - 3 * 86_400_000L, lastConfirmedQuantity = s.stock + 3, updatedAt = now))
                db.inventoryDao().insertTransaction(StockTransactionEntity(Ids.new(), medId, StockTransactionType.INITIAL, s.stock + 3, now - 10 * 86_400_000L, notes = "Initial stock"))
                // A week of history with a realistic mix of taken / missed / skipped.
                ScheduleGenerator.generate(med, sch, today.minusDays(7), today, time.zone()).filter { it.instantMillis < now - 3_600_000L }.forEachIndexed { k, o ->
                    val status = when ((k + i) % 11) { 3 -> DoseStatus.MISSED; 7 -> DoseStatus.SKIPPED; else -> DoseStatus.TAKEN }
                    db.doseDao().insertIgnore(listOf(DoseRecordEntity(o.doseId, medId, sch.id, s.member.id, o.instantMillis, o.local.toString(), o.quantity, status,
                        actualTakenAt = if (status == DoseStatus.TAKEN) o.instantMillis + 6 * 60_000L else null, recordedBy = if (status == DoseStatus.TAKEN) user.name else null,
                        notifiedAt = o.instantMillis, updatedAt = now)))
                }
            }
        }
    }
}
