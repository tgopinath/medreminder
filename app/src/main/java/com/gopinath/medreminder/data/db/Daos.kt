package com.gopinath.medreminder.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users LIMIT 1") fun observe(): Flow<UserEntity?>
    @Query("SELECT * FROM users LIMIT 1") suspend fun get(): UserEntity?
    @Upsert suspend fun upsert(user: UserEntity)
    @Query("DELETE FROM users") suspend fun clear()
}

@Dao
interface FamilyDao {
    @Query("SELECT * FROM family_members WHERE deleted = 0 ORDER BY CASE relationship WHEN 'SELF' THEN 0 ELSE 1 END, createdAt")
    fun observeAll(): Flow<List<FamilyMemberEntity>>
    @Query("SELECT * FROM family_members WHERE deleted = 0 ORDER BY createdAt") suspend fun getAll(): List<FamilyMemberEntity>
    @Query("SELECT * FROM family_members WHERE id = :id") fun observe(id: String): Flow<FamilyMemberEntity?>
    @Query("SELECT * FROM family_members WHERE id = :id") suspend fun get(id: String): FamilyMemberEntity?
    @Query("SELECT * FROM family_members WHERE relationship = 'SELF' AND deleted = 0 AND isShared = 0 LIMIT 1") suspend fun getSelf(): FamilyMemberEntity?
    @Query("SELECT COUNT(*) FROM family_members WHERE deleted = 0 AND isShared = 0") suspend fun countOwned(): Int
    @Query("SELECT * FROM family_members WHERE updatedAt > :since") suspend fun changedSince(since: Long): List<FamilyMemberEntity>
    @Upsert suspend fun upsert(member: FamilyMemberEntity)
}

@Dao
interface MedicineDao {
    @Transaction
    @Query("SELECT * FROM medicines WHERE deleted = 0 ORDER BY status, medicineName COLLATE NOCASE")
    fun observeAllWithDetails(): Flow<List<MedicineWithDetails>>
    @Transaction
    @Query("SELECT * FROM medicines WHERE id = :id") fun observeWithDetails(id: String): Flow<MedicineWithDetails?>
    @Transaction
    @Query("SELECT * FROM medicines WHERE id = :id") suspend fun getWithDetails(id: String): MedicineWithDetails?
    @Query("SELECT * FROM medicines WHERE id = :id") suspend fun get(id: String): MedicineEntity?
    @Query("SELECT * FROM medicines WHERE deleted = 0 AND status = 'ACTIVE'") suspend fun getActive(): List<MedicineEntity>
    @Query("SELECT * FROM medicines WHERE deleted = 0") suspend fun getAllNotDeleted(): List<MedicineEntity>
    @Query("SELECT * FROM medicines") suspend fun getAllIncludingDeleted(): List<MedicineEntity>
    @Query("SELECT COUNT(*) FROM medicines WHERE deleted = 0 AND status = 'ACTIVE' AND id != :excludeId") suspend fun countActive(excludeId: String = ""): Int
    @Query("SELECT * FROM medicines WHERE updatedAt > :since") suspend fun changedSince(since: Long): List<MedicineEntity>
    @Upsert suspend fun upsert(medicine: MedicineEntity)
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM medicine_schedules WHERE medicineId = :medicineId") suspend fun forMedicine(medicineId: String): List<MedicineScheduleEntity>
    @Query("SELECT * FROM medicine_schedules WHERE id = :id") suspend fun get(id: String): MedicineScheduleEntity?
    @Query("SELECT * FROM medicine_schedules WHERE isActive = 1") suspend fun getActive(): List<MedicineScheduleEntity>
    @Query("SELECT * FROM medicine_schedules") suspend fun getAll(): List<MedicineScheduleEntity>
    @Query("SELECT * FROM medicine_schedules WHERE updatedAt > :since") suspend fun changedSince(since: Long): List<MedicineScheduleEntity>
    @Upsert suspend fun upsert(schedule: MedicineScheduleEntity)
    @Query("UPDATE medicine_schedules SET isActive = 0, updatedAt = :now WHERE medicineId = :medicineId AND id NOT IN (:keepIds)")
    suspend fun deactivateOthers(medicineId: String, keepIds: List<String>, now: Long)
}

private const val DOSE_ITEM_SELECT = """
    SELECT d.*, m.medicineName AS medicineName, m.strength AS strength, m.dosageUnit AS dosageUnit, m.medicineType AS medicineType,
           m.instructions AS instructions, m.photoPath AS photoPath, f.name AS memberName, f.colorIndex AS memberColor,
           s.foodInstruction AS foodInstruction, s.customInstruction AS customInstruction, s.reminderEnabled AS reminderEnabled
    FROM dose_records d
    JOIN medicines m ON m.id = d.medicineId
    JOIN family_members f ON f.id = d.familyMemberId
    LEFT JOIN medicine_schedules s ON s.id = d.scheduleId
"""

@Dao
interface DoseDao {
    @Query("$DOSE_ITEM_SELECT WHERE d.scheduledAt >= :from AND d.scheduledAt < :to AND d.status != 'CANCELLED' ORDER BY d.scheduledAt, m.medicineName")
    fun observeItemsBetween(from: Long, to: Long): Flow<List<DoseItem>>

    @Query("$DOSE_ITEM_SELECT WHERE d.id = :id") fun observeItem(id: String): Flow<DoseItem?>
    @Query("$DOSE_ITEM_SELECT WHERE d.id = :id") suspend fun getItem(id: String): DoseItem?

    @Query("$DOSE_ITEM_SELECT WHERE d.familyMemberId = :memberId AND d.status = 'MISSED' ORDER BY d.scheduledAt DESC LIMIT :limit")
    fun observeMissedForMember(memberId: String, limit: Int): Flow<List<DoseItem>>

    @Query("SELECT * FROM dose_records WHERE id = :id") suspend fun get(id: String): DoseRecordEntity?
    @Query("SELECT * FROM dose_records WHERE id IN (:ids)") suspend fun getMany(ids: List<String>): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE scheduleId = :scheduleId AND scheduledAt >= :from") suspend fun forScheduleFrom(scheduleId: String, from: Long): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE status IN ('PENDING','SNOOZED') AND scheduledAt >= :from") suspend fun openFrom(from: Long): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE status IN ('PENDING','SNOOZED')") suspend fun allOpen(): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE medicineId = :medicineId AND status IN ('PENDING','SNOOZED') AND scheduledAt > :after") suspend fun futureOpenForMedicine(medicineId: String, after: Long): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE updatedAt > :since") suspend fun changedSince(since: Long): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE scheduledAt >= :from AND scheduledAt < :to") suspend fun between(from: Long, to: Long): List<DoseRecordEntity>
    @Query("SELECT * FROM dose_records WHERE scheduledAt >= :from AND scheduledAt < :to") fun observeBetween(from: Long, to: Long): Flow<List<DoseRecordEntity>>
    /** As-needed doses taken since [since], newest first. */
    @Query("SELECT * FROM dose_records WHERE scheduleId = 'prn' AND status = 'TAKEN' AND scheduledAt >= :since ORDER BY scheduledAt DESC")
    fun observePrnTakenSince(since: Long): Flow<List<DoseRecordEntity>>
    @Query("SELECT * FROM dose_records WHERE medicineId = :medicineId AND scheduleId = 'prn' AND status = 'TAKEN' AND scheduledAt >= :since ORDER BY scheduledAt DESC")
    suspend fun prnTakenSince(medicineId: String, since: Long): List<DoseRecordEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(doses: List<DoseRecordEntity>): List<Long>
    @Upsert suspend fun upsert(dose: DoseRecordEntity)
    @Query("DELETE FROM dose_records WHERE id IN (:ids) AND status IN ('PENDING','SNOOZED')") suspend fun deleteOpen(ids: List<String>)

    @Insert suspend fun insertAudit(audit: DoseAuditEntity)
    @Query("SELECT * FROM dose_audit WHERE doseId = :doseId ORDER BY changedAt DESC, rowid DESC") fun observeAudit(doseId: String): Flow<List<DoseAuditEntity>>
}

@Dao
interface InventoryDao {
    @Query("""SELECT i.*, m.medicineName AS medicineName, m.status AS medicineStatus, m.familyMemberId AS familyMemberId, f.name AS memberName, m.strength AS strength
              FROM medicine_inventory i JOIN medicines m ON m.id = i.medicineId JOIN family_members f ON f.id = m.familyMemberId
              WHERE m.deleted = 0 ORDER BY m.medicineName COLLATE NOCASE""")
    fun observeItems(): Flow<List<InventoryItem>>
    @Query("SELECT * FROM medicine_inventory WHERE medicineId = :medicineId") suspend fun forMedicine(medicineId: String): MedicineInventoryEntity?
    @Query("SELECT * FROM medicine_inventory") suspend fun getAll(): List<MedicineInventoryEntity>
    @Query("SELECT * FROM medicine_inventory WHERE updatedAt > :since") suspend fun changedSince(since: Long): List<MedicineInventoryEntity>
    @Upsert suspend fun upsert(inventory: MedicineInventoryEntity)

    @Insert suspend fun insertTransaction(tx: StockTransactionEntity)
    @Upsert suspend fun upsertTransaction(tx: StockTransactionEntity)
    @Query("SELECT * FROM stock_transactions WHERE medicineId = :medicineId ORDER BY transactionDate DESC") fun observeTransactions(medicineId: String): Flow<List<StockTransactionEntity>>
    @Query("SELECT * FROM stock_transactions WHERE transactionDate > :since") suspend fun transactionsSince(since: Long): List<StockTransactionEntity>
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY scheduledAt DESC LIMIT 300") fun observeAll(): Flow<List<NotificationEntity>>
    @Query("SELECT COUNT(*) FROM notifications WHERE isRead = 0") fun observeUnreadCount(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(n: NotificationEntity)
    @Query("UPDATE notifications SET isRead = 1 WHERE id = :id") suspend fun markRead(id: String)
    @Query("UPDATE notifications SET isRead = 1") suspend fun markAllRead()
    @Query("DELETE FROM notifications WHERE scheduledAt < :before") suspend fun deleteOlderThan(before: Long)
}

@Dao
interface InvitationDao {
    @Query("SELECT * FROM family_invitations ORDER BY createdAt DESC") fun observeAll(): Flow<List<FamilyInvitationEntity>>
    @Query("SELECT * FROM family_invitations WHERE status = 'PENDING'") suspend fun pending(): List<FamilyInvitationEntity>
    @Upsert suspend fun upsert(inv: FamilyInvitationEntity)
}

@Dao
interface HealthDao {
    @Query("SELECT * FROM health_logs WHERE familyMemberId = :memberId AND type = :type ORDER BY measuredAt DESC")
    fun observe(memberId: String, type: HealthLogType): Flow<List<HealthLogEntity>>
    @Query("SELECT * FROM health_logs WHERE measuredAt >= :from AND measuredAt < :to ORDER BY measuredAt")
    suspend fun between(from: Long, to: Long): List<HealthLogEntity>
    @Query("SELECT * FROM health_logs ORDER BY measuredAt") suspend fun getAll(): List<HealthLogEntity>
    @Upsert suspend fun upsert(log: HealthLogEntity)
    @Query("DELETE FROM health_logs WHERE id = :id") suspend fun delete(id: String)

    @Query("SELECT * FROM diary_entries WHERE familyMemberId = :memberId ORDER BY entryAt DESC")
    fun observeDiary(memberId: String): Flow<List<DiaryEntryEntity>>
    @Query("SELECT * FROM diary_entries WHERE entryAt >= :from AND entryAt < :to ORDER BY entryAt")
    suspend fun diaryBetween(from: Long, to: Long): List<DiaryEntryEntity>
    @Query("SELECT * FROM diary_entries ORDER BY entryAt") suspend fun getAllDiary(): List<DiaryEntryEntity>
    @Upsert suspend fun upsertDiary(entry: DiaryEntryEntity)
    @Query("DELETE FROM diary_entries WHERE id = :id") suspend fun deleteDiary(id: String)
}

@Dao
interface AppointmentDao {
    @Query("SELECT * FROM appointments ORDER BY startsAt") fun observeAll(): Flow<List<AppointmentEntity>>
    @Query("SELECT * FROM appointments WHERE id = :id") suspend fun get(id: String): AppointmentEntity?
    @Query("SELECT * FROM appointments ORDER BY startsAt") suspend fun getAll(): List<AppointmentEntity>
    @Query("SELECT * FROM appointments WHERE status = 'UPCOMING' AND startsAt > :now ORDER BY startsAt") suspend fun upcoming(now: Long): List<AppointmentEntity>
    @Upsert suspend fun upsert(appointment: AppointmentEntity)
    @Query("DELETE FROM appointments WHERE id = :id") suspend fun delete(id: String)
}
