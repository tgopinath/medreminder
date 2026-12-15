package com.gopinath.medreminder.data.repo

import androidx.room.withTransaction
import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.FamilyInvitationEntity
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.InvitationStatus
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineInventoryEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.db.NotificationEntity
import com.gopinath.medreminder.data.db.NotificationType
import com.gopinath.medreminder.data.db.StockTransactionEntity
import com.gopinath.medreminder.data.db.StockTransactionType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.domain.PlanLimits
import com.gopinath.medreminder.reminder.ReminderEngine
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

class PlanLimitException(message: String) : Exception(message)

@Singleton
class FamilyRepository @Inject constructor(
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val session: UserSession,
    private val settings: SettingsRepository,
    private val engine: ReminderEngine,
) {
    val members: Flow<List<FamilyMemberEntity>> = db.familyDao().observeAll()
    val invitations: Flow<List<FamilyInvitationEntity>> = db.invitationDao().observeAll()
    fun member(id: String) = db.familyDao().observe(id)

    suspend fun save(member: FamilyMemberEntity?, name: String, relationship: com.gopinath.medreminder.data.db.Relationship, dob: Long?, contact: String?, photo: String?): String {
        val now = time.now()
        if (member == null) {
            val owned = db.familyDao().countOwned()
            if (!PlanLimits.canAddProfile(settings.current().isPremium, owned)) {
                throw PlanLimitException(
                    if (settings.current().isPremium) "You can manage up to ${PlanLimits.PREMIUM_PROFILES} family profiles."
                    else "The free plan includes one personal profile. Upgrade to Premium to manage up to ${PlanLimits.PREMIUM_PROFILES} family profiles.",
                )
            }
            val id = Ids.new()
            db.familyDao().upsert(
                FamilyMemberEntity(
                    id = id, ownerUserId = session.current().id, name = name.trim(), relationship = relationship, dateOfBirth = dob,
                    contact = contact?.trim()?.ifBlank { null }, profileImage = photo, colorIndex = (owned % 6), createdAt = now, updatedAt = now,
                ),
            )
            return id
        }
        db.familyDao().upsert(member.copy(name = name.trim(), relationship = relationship, dateOfBirth = dob, contact = contact?.trim()?.ifBlank { null }, profileImage = photo ?: member.profileImage, updatedAt = now))
        return member.id
    }

    /** Removes a profile from lists. Their medicines are stopped (reminders cancelled) but history is kept. */
    suspend fun remove(memberId: String) {
        val member = db.familyDao().get(memberId) ?: return
        require(member.relationship != com.gopinath.medreminder.data.db.Relationship.SELF || member.isShared) { "Your own profile can't be removed." }
        val now = time.now()
        db.withTransaction {
            db.medicineDao().getAllNotDeleted().filter { it.familyMemberId == memberId }.forEach {
                db.medicineDao().upsert(it.copy(status = MedicineStatus.STOPPED, updatedAt = now))
            }
            db.familyDao().upsert(member.copy(deleted = true, updatedAt = now))
        }
        engine.reconcile("member-removed")
    }

    suspend fun createInvitation(email: String, role: FamilyRole, memberId: String?): FamilyInvitationEntity {
        val inv = FamilyInvitationEntity(Ids.new(), session.current().id, memberId, email.trim().lowercase(), role, InvitationStatus.PENDING, time.now())
        db.invitationDao().upsert(inv)
        return inv
    }

    suspend fun setInvitationStatus(inv: FamilyInvitationEntity, status: InvitationStatus) = db.invitationDao().upsert(inv.copy(status = status))
}

@Singleton
class MedicineRepository @Inject constructor(
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val settings: SettingsRepository,
    private val engine: ReminderEngine,
) {
    val medicines: Flow<List<MedicineWithDetails>> = db.medicineDao().observeAllWithDetails()
    fun medicine(id: String): Flow<MedicineWithDetails?> = db.medicineDao().observeWithDetails(id)
    suspend fun get(id: String) = db.medicineDao().getWithDetails(id)

    /**
     * Saves a medicine with its schedules and inventory in one transaction, then reconciles
     * reminders so edits take effect immediately and obsolete alarms are cancelled.
     */
    suspend fun save(medicine: MedicineEntity, schedules: List<MedicineScheduleEntity>, inventory: MedicineInventoryEntity?) {
        val existing = db.medicineDao().get(medicine.id)
        if (medicine.status == MedicineStatus.ACTIVE && (existing == null || existing.status != MedicineStatus.ACTIVE)) {
            val active = db.medicineDao().countActive(excludeId = medicine.id)
            if (!PlanLimits.canAddActiveMedicine(settings.current().isPremium, active)) {
                throw PlanLimitException("The free plan tracks up to ${PlanLimits.FREE_ACTIVE_MEDICINES} active medicines. Pause or stop one, or upgrade to Premium for unlimited medicines.")
            }
        }
        val now = time.now()
        db.withTransaction {
            db.medicineDao().upsert(medicine.copy(updatedAt = now, createdAt = existing?.createdAt ?: now))
            schedules.forEach { db.scheduleDao().upsert(it.copy(medicineId = medicine.id, updatedAt = now)) }
            db.scheduleDao().deactivateOthers(medicine.id, schedules.map { it.id }.ifEmpty { listOf("-") }, now)
            if (inventory != null) {
                val prev = db.inventoryDao().forMedicine(medicine.id)
                db.inventoryDao().upsert(inventory.copy(id = prev?.id ?: inventory.id, updatedAt = now))
                if (prev == null && inventory.currentQuantity > 0) {
                    db.inventoryDao().insertTransaction(StockTransactionEntity(Ids.new(), medicine.id, StockTransactionType.INITIAL, inventory.currentQuantity, now, notes = "Initial stock"))
                }
            }
        }
        engine.reconcile("medicine-saved")
    }

    suspend fun setStatus(id: String, status: MedicineStatus) {
        val m = db.medicineDao().get(id) ?: return
        if (status == MedicineStatus.ACTIVE && m.status != MedicineStatus.ACTIVE) {
            if (!PlanLimits.canAddActiveMedicine(settings.current().isPremium, db.medicineDao().countActive(excludeId = id))) {
                throw PlanLimitException("The free plan tracks up to ${PlanLimits.FREE_ACTIVE_MEDICINES} active medicines. Upgrade to Premium to resume this one.")
            }
        }
        val now = time.now()
        val updated = if (status == MedicineStatus.STOPPED && m.endDate == null) m.copy(status = status, endDate = time.today().toEpochDay(), updatedAt = now) else m.copy(status = status, updatedAt = now)
        db.medicineDao().upsert(updated)
        engine.reconcile("medicine-${status.name.lowercase()}")
    }

    /** Soft delete: hidden everywhere, reminders cancelled, dose history and stock log preserved. */
    suspend fun delete(id: String) {
        val m = db.medicineDao().get(id) ?: return
        db.medicineDao().upsert(m.copy(deleted = true, status = MedicineStatus.STOPPED, updatedAt = time.now()))
        engine.reconcile("medicine-deleted")
    }
}

@Singleton
class DoseRepository @Inject constructor(private val db: MedDatabase, private val time: TimeProvider) {
    fun itemsBetween(from: Long, to: Long): Flow<List<DoseItem>> = db.doseDao().observeItemsBetween(from, to)
    fun itemsForDay(date: LocalDate): Flow<List<DoseItem>> = itemsBetween(time.startOfDay(date), time.startOfDay(date.plusDays(1)))
    fun item(id: String) = db.doseDao().observeItem(id)
    fun audit(id: String) = db.doseDao().observeAudit(id)
    fun missedForMember(memberId: String, limit: Int = 20) = db.doseDao().observeMissedForMember(memberId, limit)
    suspend fun between(from: Long, to: Long): List<DoseRecordEntity> = db.doseDao().between(from, to)
    fun observeBetween(from: Long, to: Long): Flow<List<DoseRecordEntity>> = db.doseDao().observeBetween(from, to)
    fun prnTakenSince(since: Long): Flow<List<DoseRecordEntity>> = db.doseDao().observePrnTakenSince(since)
}

@Singleton
class InventoryRepository @Inject constructor(private val db: MedDatabase, private val time: TimeProvider) {
    val items = db.inventoryDao().observeItems()
    fun transactions(medicineId: String) = db.inventoryDao().observeTransactions(medicineId)
    suspend fun forMedicine(medicineId: String) = db.inventoryDao().forMedicine(medicineId)

    /** Adds purchased stock and records it in purchase history. Never purchases anything itself. */
    suspend fun refill(medicineId: String, quantity: Double, expiry: Long?, batch: String?, notes: String?) {
        require(quantity > 0) { "Enter how many units you bought." }
        val inv = db.inventoryDao().forMedicine(medicineId) ?: error("No inventory for this medicine")
        val now = time.now()
        db.withTransaction {
            val newQty = inv.currentQuantity.coerceAtLeast(0.0) + quantity
            db.inventoryDao().upsert(
                inv.copy(currentQuantity = newQty, expiryDate = expiry ?: inv.expiryDate, batchNumber = batch?.ifBlank { null } ?: inv.batchNumber,
                    purchaseDate = time.today().toEpochDay(), lastConfirmedAt = now, lastConfirmedQuantity = newQty, refillReminderDate = null, updatedAt = now),
            )
            db.inventoryDao().insertTransaction(StockTransactionEntity(Ids.new(), medicineId, StockTransactionType.REFILL, quantity, now, notes = notes?.ifBlank { null } ?: "Refilled"))
        }
    }

    /** The user counted their stock: this becomes the confirmed quantity. */
    suspend fun confirmCount(medicineId: String, counted: Double, notes: String?) {
        require(counted >= 0) { "Stock can't be negative." }
        val inv = db.inventoryDao().forMedicine(medicineId) ?: error("No inventory for this medicine")
        val now = time.now()
        db.withTransaction {
            db.inventoryDao().upsert(inv.copy(currentQuantity = counted, lastConfirmedAt = now, lastConfirmedQuantity = counted, updatedAt = now))
            db.inventoryDao().insertTransaction(StockTransactionEntity(Ids.new(), medicineId, StockTransactionType.ADJUSTMENT, counted - inv.currentQuantity, now, notes = notes?.ifBlank { null } ?: "Manual count"))
        }
    }

    suspend fun updateSettings(medicineId: String, threshold: Double, dailyOverride: Double?, expiry: Long?, purchase: Long?, batch: String?, refillReminder: Long?) {
        val inv = db.inventoryDao().forMedicine(medicineId) ?: error("No inventory for this medicine")
        db.inventoryDao().upsert(inv.copy(lowStockThreshold = threshold.coerceAtLeast(0.0), dailyConsumptionOverride = dailyOverride, expiryDate = expiry,
            purchaseDate = purchase, batchNumber = batch?.ifBlank { null }, refillReminderDate = refillReminder, updatedAt = time.now()))
    }
}

@Singleton
class NotificationRepository @Inject constructor(private val db: MedDatabase, private val time: TimeProvider, private val session: UserSession) {
    val all = db.notificationDao().observeAll()
    val unreadCount = db.notificationDao().observeUnreadCount()
    suspend fun markRead(id: String) = db.notificationDao().markRead(id)
    suspend fun markAllRead() = db.notificationDao().markAllRead()

    /** Logs an in-app notification. A stable [key] makes repeated checks idempotent (no duplicate entries). */
    suspend fun log(type: NotificationType, title: String, message: String, memberId: String? = null, medicineId: String? = null, key: String? = null, at: Long = time.now()) {
        db.notificationDao().insert(NotificationEntity(key ?: Ids.new(), session.current().id, memberId, medicineId, type, title, message, at))
    }
}
