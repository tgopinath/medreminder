package com.gopinath.medreminder.watch

import com.gopinath.medreminder.wearprotocol.WatchActionType
import com.gopinath.medreminder.wearprotocol.WatchDose
import com.gopinath.medreminder.wearprotocol.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class StateLabelTest {
    private val d = WatchDose("id", "08:00", 0, "Metformin", "1 tablet", null, WatchStatus.PENDING)

    @Test fun labels() {
        assertEquals("Due 08:00", stateLabel(d, null))
        assertEquals("Taken ✓", stateLabel(d, WatchActionType.TAKEN)) // shown at once, before the phone confirms
        assertEquals("Snoozed 10 min", stateLabel(d, WatchActionType.SNOOZE))
        assertEquals("Missed", stateLabel(d.copy(status = WatchStatus.MISSED), null))
    }
}
