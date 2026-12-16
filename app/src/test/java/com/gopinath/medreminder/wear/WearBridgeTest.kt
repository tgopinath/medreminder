package com.gopinath.medreminder.wear

import androidx.test.core.app.ApplicationProvider
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.reminder.DoseActionResult
import com.gopinath.medreminder.reminder.EngineTestBase
import com.gopinath.medreminder.wearprotocol.WatchAction
import com.gopinath.medreminder.wearprotocol.WatchActionType
import com.gopinath.medreminder.wearprotocol.WatchStatus
import com.gopinath.medreminder.wearprotocol.WearProtocol
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WearBridgeTest : EngineTestBase() {
    private fun bridge() = WearBridge(ApplicationProvider.getApplicationContext(), db, time, settings, actions)
    private fun dayRange() = d0.atStartOfDay(time.zone()).toInstant().toEpochMilli() to d0.plusDays(1).atStartOfDay(time.zone()).toInstant().toEpochMilli()

    @Test fun todaysDosesAreSentToTheWatch() = runBlocking {
        engine.reconcile("a")
        val (from, to) = dayRange()
        val today = bridge().build(d0, db.doseDao().observeItemsBetween(from, to).first(), use24h = true)
        assertEquals(d0.toString(), today.date)
        assertEquals(listOf("08:00", "20:00"), today.doses.map { it.time })
        assertEquals(WatchStatus.PENDING, today.doses[0].status)
        assertNull(today.doses[0].member) // only one family member
        // Survives the trip over the Data Layer.
        assertEquals(today, WearProtocol.decodeToday(WearProtocol.encode(today)))
    }

    @Test fun takenOnTheWatchIsRecordedLikeAPhoneTap() = runBlocking {
        engine.reconcile("a")
        val id = doseId(d0.atTime(8, 0))
        val stockBefore = db.inventoryDao().forMedicine("m1")!!.currentQuantity
        assertEquals(DoseActionResult.Done, bridge().handle(WatchAction(id, WatchActionType.TAKEN), "Asha"))
        assertEquals(DoseStatus.TAKEN, db.doseDao().get(id)!!.status)
        assertEquals(stockBefore - 1, db.inventoryDao().forMedicine("m1")!!.currentQuantity, 1e-9)
        assertEquals("Asha (watch)", db.doseDao().get(id)!!.recordedBy)
        // A second tap (e.g. a resent message) changes nothing.
        assertEquals(DoseActionResult.AlreadyRecorded, bridge().handle(WatchAction(id, WatchActionType.TAKEN), "Asha"))
        assertEquals(stockBefore - 1, db.inventoryDao().forMedicine("m1")!!.currentQuantity, 1e-9)
    }

    @Test fun snoozeAndSkipFromTheWatch() = runBlocking {
        engine.reconcile("a")
        assertEquals(DoseActionResult.Done, bridge().handle(WatchAction(doseId(d0.atTime(8, 0)), WatchActionType.SNOOZE), "Asha"))
        assertEquals(DoseStatus.SNOOZED, db.doseDao().get(doseId(d0.atTime(8, 0)))!!.status)
        assertEquals(DoseActionResult.Done, bridge().handle(WatchAction(doseId(d0.atTime(20, 0)), WatchActionType.SKIP), "Asha"))
        assertEquals(DoseStatus.SKIPPED, db.doseDao().get(doseId(d0.atTime(20, 0)))!!.status)
        assertEquals(DoseActionResult.NotFound, bridge().handle(WatchAction("nope", WatchActionType.TAKEN), "Asha"))
    }
}
