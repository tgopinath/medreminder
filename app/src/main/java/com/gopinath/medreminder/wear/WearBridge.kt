package com.gopinath.medreminder.wear

import android.content.Context
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.reminder.DoseActionResult
import com.gopinath.medreminder.reminder.DoseActions
import com.gopinath.medreminder.wearprotocol.WatchAction
import com.gopinath.medreminder.wearprotocol.WatchActionType
import com.gopinath.medreminder.wearprotocol.WatchDose
import com.gopinath.medreminder.wearprotocol.WatchStatus
import com.gopinath.medreminder.wearprotocol.WatchToday
import com.gopinath.medreminder.wearprotocol.WearProtocol
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps a paired Wear OS watch up to date with today's doses, and records the watch's Taken / Skip /
 * Snooze through [DoseActions] like any other tap, so stock, history and alarms stay consistent.
 * Without a watch (or without Play services) publishing just fails quietly.
 */
@Singleton
class WearBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val settings: SettingsRepository,
    private val actions: DoseActions,
) {
    /** Republishes whenever today's doses change, and when the day rolls over. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(scope: CoroutineScope) = scope.launch {
        val days = flow { while (true) { emit(time.today()); delay(60_000) } }.distinctUntilChanged()
        days.flatMapLatest { day ->
            val from = day.atStartOfDay(time.zone()).toInstant().toEpochMilli()
            val to = day.plusDays(1).atStartOfDay(time.zone()).toInstant().toEpochMilli()
            combine(db.doseDao().observeItemsBetween(from, to), settings.settings.map { it.use24h }.distinctUntilChanged()) { items, use24 -> build(day, items, use24) }
        }.collect { publish(it) }
    }

    fun build(day: LocalDate, items: List<DoseItem>, use24h: Boolean): WatchToday {
        val members = items.map { it.memberName }.distinct().size
        return WatchToday(day.toString(), items.mapNotNull { i -> toWatch(i, use24h, members > 1) }, time.now())
    }

    private fun toWatch(i: DoseItem, use24h: Boolean, showMember: Boolean): WatchDose? {
        val status = when (i.dose.status) {
            DoseStatus.PENDING -> WatchStatus.PENDING; DoseStatus.SNOOZED -> WatchStatus.SNOOZED; DoseStatus.TAKEN -> WatchStatus.TAKEN
            DoseStatus.SKIPPED -> WatchStatus.SKIPPED; DoseStatus.MISSED -> WatchStatus.MISSED; DoseStatus.CANCELLED -> return null
        }
        val name = listOfNotNull(i.medicineName, i.strength?.takeIf { it.isNotBlank() }).joinToString(" ")
        val detail = listOfNotNull(Fmt.dose(i.dose.dosageQuantity, i.dosageUnit), i.foodInstruction?.takeIf { it != FoodInstruction.NONE }?.label?.lowercase())
            .joinToString(" · ")
        return WatchDose(i.dose.id, Fmt.time(i.dose.scheduledAt, use24h, time.zone()), i.dose.scheduledAt, name, detail, i.memberName.takeIf { showMember }, status)
    }

    private suspend fun publish(today: WatchToday) {
        runCatching {
            val req = PutDataMapRequest.create(WearProtocol.TODAY_PATH).apply { dataMap.putString(WearProtocol.TODAY_KEY, WearProtocol.encode(today)) }
            Wearable.getDataClient(context).putDataItem(req.asPutDataRequest().setUrgent()).await()
        }
    }

    /** A request from the watch. The actor shown in history is the user's name plus "(watch)". */
    suspend fun handle(action: WatchAction, actor: String): DoseActionResult = when (action.type) {
        WatchActionType.TAKEN -> actions.markTaken(action.doseId, "$actor (watch)")
        WatchActionType.SKIP -> actions.skip(action.doseId, "$actor (watch)", reason = "Skipped on watch")
        WatchActionType.SNOOZE -> actions.snooze(action.doseId, WearProtocol.SNOOZE_MINUTES, "$actor (watch)")
    }
}
