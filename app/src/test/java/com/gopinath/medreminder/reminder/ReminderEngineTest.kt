package com.gopinath.medreminder.reminder

import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.MedicineStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class ReminderEngineTest : EngineTestBase() {

    @Test fun `multiple daily reminders create individual dose rows and alarms`() = runBlocking {
        val r = engine.reconcile("test")
        assertEquals("15 days x 2 doses", 30, db.doseDao().allOpen().size)
        assertEquals(30, r.created)
        // 07:00 now -> 48h window holds today 08/20 and tomorrow 08/20.
        assertEquals(setOf(doseId(d0.atTime(8, 0)), doseId(d0.atTime(20, 0)), doseId(d0.plusDays(1).atTime(8, 0)), doseId(d0.plusDays(1).atTime(20, 0))),
            alarms.doseAlarms().keys.map { it.first }.toSet())
    }

    @Test fun `reconcile is idempotent and never duplicates doses or alarms`() = runBlocking {
        engine.reconcile("a")
        val again = engine.reconcile("b")
        assertEquals(0, again.created)
        assertEquals(30, db.doseDao().allOpen().size)
        assertEquals(4, alarms.doseAlarms().size)
    }

    @Test fun `editing a schedule cancels obsolete alarms and regenerates doses`() = runBlocking {
        engine.reconcile("a")
        db.scheduleDao().upsert(db.scheduleDao().get("s1")!!.copy(scheduleType = com.gopinath.medreminder.data.db.ScheduleType.ONCE_DAILY, reminderTimes = "09:00"))
        val r = engine.reconcile("edit")
        assertEquals(30, r.removed)
        assertEquals(15, db.doseDao().allOpen().size)
        assertTrue(alarms.doseAlarms().keys.all { it.first.endsWith("T09:00") })
        assertTrue(notifier.cancelled.contains(doseId(d0.atTime(8, 0))))
    }

    @Test fun `pausing a medicine cancels future reminders but keeps history`() = runBlocking {
        engine.reconcile("a")
        time.set(d0.atTime(8, 5))
        actions.markTaken(doseId(d0.atTime(8, 0)), "Asha")
        db.medicineDao().upsert(db.medicineDao().get("m1")!!.copy(status = MedicineStatus.PAUSED))
        engine.reconcile("pause")
        assertEquals(0, db.doseDao().allOpen().size)
        assertEquals(0, alarms.doseAlarms().size)
        assertEquals(DoseStatus.TAKEN, db.doseDao().get(doseId(d0.atTime(8, 0)))!!.status)
    }

    @Test fun `doses not recorded within the delay become missed and notify once`() = runBlocking {
        engine.reconcile("a")
        time.set(d0.atTime(9, 30)) // 08:00 + 60 min default delay has passed
        val r = engine.reconcile("periodic")
        assertEquals(1, r.markedMissed)
        assertEquals(DoseStatus.MISSED, db.doseDao().get(doseId(d0.atTime(8, 0)))!!.status)
        assertEquals(listOf(listOf(doseId(d0.atTime(8, 0)))), notifier.missedBatches)
        engine.reconcile("again")
        assertEquals("no duplicate missed notification", 1, notifier.missedBatches.size)
    }

    @Test fun `snoozed dose is judged missed from the snooze time, not the original time`() = runBlocking {
        engine.reconcile("a")
        time.set(d0.atTime(8, 50))
        actions.snooze(doseId(d0.atTime(8, 0)), 15, "Asha")
        time.set(d0.atTime(9, 30)) // 08:00+60 passed, but 09:05+60 hasn't
        engine.reconcile("periodic")
        assertEquals(DoseStatus.SNOOZED, db.doseDao().get(doseId(d0.atTime(8, 0)))!!.status)
    }

    @Test fun `time zone change re-times pending doses to the same local time`() = runBlocking {
        engine.reconcile("a")
        val id = doseId(d0.atTime(20, 0))
        val before = db.doseDao().get(id)!!.scheduledAt
        time.zoneId = ZoneId.of("Europe/London")
        val r = engine.reconcile(android.content.Intent.ACTION_TIMEZONE_CHANGED)
        assertTrue(r.retimed > 0)
        val after = db.doseDao().get(id)!!.scheduledAt
        assertEquals(d0.atTime(20, 0).atZone(ZoneId.of("Europe/London")).toInstant().toEpochMilli(), after)
        assertTrue(after != before)
        assertEquals("ids unchanged, nothing duplicated", 30, db.doseDao().allOpen().size)
    }

    @Test fun `device reboot restores alarms`() = runBlocking {
        engine.reconcile("a")
        val expected = alarms.doseAlarms().toMap()
        alarms.scheduled.clear() // Android drops all alarms on reboot...
        val afterReboot = ReminderEngine(db, time, settings, alarms, notifier) // ...and the process starts fresh
        afterReboot.reconcile(android.content.Intent.ACTION_BOOT_COMPLETED)
        assertEquals(expected, alarms.doseAlarms().toMap())
    }

    @Test fun `alarm lost while the phone was off is shown once, late`() = runBlocking {
        engine.reconcile("a")
        time.set(d0.atTime(8, 10))
        engine.reconcile(android.content.Intent.ACTION_BOOT_COMPLETED)
        engine.reconcile("periodic")
        assertEquals(listOf(doseId(d0.atTime(8, 0))), notifier.shown)
        assertEquals(listOf(doseId(d0.atTime(8, 0))), notifier.late)
    }

    @Test fun `duplicate alarm deliveries produce a single notification`() = runBlocking {
        engine.reconcile("a")
        time.set(d0.atTime(8, 0))
        engine.onAlarm(doseId(d0.atTime(8, 0)), AlarmKind.DOSE)
        engine.onAlarm(doseId(d0.atTime(8, 0)), AlarmKind.DOSE)
        assertEquals(1, notifier.shown.size)
    }

    @Test fun `alarm for an already taken dose shows nothing`() = runBlocking {
        engine.reconcile("a")
        actions.markTaken(doseId(d0.atTime(8, 0)), "Asha")
        time.set(d0.atTime(8, 0))
        engine.onAlarm(doseId(d0.atTime(8, 0)), AlarmKind.DOSE)
        assertTrue(notifier.shown.isEmpty())
        assertFalse(alarms.doseAlarms().containsKey(doseId(d0.atTime(8, 0)) to AlarmKind.DOSE))
    }

    @Test fun `repeated reconciles don't re-issue unchanged alarms`() = runBlocking {
        engine.reconcile("a")
        val calls = alarms.scheduleCalls
        engine.reconcile("b"); engine.reconcile("c")
        assertEquals(calls, alarms.scheduleCalls)
    }

    @Test fun `falls back gracefully when exact alarms are not allowed`() = runBlocking {
        alarms.exact = false
        val r = engine.reconcile("a")
        assertFalse(r.exact)
        assertEquals("alarms are still scheduled (inexact)", 4, alarms.doseAlarms().size)
    }
}
