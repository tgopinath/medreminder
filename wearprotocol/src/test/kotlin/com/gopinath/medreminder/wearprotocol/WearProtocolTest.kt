package com.gopinath.medreminder.wearprotocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearProtocolTest {
    private val today = WatchToday("2026-12-16", listOf(
        WatchDose("s1@2026-12-16T08:00", "08:00", 1, "Metformin 500 mg", "1 tablet · after food", null, WatchStatus.TAKEN),
        WatchDose("s2@2026-12-16T20:00", "20:00", 2, "Vitamin D", "1 capsule", "Amma", WatchStatus.PENDING),
    ), 99)

    @Test fun todayRoundTrips() {
        val back = WearProtocol.decodeToday(WearProtocol.encode(today))
        assertEquals(today, back)
        assertEquals("Vitamin D", back!!.next!!.medicine)
        assertEquals(1, back.takenCount)
    }

    @Test fun actionsRoundTripAndBadInputIsIgnored() {
        val a = WatchAction("s2@2026-12-16T20:00", WatchActionType.TAKEN)
        assertEquals(a, WearProtocol.decodeAction(WearProtocol.encode(a)))
        assertNull(WearProtocol.decodeAction("nope".toByteArray()))
        assertNull(WearProtocol.decodeAction("""{"doseId":"","type":"TAKEN"}""".toByteArray()))
        assertNull(WearProtocol.decodeAction("""{"doseId":"x","type":"DELETE"}""".toByteArray()))
        assertNull(WearProtocol.decodeToday("{}"))
    }
}
