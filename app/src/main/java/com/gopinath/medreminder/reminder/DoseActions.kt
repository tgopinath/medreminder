package com.gopinath.medreminder.reminder

import androidx.room.withTransaction
import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseAuditEntity
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.StockTransactionEntity
import com.gopinath.medreminder.data.db.StockTransactionType
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DoseActionResult {
    data object Done : DoseActionResult
    /** The dose was already in the requested state (e.g. "Taken" tapped twice) — nothing changed. */
    data object AlreadyRecorded : DoseActionResult
    data object NotFound : DoseActionResult
    /** Recorded, but stock on hand was lower than the dose; stock is now 0 and should be recounted. */
    data class InsufficientStock(val available: Double) : DoseActionResult
}

/**
 * Every dose state change goes through here, inside a database transaction, with an audit row.
 * Stock is deducted only when a dose becomes Taken and is restored if that is later corrected.
 */
@Singleton
class DoseActions @Inject constructor(
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val engine: ReminderEngine,
    private val alarms: AlarmScheduler,
) {
    suspend fun markTaken(doseId: String, actor: String, takenAt: Long = time.now()): DoseActionResult =
        change(doseId, DoseStatus.TAKEN, actor, reason = null, takenAt = takenAt)

    suspend fun skip(doseId: String, actor: String, reason: String? = null): DoseActionResult =
        change(doseId, DoseStatus.SKIPPED, actor, reason)

    /** Creates a temporary reminder; the dose's scheduled time and the schedule itself are unchanged. */
    suspend fun snooze(doseId: String, minutes: Int, actor: String): DoseActionResult {
        val now = time.now()
        val until = now + minutes * 60_000L
        val result = db.withTransaction {
            val d = db.doseDao().get(doseId) ?: return@withTransaction DoseActionResult.NotFound
            if (!d.status.isOpen) return@withTransaction DoseActionResult.AlreadyRecorded
            db.doseDao().upsert(d.copy(status = DoseStatus.SNOOZED, snoozedUntil = until, updatedAt = now))
            db.doseDao().insertAudit(DoseAuditEntity(Ids.new(), d.id, d.status, DoseStatus.SNOOZED, actor, now, "Snoozed $minutes min"))
            DoseActionResult.Done
        }
        if (result == DoseActionResult.Done) {
            engine.cancelAll(doseId)
            engine.armSnooze(doseId, until)
        }
        return result
    }

    /** Fix a mistaken record from history. Keeps the previous value in the audit trail. */
    suspend fun correct(doseId: String, newStatus: DoseStatus, actor: String, reason: String?, takenAt: Long? = null): DoseActionResult {
        require(newStatus in setOf(DoseStatus.TAKEN, DoseStatus.MISSED, DoseStatus.SKIPPED)) { "Unsupported correction" }
        return change(doseId, newStatus, actor, reason?.ifBlank { null } ?: "Corrected", takenAt = takenAt, isCorrection = true)
    }

    private suspend fun change(
        doseId: String, target: DoseStatus, actor: String, reason: String?, takenAt: Long? = null, isCorrection: Boolean = false,
    ): DoseActionResult {
        val now = time.now()
        val result = db.withTransaction {
            val d = db.doseDao().get(doseId) ?: return@withTransaction DoseActionResult.NotFound
            if (d.status == target) return@withTransaction DoseActionResult.AlreadyRecorded
            if (!isCorrection && !d.status.isOpen) return@withTransaction DoseActionResult.AlreadyRecorded

            var stockResult: DoseActionResult = DoseActionResult.Done
            var deducted = d.stockDeducted
            val inv = db.inventoryDao().forMedicine(d.medicineId)
            if (inv != null) {
                if (target == DoseStatus.TAKEN && d.stockDeducted == 0.0) {
                    val available = inv.currentQuantity.coerceAtLeast(0.0)
                    val take = minOf(available, d.dosageQuantity)
                    if (available < d.dosageQuantity) stockResult = DoseActionResult.InsufficientStock(available)
                    db.inventoryDao().upsert(inv.copy(currentQuantity = available - take, updatedAt = now))
                    db.inventoryDao().insertTransaction(StockTransactionEntity(Ids.new(), d.medicineId, if (isCorrection) StockTransactionType.CORRECTION else StockTransactionType.DOSE_TAKEN, -take, now, doseId = d.id))
                    deducted = take
                } else if (target != DoseStatus.TAKEN && d.stockDeducted > 0.0) {
                    db.inventoryDao().upsert(inv.copy(currentQuantity = inv.currentQuantity + d.stockDeducted, updatedAt = now))
                    db.inventoryDao().insertTransaction(StockTransactionEntity(Ids.new(), d.medicineId, StockTransactionType.CORRECTION, d.stockDeducted, now, doseId = d.id, notes = "Restored: dose changed to ${target.label}"))
                    deducted = 0.0
                }
            }
            val updated: DoseRecordEntity = d.copy(
                status = target,
                actualTakenAt = if (target == DoseStatus.TAKEN) (takenAt ?: now) else null,
                recordedBy = actor,
                snoozedUntil = null,
                stockDeducted = deducted,
                updatedAt = now,
            )
            db.doseDao().upsert(updated)
            db.doseDao().insertAudit(DoseAuditEntity(Ids.new(), d.id, d.status, target, actor, now, reason))
            stockResult
        }
        if (result != DoseActionResult.NotFound && result != DoseActionResult.AlreadyRecorded) engine.cancelAll(doseId)
        if (result == DoseActionResult.AlreadyRecorded) engine.cancelAll(doseId) // clear a stale notification anyway
        return result
    }
}
