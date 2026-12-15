package com.gopinath.medreminder.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * All ids are client-generated strings (UUIDs, or deterministic keys for doses) so rows can be
 * synchronised to Firestore without remapping. Instants are UTC epoch millis; calendar dates are
 * stored as epoch days (LocalDate.toEpochDay) and reminder times as local "HH:mm" wall-clock values.
 */

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String?,
    val profileImage: String?,
    val createdAt: Long,
)

@Entity(tableName = "family_members", indices = [Index("ownerUserId")])
data class FamilyMemberEntity(
    @PrimaryKey val id: String,
    val ownerUserId: String,
    val name: String,
    val relationship: Relationship,
    val dateOfBirth: Long? = null,
    val profileImage: String? = null,
    val contact: String? = null,
    val colorIndex: Int = 0,
    /** Role the current user holds for this profile. OWNER for profiles they created. */
    val myRole: FamilyRole = FamilyRole.OWNER,
    val isShared: Boolean = false,
    val deleted: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "medicines",
    foreignKeys = [ForeignKey(entity = FamilyMemberEntity::class, parentColumns = ["id"], childColumns = ["familyMemberId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("familyMemberId"), Index("status")],
)
data class MedicineEntity(
    @PrimaryKey val id: String,
    val familyMemberId: String,
    val medicineName: String,
    val genericName: String? = null,
    val category: MedicineCategory = MedicineCategory.GENERAL,
    val medicineType: MedicineType,
    val strength: String? = null,
    val dosageQuantity: Double,
    val dosageUnit: DosageUnit,
    val instructions: String? = null,
    val startDate: Long,
    val endDate: Long? = null,
    val prescribedBy: String? = null,
    val notes: String? = null,
    val photoPath: String? = null,
    val status: MedicineStatus = MedicineStatus.ACTIVE,
    /** Soft delete keeps dose history intact. */
    val deleted: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    /** As-needed (PRN): no schedule and no reminders; each dose is logged when it's taken. */
    @ColumnInfo(defaultValue = "0") val asNeeded: Boolean = false,
    /** PRN limits copied from the prescription or pack label. Null means no limit is set. */
    val prnMinGapMinutes: Int? = null,
    val prnMaxPer24h: Int? = null,
)

@Entity(
    tableName = "medicine_schedules",
    foreignKeys = [ForeignKey(entity = MedicineEntity::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("medicineId")],
)
data class MedicineScheduleEntity(
    @PrimaryKey val id: String,
    val medicineId: String,
    val scheduleType: ScheduleType,
    /** Comma separated local times, e.g. "08:00,20:00". */
    val reminderTimes: String,
    /** Comma separated ISO day-of-week numbers (1 = Monday). Used by SPECIFIC_DAYS. */
    val selectedDays: String = "",
    val intervalHours: Int? = null,
    val intervalDays: Int? = null,
    val dosageQuantity: Double,
    val startDate: Long,
    val endDate: Long? = null,
    val foodInstruction: FoodInstruction = FoodInstruction.NONE,
    val customInstruction: String? = null,
    val reminderEnabled: Boolean = true,
    val isActive: Boolean = true,
    val updatedAt: Long,
)

@Entity(
    tableName = "dose_records",
    foreignKeys = [ForeignKey(entity = MedicineEntity::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("medicineId"), Index("familyMemberId"), Index("scheduledAt"), Index("status"), Index("scheduleId")],
)
data class DoseRecordEntity(
    /** Stable key "<scheduleId>@<local date-time>" — one row per scheduled occurrence, never duplicated. */
    @PrimaryKey val id: String,
    val medicineId: String,
    val scheduleId: String,
    val familyMemberId: String,
    val scheduledAt: Long,
    /** Local wall-clock time the dose belongs to (ISO), kept so time-zone changes can re-time pending doses. */
    val localDateTime: String,
    val dosageQuantity: Double,
    val status: DoseStatus = DoseStatus.PENDING,
    val actualTakenAt: Long? = null,
    val recordedBy: String? = null,
    val snoozedUntil: Long? = null,
    val notes: String? = null,
    val stockDeducted: Double = 0.0,
    /** When a reminder notification was last shown, so restored alarms never notify twice. */
    val notifiedAt: Long? = null,
    val updatedAt: Long,
)

@Entity(tableName = "dose_audit", indices = [Index("doseId")])
data class DoseAuditEntity(
    @PrimaryKey val id: String,
    val doseId: String,
    val fromStatus: DoseStatus,
    val toStatus: DoseStatus,
    val changedBy: String,
    val changedAt: Long,
    val reason: String?,
)

@Entity(
    tableName = "medicine_inventory",
    foreignKeys = [ForeignKey(entity = MedicineEntity::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["medicineId"], unique = true)],
)
data class MedicineInventoryEntity(
    @PrimaryKey val id: String,
    val medicineId: String,
    /** Running estimate: confirmed count minus doses recorded as taken since. */
    val currentQuantity: Double,
    val unit: DosageUnit,
    val lowStockThreshold: Double,
    val dailyConsumptionOverride: Double? = null,
    val expiryDate: Long? = null,
    val purchaseDate: Long? = null,
    val batchNumber: String? = null,
    val refillReminderDate: Long? = null,
    /** Last time the user physically counted / confirmed stock, and the count they entered. */
    val lastConfirmedAt: Long? = null,
    val lastConfirmedQuantity: Double? = null,
    val updatedAt: Long,
)

@Entity(tableName = "stock_transactions", indices = [Index("medicineId"), Index("transactionDate")])
data class StockTransactionEntity(
    @PrimaryKey val id: String,
    val medicineId: String,
    val transactionType: StockTransactionType,
    /** Signed change in units: positive adds stock, negative consumes it. */
    val quantity: Double,
    val transactionDate: Long,
    val doseId: String? = null,
    val notes: String? = null,
)

@Entity(tableName = "notifications", indices = [Index("isRead"), Index("scheduledAt")])
data class NotificationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val familyMemberId: String?,
    val medicineId: String?,
    val notificationType: NotificationType,
    val title: String,
    val message: String,
    val scheduledAt: Long,
    val isRead: Boolean = false,
)

@Entity(tableName = "family_invitations", indices = [Index("ownerUserId")])
data class FamilyInvitationEntity(
    @PrimaryKey val id: String,
    val ownerUserId: String,
    val familyMemberId: String?,
    val invitedEmail: String,
    val role: FamilyRole,
    val status: InvitationStatus,
    val createdAt: Long,
)
