package com.gopinath.medreminder.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        UserEntity::class, FamilyMemberEntity::class, MedicineEntity::class, MedicineScheduleEntity::class,
        DoseRecordEntity::class, DoseAuditEntity::class, MedicineInventoryEntity::class, StockTransactionEntity::class,
        NotificationEntity::class, FamilyInvitationEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class MedDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun familyDao(): FamilyDao
    abstract fun medicineDao(): MedicineDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun doseDao(): DoseDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun notificationDao(): NotificationDao
    abstract fun invitationDao(): InvitationDao

    companion object {
        const val NAME = "medreminder.db"
        /** Migrations go here as the schema evolves (schemas/ is exported for MigrationTestHelper). */
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>()
    }
}
