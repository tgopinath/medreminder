package com.gopinath.medreminder.reminder

import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.StockTransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DoseActionsTest : EngineTestBase() {
    private val morning get() = doseId(d0.atTime(8, 0))
    private val evening get() = doseId(d0.atTime(20, 0))
    private suspend fun stock() = db.inventoryDao().forMedicine("m1")!!.currentQuantity

    @Test fun `taken reduces stock exactly once and duplicate taps change nothing`() = runBlocking {
        engine.reconcile("a")
        time.set(d0.atTime(8, 3))
        assertEquals(DoseActionResult.Done, actions.markTaken(morning, "Asha"))
        assertEquals(9.0, stock(), 0.0)
        assertEquals(DoseActionResult.AlreadyRecorded, actions.markTaken(morning, "Asha"))
        assertEquals(9.0, stock(), 0.0)
        val d = db.doseDao().get(morning)!!
        assertEquals(DoseStatus.TAKEN, d.status)
        assertEquals(time.now(), d.actualTakenAt)
        assertEquals(1, db.inventoryDao().observeTransactions("m1").first().count { it.transactionType == StockTransactionType.DOSE_TAKEN })
        assertTrue("notification and alarm cleared", notifier.cancelled.contains(morning))
    }

    @Test fun `skipped, missed and scheduled doses never reduce stock`() = runBlocking {
        engine.reconcile("a")
        actions.skip(morning, "Asha")
        time.set(d0.plusDays(1).atTime(0, 0))
        engine.reconcile("missed") // evening dose becomes missed
        assertEquals(DoseStatus.MISSED, db.doseDao().get(evening)!!.status)
        assertEquals(10.0, stock(), 0.0)
    }

    @Test fun `snooze creates a temporary reminder without changing the schedule`() = runBlocking {
        engine.reconcile("a")
        val scheduleBefore = db.scheduleDao().get("s1")
        time.set(d0.atTime(8, 1))
        val original = db.doseDao().get(morning)!!.scheduledAt
        assertEquals(DoseActionResult.Done, actions.snooze(morning, 10, "Asha"))
        val d = db.doseDao().get(morning)!!
        assertEquals(DoseStatus.SNOOZED, d.status)
        assertEquals(original, d.scheduledAt)
        assertEquals(time.now() + 10 * 60_000, d.snoozedUntil)
        assertEquals(d.snoozedUntil, alarms.scheduled[morning to AlarmKind.DOSE])
        assertEquals(scheduleBefore, db.scheduleDao().get("s1"))
        engine.reconcile("after-snooze")
        assertEquals("reconcile keeps the snooze alarm", d.snoozedUntil, alarms.scheduled[morning to AlarmKind.DOSE])
    }

    @Test fun `correcting a record restores stock and keeps an audit trail`() = runBlocking {
        engine.reconcile("a")
        actions.markTaken(morning, "Asha")
        assertEquals(9.0, stock(), 0.0)
        assertEquals(DoseActionResult.Done, actions.correct(morning, DoseStatus.MISSED, "Asha", "Tapped by mistake"))
        assertEquals(10.0, stock(), 0.0)
        val d = db.doseDao().get(morning)!!
        assertEquals(DoseStatus.MISSED, d.status)
        assertNull(d.actualTakenAt)
        val audit = db.doseDao().observeAudit(morning).first()
        assertEquals(listOf(DoseStatus.TAKEN to DoseStatus.MISSED, DoseStatus.PENDING to DoseStatus.TAKEN), audit.map { it.fromStatus to it.toStatus })
        assertEquals("Tapped by mistake", audit.first().reason)
        actions.correct(morning, DoseStatus.TAKEN, "Asha", null)
        assertEquals(9.0, stock(), 0.0)
    }

    @Test fun `insufficient stock is recorded honestly and clamps at zero`() = runBlocking {
        engine.reconcile("a")
        db.inventoryDao().upsert(db.inventoryDao().forMedicine("m1")!!.copy(currentQuantity = 0.5))
        val r = actions.markTaken(morning, "Asha")
        assertTrue(r is DoseActionResult.InsufficientStock)
        assertEquals(0.0, stock(), 0.0)
        actions.correct(morning, DoseStatus.SKIPPED, "Asha", null)
        assertEquals("only what was deducted is restored", 0.5, stock(), 0.0)
    }

    @Test fun `caregiver actions record who performed them`() = runBlocking {
        engine.reconcile("a")
        actions.markTaken(morning, "Priya (caregiver)")
        assertEquals("Priya (caregiver)", db.doseDao().get(morning)!!.recordedBy)
        assertEquals("Priya (caregiver)", db.doseDao().observeAudit(morning).first().first().changedBy)
    }
}
