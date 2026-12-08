package com.gopinath.medreminder.reminder

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.NotificationType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.NotificationRepository
import com.gopinath.medreminder.domain.InventoryCalculator
import com.gopinath.medreminder.domain.ScheduleGenerator
import com.gopinath.medreminder.domain.StockStatus
import com.gopinath.medreminder.sync.SyncManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.util.concurrent.TimeUnit

object Workers {
    fun ensurePeriodic(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork("reconcile", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ReconcileWorker>(15, TimeUnit.MINUTES).build())
        wm.enqueueUniquePeriodicWork("refill-check", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<RefillCheckWorker>(12, TimeUnit.HOURS).build())
        wm.enqueueUniquePeriodicWork(
            "sync", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build(),
        )
    }

    fun syncNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "sync-now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED)).build(),
        )
    }

    fun refillCheckNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("refill-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RefillCheckWorker>().build())
    }
}

/** Tops up the dose horizon, re-arms alarms and detects missed doses. */
@HiltWorker
class ReconcileWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: ReminderEngine,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = runCatching { engine.reconcile("periodic") }.fold({ Result.success() }, { Result.retry() })
}

/** Low-stock, refill-date and expiry checks. One in-app entry per medicine per day (stable keys). */
@HiltWorker
class RefillCheckWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val settings: SettingsRepository,
    private val notifications: NotificationRepository,
    private val notifier: DoseNotifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = settings.current()
        val today = time.today()
        val meds = db.medicineDao().getAllNotDeleted().filter { it.status == MedicineStatus.ACTIVE }.associateBy { it.id }
        for (inv in db.inventoryDao().getAll()) {
            val med = meds[inv.medicineId] ?: continue
            val schedules = db.scheduleDao().forMedicine(med.id)
            val daily = inv.dailyConsumptionOverride ?: ScheduleGenerator.averageDailyConsumption(med, schedules, today, time.zone())
            val est = InventoryCalculator.refill(inv.currentQuantity, daily, inv.lowStockThreshold, s.refillAlertDays, today)
            val status = InventoryCalculator.status(inv.currentQuantity, inv.lowStockThreshold, inv.expiryDate, today)
            val day = today.toString()
            when {
                status == StockStatus.EXPIRED -> alert("expired-${med.id}-$day", NotificationType.EXPIRY_ALERT, DoseNotifier_CH_STOCK, "${med.medicineName} has expired", "Expired on ${Fmt.date(inv.expiryDate)}. Check with your pharmacist before taking it.", med.familyMemberId, med.id)
                status == StockStatus.OUT_OF_STOCK -> alert("out-${med.id}-$day", NotificationType.LOW_STOCK, DoseNotifier_CH_STOCK, "${med.medicineName} is out of stock", "Estimated stock is 0. Refill or recount when you can.", med.familyMemberId, med.id)
                est.needsRefill -> alert("refill-${med.id}-$day", NotificationType.REFILL_ALERT, DoseNotifier_CH_STOCK, "Time to refill ${med.medicineName}",
                    "About ${Fmt.quantity(inv.currentQuantity)} left" + (est.daysRemaining?.let { " — roughly $it days at your current schedule (estimate)." } ?: "."), med.familyMemberId, med.id)
                status == StockStatus.EXPIRING_SOON -> alert("expiring-${med.id}-$day", NotificationType.EXPIRY_ALERT, DoseNotifier_CH_STOCK, "${med.medicineName} expires soon", "Expires on ${Fmt.date(inv.expiryDate)}.", med.familyMemberId, med.id)
            }
            inv.refillReminderDate?.let { d ->
                if (LocalDate.ofEpochDay(d) == today) alert("refill-date-${med.id}-$day", NotificationType.REFILL_ALERT, DoseNotifier_CH_STOCK, "Refill reminder: ${med.medicineName}", "You asked to be reminded to refill today.", med.familyMemberId, med.id)
            }
        }
        return Result.success()
    }

    private suspend fun alert(key: String, type: NotificationType, channel: String, title: String, body: String, memberId: String, medicineId: String) {
        val s = settings.current()
        notifications.log(type, title, body, memberId, medicineId, key = key)
        notifier.showAlert(key, channel, if (s.hideNamesOnLockScreen) type.label.removeSuffix("s") else title, if (s.hideNamesOnLockScreen) "Open MedReminder for details." else body, s)
    }

    private companion object { const val DoseNotifier_CH_STOCK = AndroidDoseNotifier.CH_STOCK }
}

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncManager,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (sync.syncNow()) {
        is SyncManager.Outcome.Failed -> if (runAttemptCount < 3) Result.retry() else Result.failure()
        else -> Result.success()
    }
}
