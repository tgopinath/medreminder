package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import java.time.LocalDate
import kotlin.math.floor

data class Adherence(val taken: Int, val missed: Int, val skipped: Int) {
    val eligible: Int get() = taken + missed + skipped
    /** 0..100, or null when there is nothing eligible yet. */
    val percent: Int? get() = if (eligible == 0) null else Math.round(taken * 100.0 / eligible).toInt()
}

object AdherenceCalculator {
    /**
     * Only doses that are due (scheduled at or before [now]) and resolved count. Future, pending,
     * snoozed and cancelled doses are excluded so they never drag the percentage down.
     */
    fun calculate(doses: List<DoseRecordEntity>, now: Long): Adherence {
        // As-needed doses have no schedule to keep to, so they never count towards adherence.
        val due = doses.filter { it.scheduledAt <= now && !PrnRules.isPrn(it) }
        return Adherence(
            taken = due.count { it.status == DoseStatus.TAKEN },
            missed = due.count { it.status == DoseStatus.MISSED },
            skipped = due.count { it.status == DoseStatus.SKIPPED },
        )
    }
}

data class DayOverview(val total: Int, val taken: Int, val upcoming: Int, val missed: Int, val skipped: Int)

object OverviewCalculator {
    fun forDay(doses: List<DoseRecordEntity>): DayOverview {
        val live = doses.filter { it.status != DoseStatus.CANCELLED && !PrnRules.isPrn(it) }
        return DayOverview(
            total = live.size,
            taken = live.count { it.status == DoseStatus.TAKEN },
            upcoming = live.count { it.status.isOpen },
            missed = live.count { it.status == DoseStatus.MISSED },
            skipped = live.count { it.status == DoseStatus.SKIPPED },
        )
    }
}

enum class StockStatus(val label: String) { IN_STOCK("In stock"), LOW_STOCK("Low stock"), OUT_OF_STOCK("Out of stock"), EXPIRING_SOON("Expiring soon"), EXPIRED("Expired") }

data class RefillEstimate(
    val dailyUsage: Double,
    /** Whole days the estimated stock lasts, or null when the medicine isn't consumed on a schedule. */
    val daysRemaining: Int?,
    val expectedRunOutDate: LocalDate?,
    /** Day to reorder: run-out date minus the alert lead time, never before today. */
    val refillByDate: LocalDate?,
    val needsRefill: Boolean,
)

object InventoryCalculator {
    const val EXPIRING_SOON_DAYS = 30L

    fun refill(currentQuantity: Double, dailyUsage: Double, lowStockThreshold: Double, alertLeadDays: Int, today: LocalDate): RefillEstimate {
        if (dailyUsage <= 0.0) {
            return RefillEstimate(0.0, null, null, null, needsRefill = currentQuantity <= lowStockThreshold)
        }
        val days = floor(currentQuantity.coerceAtLeast(0.0) / dailyUsage).toInt()
        val runOut = today.plusDays(days.toLong())
        val refillBy = runOut.minusDays(alertLeadDays.toLong()).let { if (it.isBefore(today)) today else it }
        return RefillEstimate(
            dailyUsage = dailyUsage,
            daysRemaining = days,
            expectedRunOutDate = runOut,
            refillByDate = refillBy,
            needsRefill = currentQuantity <= lowStockThreshold || days <= alertLeadDays,
        )
    }

    /** Most urgent status first: expired > out of stock > low > expiring soon > in stock. */
    fun status(currentQuantity: Double, lowStockThreshold: Double, expiryEpochDay: Long?, today: LocalDate): StockStatus {
        val expiry = expiryEpochDay?.let(LocalDate::ofEpochDay)
        return when {
            expiry != null && expiry.isBefore(today) -> StockStatus.EXPIRED
            currentQuantity <= 0.0 -> StockStatus.OUT_OF_STOCK
            currentQuantity <= lowStockThreshold -> StockStatus.LOW_STOCK
            expiry != null && !expiry.isAfter(today.plusDays(EXPIRING_SOON_DAYS)) -> StockStatus.EXPIRING_SOON
            else -> StockStatus.IN_STOCK
        }
    }
}
