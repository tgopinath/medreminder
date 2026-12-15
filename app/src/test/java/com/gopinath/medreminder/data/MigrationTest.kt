package com.gopinath.medreminder.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.gopinath.medreminder.data.db.HealthLogEntity
import com.gopinath.medreminder.data.db.HealthLogType
import com.gopinath.medreminder.data.db.MedDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Builds a real version-1 database from the exported v1 schema (app/schemas), fills it with data,
 * then opens it with the current Room database and MIGRATION_1_2. Room validates every table,
 * column and index against the v2 schema when it opens, so a wrong migration fails here.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-test.db"

    @Before fun clean() { ctx.deleteDatabase(name) }
    @After fun tearDown() { ctx.deleteDatabase(name) }

    private fun createV1(fill: (SupportSQLiteDatabase) -> Unit) {
        val schema = JSONObject(File("schemas/com.gopinath.medreminder.data.db.MedDatabase/1.json").readText()).getJSONObject("database")
        assertEquals(1, schema.getInt("version"))
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val e = entities.getJSONObject(i)
                    val table = e.getString("tableName")
                    db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                    val indices = e.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }).build()
        FrameworkSQLiteOpenHelperFactory().create(config).let { helper ->
            fill(helper.writableDatabase)
            helper.close()
        }
    }

    @Test fun migrate1To2_keepsExistingDataAndAddsNewTables() {
        createV1 { db ->
            db.execSQL("INSERT INTO family_members (id, ownerUserId, name, relationship, colorIndex, myRole, isShared, deleted, createdAt, updatedAt) VALUES ('self','u1','Asha','SELF',0,'OWNER',0,0,1,1)")
            db.execSQL("INSERT INTO medicines (id, familyMemberId, medicineName, category, medicineType, dosageQuantity, dosageUnit, startDate, status, deleted, createdAt, updatedAt) VALUES ('m1','self','Metformin','DIABETES','TABLET',1.0,'TABLET',20000,'ACTIVE',0,1,1)")
            db.execSQL("INSERT INTO medicine_schedules (id, medicineId, scheduleType, reminderTimes, selectedDays, dosageQuantity, startDate, foodInstruction, reminderEnabled, isActive, updatedAt) VALUES ('s1','m1','TWICE_DAILY','08:00,20:00','',1.0,20000,'WITH_FOOD',1,1,1)")
            db.execSQL("INSERT INTO dose_records (id, medicineId, scheduleId, familyMemberId, scheduledAt, localDateTime, dosageQuantity, status, stockDeducted, updatedAt) VALUES ('s1@2026-03-02T08:00','m1','s1','self',1000,'2026-03-02T08:00',1.0,'TAKEN',1.0,1)")
            db.execSQL("INSERT INTO medicine_inventory (id, medicineId, currentQuantity, unit, lowStockThreshold, updatedAt) VALUES ('i1','m1',29.0,'TABLET',5.0,1)")
        }

        val room = Room.databaseBuilder(ctx, MedDatabase::class.java, name)
            .addMigrations(*MedDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val med = room.medicineDao().get("m1")!!
                assertEquals("Metformin", med.medicineName)
                assertFalse("existing medicines stay scheduled", med.asNeeded)
                assertNull(med.prnMinGapMinutes)
                assertNull(med.prnMaxPer24h)
                assertEquals(1, room.scheduleDao().forMedicine("m1").size)
                assertEquals("TAKEN", room.doseDao().get("s1@2026-03-02T08:00")!!.status.name)
                assertEquals(29.0, room.inventoryDao().forMedicine("m1")!!.currentQuantity, 0.0)

                // New tables exist and work.
                room.healthDao().upsert(HealthLogEntity("h1", "self", HealthLogType.BLOOD_PRESSURE, 2000, 130.0, 85.0, 72.0, createdAt = 1, updatedAt = 1))
                assertEquals(1, room.healthDao().getAll().size)
                assertTrue(room.healthDao().getAllDiary().isEmpty())
                assertTrue(room.appointmentDao().getAll().isEmpty())
            }
            assertEquals(2, room.openHelper.readableDatabase.version)
        } finally {
            room.close()
        }
    }
}
