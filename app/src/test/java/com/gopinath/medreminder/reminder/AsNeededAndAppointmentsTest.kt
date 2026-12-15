package com.gopinath.medreminder.reminder

import com.gopinath.medreminder.data.db.AppointmentEntity
import com.gopinath.medreminder.data.db.AppointmentStatus
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.repo.AppointmentRepository
import com.gopinath.medreminder.domain.PrnRules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AsNeededAndAppointmentsTest : EngineTestBase() {
    private suspend fun stock() = db.inventoryDao().forMedicine("m1")!!.currentQuantity
    private suspend fun makeAsNeeded() {
        db.medicineDao().upsert(db.medicineDao().get("m1")!!.copy(asNeeded = true, prnMinGapMinutes = 240, prnMaxPer24h = 3))
        db.scheduleDao().deactivateOthers("m1", listOf("-"), 0)
    }

    @Test fun `as-needed medicine gets no scheduled doses or alarms`() = runBlocking {
        engine.reconcile("before")
        assertTrue(alarms.doseAlarms().isNotEmpty())
        makeAsNeeded()
        engine.reconcile("after")
        assertTrue("future scheduled doses removed", db.doseDao().allOpen().isEmpty())
        assertTrue(alarms.doseAlarms().isEmpty())
    }

    @Test fun `logging an as-needed dose records it as taken and takes it out of stock`() = runBlocking {
        makeAsNeeded()
        time.set(d0.atTime(14, 5))
        assertEquals(DoseActionResult.Done, actions.logAsNeeded("m1", "Asha"))
        val prn = db.doseDao().between(0, Long.MAX_VALUE).single { PrnRules.isPrn(it) }
        assertEquals(DoseStatus.TAKEN, prn.status)
        assertEquals(time.now(), prn.actualTakenAt)
        assertEquals(1.0, prn.stockDeducted, 0.0)
        assertEquals(9.0, stock(), 0.0)
        // The same tap delivered twice in the same second is recorded once.
        assertEquals(DoseActionResult.AlreadyRecorded, actions.logAsNeeded("m1", "Asha"))
        assertEquals(9.0, stock(), 0.0)
        // Reconcile leaves it alone and arms nothing for it.
        engine.reconcile("later")
        assertEquals(DoseStatus.TAKEN, db.doseDao().get(prn.id)!!.status)
        assertTrue(alarms.scheduled.keys.none { it.first == prn.id })
        // Correcting it from history puts the stock back.
        actions.correct(prn.id, DoseStatus.SKIPPED, "Asha", "Logged by mistake")
        assertEquals(10.0, stock(), 0.0)
    }

    @Test fun `appointment reminder is armed, shown once, and survives a lost alarm`() = runBlocking {
        val repo = AppointmentRepository(db, time, engine)
        val startsAt = d0.plusDays(1).atTime(10, 0)
        val id = repo.save(null, "self", "Dr. Anand", "Review", null, startsAt.atZone(time.zone()).toInstant().toEpochMilli(), 60, null)
        val remindAt = d0.plusDays(1).atTime(9, 0).atZone(time.zone()).toInstant().toEpochMilli()
        assertEquals(remindAt, alarms.scheduled[id to AlarmKind.APPOINTMENT])

        time.set(d0.plusDays(1).atTime(9, 0))
        engine.onAppointmentAlarm(id)
        assertEquals(listOf("appt-$id"), notifier.alerts)
        assertNotNull(db.appointmentDao().get(id)!!.notifiedAt)
        engine.onAppointmentAlarm(id)
        engine.reconcile("again")
        assertEquals("never twice", 1, notifier.alerts.size)

        // Moving the appointment re-arms its reminder.
        repo.save(db.appointmentDao().get(id), "self", "Dr. Anand", "Review", null, d0.plusDays(2).atTime(10, 0).atZone(time.zone()).toInstant().toEpochMilli(), 60, null)
        assertTrue(alarms.scheduled.containsKey(id to AlarmKind.APPOINTMENT))

        // Phone off through the reminder time: shown late on the next reconcile, before the visit.
        time.set(d0.plusDays(2).atTime(9, 30))
        engine.reconcile("boot")
        assertEquals(2, notifier.alerts.size)
    }

    @Test fun `cancelled or past appointments don't remind`() = runBlocking {
        val repo = AppointmentRepository(db, time, engine)
        val id = repo.save(null, "self", "Dr. Rao", null, null, d0.atTime(18, 0).atZone(time.zone()).toInstant().toEpochMilli(), 120, null)
        assertTrue(alarms.scheduled.containsKey(id to AlarmKind.APPOINTMENT))
        repo.setStatus(id, AppointmentStatus.CANCELLED)
        assertFalse(alarms.scheduled.containsKey(id to AlarmKind.APPOINTMENT))
        db.appointmentDao().upsert(AppointmentEntity("past", "self", "Dr. Old", startsAt = d0.atTime(6, 0).atZone(time.zone()).toInstant().toEpochMilli(), remindMinutesBefore = 60, createdAt = 0, updatedAt = 0))
        engine.reconcile("x")
        assertTrue(notifier.alerts.isEmpty())
    }
}
