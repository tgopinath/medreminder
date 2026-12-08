package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DomainRulesTest {
    private fun dose(id: String, at: Long, status: DoseStatus, updated: Long = 0) =
        DoseRecordEntity(id, "m", "s", "f", at, "", 1.0, status, updatedAt = updated)

    @Test fun `adherence ignores future, pending, snoozed and cancelled doses`() {
        val now = 1_000L
        val doses = listOf(
            dose("a", 100, DoseStatus.TAKEN), dose("b", 200, DoseStatus.TAKEN), dose("c", 300, DoseStatus.MISSED), dose("d", 400, DoseStatus.SKIPPED),
            dose("e", 500, DoseStatus.PENDING), dose("f", 600, DoseStatus.SNOOZED), dose("g", 700, DoseStatus.CANCELLED), dose("h", 5_000, DoseStatus.TAKEN),
        )
        val a = AdherenceCalculator.calculate(doses, now)
        assertEquals(4, a.eligible)
        assertEquals(50, a.percent)
        assertNull(AdherenceCalculator.calculate(listOf(dose("x", 5_000, DoseStatus.PENDING)), now).percent)
    }

    @Test fun `missed dose overview counts`() {
        val o = OverviewCalculator.forDay(listOf(dose("a", 1, DoseStatus.TAKEN), dose("b", 2, DoseStatus.MISSED), dose("c", 3, DoseStatus.PENDING), dose("d", 4, DoseStatus.SNOOZED), dose("e", 5, DoseStatus.CANCELLED)))
        assertEquals(4, o.total); assertEquals(1, o.taken); assertEquals(2, o.upcoming); assertEquals(1, o.missed)
    }

    @Test fun `refill estimate matches the spec example`() {
        val today = LocalDate.of(2026, 5, 1)
        val e = InventoryCalculator.refill(currentQuantity = 8.0, dailyUsage = 1.0, lowStockThreshold = 5.0, alertLeadDays = 3, today = today)
        assertEquals(8, e.daysRemaining)
        assertEquals(today.plusDays(8), e.expectedRunOutDate)
        assertEquals(today.plusDays(5), e.refillByDate)
        assertFalse(e.needsRefill)
        assertTrue(InventoryCalculator.refill(5.0, 1.0, 5.0, 3, today).needsRefill)
        assertTrue("lead time triggers before the unit threshold", InventoryCalculator.refill(14.0, 2.0, 1.0, 7, today).needsRefill)
        assertNull("as-needed medicine has no run-out date", InventoryCalculator.refill(10.0, 0.0, 2.0, 7, today).daysRemaining)
    }

    @Test fun `stock status priority`() {
        val t = LocalDate.of(2026, 5, 1)
        assertEquals(StockStatus.EXPIRED, InventoryCalculator.status(50.0, 5.0, t.minusDays(1).toEpochDay(), t))
        assertEquals(StockStatus.OUT_OF_STOCK, InventoryCalculator.status(0.0, 5.0, null, t))
        assertEquals(StockStatus.LOW_STOCK, InventoryCalculator.status(4.0, 5.0, t.plusDays(10).toEpochDay(), t))
        assertEquals(StockStatus.EXPIRING_SOON, InventoryCalculator.status(40.0, 5.0, t.plusDays(10).toEpochDay(), t))
        assertEquals(StockStatus.IN_STOCK, InventoryCalculator.status(40.0, 5.0, t.plusDays(90).toEpochDay(), t))
    }

    @Test fun `family permissions protect medicine details`() {
        assertTrue(FamilyPermissions.canViewMedicineDetails(FamilyRole.CAREGIVER))
        assertTrue(FamilyPermissions.canRecordDoses(FamilyRole.CAREGIVER))
        assertFalse(FamilyPermissions.canEditMedicines(FamilyRole.CAREGIVER))
        assertFalse(FamilyPermissions.canViewMedicineDetails(FamilyRole.VIEWER))
        assertFalse(FamilyPermissions.canRecordDoses(FamilyRole.VIEWER))
        assertTrue(FamilyPermissions.canSeeCompletionSummary(FamilyRole.VIEWER))
        assertTrue(FamilyPermissions.canManageSharing(FamilyRole.OWNER))
    }

    @Test fun `plan limits`() {
        assertTrue(PlanLimits.canAddActiveMedicine(false, 4)); assertFalse(PlanLimits.canAddActiveMedicine(false, 5)); assertTrue(PlanLimits.canAddActiveMedicine(true, 500))
        assertTrue(PlanLimits.canAddProfile(false, 0)); assertFalse(PlanLimits.canAddProfile(false, 1)); assertTrue(PlanLimits.canAddProfile(true, 9)); assertFalse(PlanLimits.canAddProfile(true, 10))
    }

    @Test fun `offline sync conflict resolution never reopens a resolved dose`() {
        val localTaken = dose("a", 1, DoseStatus.TAKEN, updated = 10)
        val remotePendingNewer = dose("a", 1, DoseStatus.PENDING, updated = 99)
        assertFalse(ConflictResolver.pickDose(localTaken, remotePendingNewer))
        assertTrue(ConflictResolver.pickDose(dose("a", 1, DoseStatus.PENDING, 50), dose("a", 1, DoseStatus.TAKEN, 20)))
        assertTrue("newer resolved wins", ConflictResolver.pickDose(dose("a", 1, DoseStatus.MISSED, 10), dose("a", 1, DoseStatus.TAKEN, 20)))
        assertFalse("older resolved loses", ConflictResolver.pickDose(dose("a", 1, DoseStatus.TAKEN, 30), dose("a", 1, DoseStatus.MISSED, 20)))
        assertTrue(ConflictResolver.pickDose(null, remotePendingNewer))
        assertTrue(ConflictResolver.pick(1L, 2L) { it }); assertFalse(ConflictResolver.pick(3L, 2L) { it })
    }

    @Test fun `schedule validation catches invalid schedules`() {
        fun d(type: ScheduleType, times: List<String>, days: Set<Int> = emptySet(), h: Int? = null, x: Int? = null, dose: Double? = 1.0, end: Long? = null) =
            ScheduleValidator.validate(ScheduleDraft(type, times, days, h, x, dose, 100, end))
        assertNull(d(ScheduleType.TWICE_DAILY, listOf("08:00", "20:00")))
        assertTrue(d(ScheduleType.TWICE_DAILY, listOf("08:00")) != null)
        assertTrue(d(ScheduleType.CUSTOM_TIMES, listOf("08:00", "08:00")) != null)
        assertTrue(d(ScheduleType.CUSTOM_TIMES, emptyList()) != null)
        assertTrue(d(ScheduleType.SPECIFIC_DAYS, listOf("08:00")) != null)
        assertNull(d(ScheduleType.SPECIFIC_DAYS, listOf("08:00"), days = setOf(1)))
        assertTrue(d(ScheduleType.EVERY_X_HOURS, listOf("08:00"), h = 0) != null)
        assertTrue(d(ScheduleType.EVERY_X_DAYS, listOf("08:00"), x = null) != null)
        assertTrue(d(ScheduleType.ONCE_DAILY, listOf("08:00"), dose = 0.0) != null)
        assertTrue(d(ScheduleType.ONCE_DAILY, listOf("08:00"), end = 50) != null)
    }
}
