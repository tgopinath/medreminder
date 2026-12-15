package com.gopinath.medreminder.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserEntity::class, FamilyMemberEntity::class, MedicineEntity::class, MedicineScheduleEntity::class,
        DoseRecordEntity::class, DoseAuditEntity::class, MedicineInventoryEntity::class, StockTransactionEntity::class,
        NotificationEntity::class, FamilyInvitationEntity::class,
        HealthLogEntity::class, DiaryEntryEntity::class, AppointmentEntity::class,
    ],
    version = 2,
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
    abstract fun healthDao(): HealthDao
    abstract fun appointmentDao(): AppointmentDao

    companion object {
        const val NAME = "medreminder.db"

        /**
         * v1 -> v2: as-needed (PRN) medicines, health logs, mood and symptom diary, doctor appointments.
         * Only adds columns and tables, so every existing row is kept as it was.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `medicines` ADD COLUMN `asNeeded` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `medicines` ADD COLUMN `prnMinGapMinutes` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `medicines` ADD COLUMN `prnMaxPer24h` INTEGER DEFAULT NULL")

                db.execSQL("CREATE TABLE IF NOT EXISTS `health_logs` (`id` TEXT NOT NULL, `familyMemberId` TEXT NOT NULL, `type` TEXT NOT NULL, `measuredAt` INTEGER NOT NULL, `value1` REAL NOT NULL, `value2` REAL, `value3` REAL, `context` TEXT, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_health_logs_familyMemberId` ON `health_logs` (`familyMemberId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_health_logs_measuredAt` ON `health_logs` (`measuredAt`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `diary_entries` (`id` TEXT NOT NULL, `familyMemberId` TEXT NOT NULL, `entryAt` INTEGER NOT NULL, `mood` INTEGER, `symptoms` TEXT NOT NULL, `notes` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_entries_familyMemberId` ON `diary_entries` (`familyMemberId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_entries_entryAt` ON `diary_entries` (`entryAt`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `appointments` (`id` TEXT NOT NULL, `familyMemberId` TEXT NOT NULL, `doctorName` TEXT NOT NULL, `reason` TEXT, `place` TEXT, `startsAt` INTEGER NOT NULL, `remindMinutesBefore` INTEGER, `notes` TEXT, `status` TEXT NOT NULL, `notifiedAt` INTEGER, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_appointments_familyMemberId` ON `appointments` (`familyMemberId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_appointments_startsAt` ON `appointments` (`startsAt`)")
            }
        }

        /** Migrations go here as the schema evolves (schemas/ is exported for MigrationTestHelper). */
        val MIGRATIONS = arrayOf<Migration>(MIGRATION_1_2)
    }
}
