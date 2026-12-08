package com.gopinath.medreminder.ui.common

import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.domain.InventoryCalculator
import com.gopinath.medreminder.domain.RefillEstimate
import com.gopinath.medreminder.domain.ScheduleGenerator
import com.gopinath.medreminder.domain.StockStatus
import java.time.LocalDate
import java.time.ZoneId

data class StockInfo(val status: StockStatus, val estimate: RefillEstimate)

fun MedicineWithDetails.stockInfo(alertDays: Int, today: LocalDate, zone: ZoneId): StockInfo? {
    val inv = inventory ?: return null
    val daily = inv.dailyConsumptionOverride ?: if (medicine.status == MedicineStatus.ACTIVE) ScheduleGenerator.averageDailyConsumption(medicine, schedules, today, zone) else 0.0
    return StockInfo(
        InventoryCalculator.status(inv.currentQuantity, inv.lowStockThreshold, inv.expiryDate, today),
        InventoryCalculator.refill(inv.currentQuantity, daily, inv.lowStockThreshold, alertDays, today),
    )
}

fun greeting(hour: Int) = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hello" }
