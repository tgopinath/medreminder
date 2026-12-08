package com.gopinath.medreminder.reminder

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gopinath.medreminder.FakeAlarms
import com.gopinath.medreminder.FakeNotifier
import com.gopinath.medreminder.FakeTime
import com.gopinath.medreminder.Samples
import com.gopinath.medreminder.data.db.DosageUnit
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.MedicineInventoryEntity
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.prefs.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import java.time.LocalDate
import java.time.LocalDateTime

abstract class EngineTestBase {
    protected val d0: LocalDate = LocalDate.of(2026, 3, 2)
    protected lateinit var db: MedDatabase
    protected lateinit var time: FakeTime
    protected lateinit var alarms: FakeAlarms
    protected lateinit var notifier: FakeNotifier
    protected lateinit var settings: SettingsRepository
    protected lateinit var engine: ReminderEngine
    protected lateinit var actions: DoseActions

    @Before fun setUp() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, MedDatabase::class.java).allowMainThreadQueries().build()
        time = FakeTime.at(d0.atTime(7, 0))
        alarms = FakeAlarms()
        notifier = FakeNotifier()
        settings = SettingsRepository(ctx)
        engine = ReminderEngine(db, time, settings, alarms, notifier)
        actions = DoseActions(db, time, engine, alarms)
        db.familyDao().upsert(FamilyMemberEntity("self", "u1", "Asha", Relationship.SELF, createdAt = 0, updatedAt = 0))
        db.medicineDao().upsert(Samples.medicine(start = d0))
        db.scheduleDao().upsert(Samples.schedule(start = d0))
        db.inventoryDao().upsert(MedicineInventoryEntity("i1", "m1", 10.0, DosageUnit.TABLET, 3.0, updatedAt = 0))
    }

    @After fun tearDown() { db.close() }

    protected fun doseId(at: LocalDateTime, scheduleId: String = "s1") = "$scheduleId@$at"
}
