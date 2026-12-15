package com.gopinath.medreminder.ui.medicines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.domain.FamilyPermissions
import com.gopinath.medreminder.domain.PrnCheck
import com.gopinath.medreminder.domain.PrnRules
import com.gopinath.medreminder.domain.ScheduleText
import com.gopinath.medreminder.reminder.DoseActionResult
import com.gopinath.medreminder.reminder.DoseActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PrnItem(val medicine: MedicineWithDetails, val check: PrnCheck, val canRecord: Boolean)
data class PrnUi(val items: List<PrnItem> = emptyList(), val use24h: Boolean = false, val now: Long = 0)

/** As-needed medicines with where each stands against its limits, and logging a dose. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AsNeededViewModel @Inject constructor(
    medicines: MedicineRepository, doses: DoseRepository, settings: SettingsRepository,
    private val time: TimeProvider, private val actions: DoseActions, private val session: UserSession,
) : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private val ticker = flow { while (true) { emit(time.now()); delay(30_000) } }
    // Look back far enough to know when each medicine was last taken.
    private val recent = ticker.map { it / 3_600_000L }.distinctUntilChanged().flatMapLatest { doses.prnTakenSince(time.now() - 30L * PrnRules.DAY_MS) }

    val ui = combine(medicines.medicines, recent, settings.settings, ticker) { meds, taken, s, now ->
        val byMed = taken.groupBy { it.medicineId }
        PrnUi(
            meds.filter { it.medicine.asNeeded && it.medicine.status == MedicineStatus.ACTIVE && !it.medicine.deleted }.map { m ->
                PrnItem(m, PrnRules.check(byMed[m.medicine.id].orEmpty().map { it.scheduledAt }, now, m.medicine.prnMinGapMinutes, m.medicine.prnMaxPer24h),
                    canRecord = m.member?.let { FamilyPermissions.canRecordDoses(it.myRole) } ?: true)
            },
            s.use24h, now,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PrnUi())

    fun log(item: PrnItem) = viewModelScope.launch {
        _messages.send(when (val r = actions.logAsNeeded(item.medicine.medicine.id, session.actorName())) {
            DoseActionResult.Done -> "${item.medicine.medicine.medicineName} logged"
            is DoseActionResult.InsufficientStock -> "Logged. Stock for ${item.medicine.medicine.medicineName} is now 0 — please recount."
            DoseActionResult.AlreadyRecorded -> "Already logged"
            DoseActionResult.NotFound -> "This medicine no longer exists"
        })
    }
}

/** Why a dose now would be outside the user's own limits, in plain words. */
fun prnWarning(item: PrnItem, use24h: Boolean): String {
    val m = item.medicine.medicine
    val parts = buildList {
        if (!item.check.gapOk) add("Your limit is at least ${ScheduleText.gap(m.prnMinGapMinutes ?: 0)} between doses.")
        if (!item.check.maxOk) add("You've logged ${item.check.takenLast24h} in the last 24 hours and your limit is ${m.prnMaxPer24h}.")
        item.check.nextAllowedAt?.let { add("You're within your limits again from ${atText(it, use24h)}.") }
    }
    return parts.joinToString(" ") + " If you're unsure, check with your doctor or pharmacist."
}

/** "14:30", or "16 Dec, 14:30" when it isn't today. */
private fun atText(millis: Long, use24h: Boolean): String {
    val day = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    return if (day == java.time.LocalDate.now()) Fmt.time(millis, use24h) else "${Fmt.dateShort(day)}, ${Fmt.time(millis, use24h)}"
}

@Composable
fun AsNeededCard(item: PrnItem, use24h: Boolean, now: Long, onLog: (PrnItem) -> Unit, onOpen: (() -> Unit)? = null) {
    val m = item.medicine.medicine
    val c = LocalStatusColors.current
    var confirm by remember { mutableStateOf(false) }
    MedCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MedicineAvatar(m.medicineType, m.photoPath, size = 44.dp)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text(m.medicineName + (m.strength?.let { " $it" } ?: ""), style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(Fmt.dose(m.dosageQuantity, m.dosageUnit), item.medicine.member?.name).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(ScheduleText.asNeeded(m), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(Space.s))
        val status = when {
            item.check.lastTakenAt == null -> "Not taken in the last 30 days"
            else -> "Last taken ${Fmt.relative(item.check.lastTakenAt, now)} · ${item.check.takenLast24h} in 24 h"
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        item.check.nextAllowedAt?.let {
            Text("Within your limits again at ${atText(it, use24h)}", style = MaterialTheme.typography.bodySmall, color = c.warning)
        }
        if (item.canRecord) {
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                if (item.check.withinLimits) Button(onClick = { onLog(item) }) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Log a dose now") }
                else OutlinedButton(onClick = { confirm = true }) { Text("Log a dose now") }
            }
        }
    }
    if (confirm) ConfirmDialog(
        "Outside your limits", prnWarning(item, use24h), "Log anyway", { onLog(item); confirm = false }, { confirm = false }, dismiss = "Don't log",
    )
}

@Composable
fun AsNeededList(vm: AsNeededViewModel, onOpen: (String) -> Unit, medicineId: String? = null, header: @Composable () -> Unit = {}) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val items = ui.items.filter { medicineId == null || it.medicine.medicine.id == medicineId }
    if (items.isEmpty()) return
    header()
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        items.forEach { item -> AsNeededCard(item, ui.use24h, ui.now, vm::log, onOpen = if (medicineId == null) ({ onOpen(item.medicine.medicine.id) }) else null) }
    }
}
