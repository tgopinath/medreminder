package com.gopinath.medreminder.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.DoseStatusPill
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.KeyValue
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.domain.FamilyPermissions
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.reminder.DoseActionResult
import com.gopinath.medreminder.reminder.DoseActions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DoseDetailViewModel @Inject constructor(
    handle: SavedStateHandle, doses: DoseRepository, settings: SettingsRepository, private val actions: DoseActions,
    private val session: UserSession, private val time: TimeProvider, db: MedDatabase,
) : ViewModel() {
    val id: String = android.net.Uri.decode(handle.get<String>("id")!!)
    val state = combine(doses.item(id), doses.audit(id), settings.settings, db.familyDao().observeAll()) { item, audit, s, members ->
        DoseDetailState(item, audit, s.use24h, s.snoozeMinutes, members.firstOrNull { it.id == item?.dose?.familyMemberId }?.myRole ?: FamilyRole.OWNER, time.now())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private suspend fun report(r: DoseActionResult, ok: String) = _messages.send(when (r) {
        DoseActionResult.Done -> ok
        DoseActionResult.AlreadyRecorded -> "Already recorded — nothing changed."
        DoseActionResult.NotFound -> "This dose no longer exists."
        is DoseActionResult.InsufficientStock -> "Recorded. Stock is now 0 — please recount in Inventory."
    })

    fun taken() = viewModelScope.launch { report(actions.markTaken(id, session.actorName()), "Marked as taken") }
    fun snooze(min: Int) = viewModelScope.launch { report(actions.snooze(id, min, session.actorName()), "Snoozed for $min min") }
    fun skip() = viewModelScope.launch { report(actions.skip(id, session.actorName()), "Marked as skipped") }
    fun correct(status: DoseStatus, reason: String) = viewModelScope.launch { report(actions.correct(id, status, session.actorName(), reason), "Record corrected. The previous value is kept in the audit trail.") }
}

data class DoseDetailState(val item: com.gopinath.medreminder.data.db.DoseItem?, val audit: List<com.gopinath.medreminder.data.db.DoseAuditEntity>, val use24h: Boolean, val snooze: Int, val role: FamilyRole, val now: Long)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoseDetailScreen(nav: NavHostController, vm: DoseDetailViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var correcting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    Scaffold(topBar = { MedTopBar("Dose", onBack = { nav.popBackStack() }) }, snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val s = st ?: return@Scaffold
        val item = s.item
        if (item == null) { Text("This dose isn't available any more.", Modifier.padding(pad).padding(Space.screen)); return@Scaffold }
        val d = item.dose
        val canRecord = FamilyPermissions.canRecordDoses(s.role)
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Space.s)) {
                MedicineAvatar(item.medicineType, item.photoPath, size = 64.dp)
                Spacer(Modifier.width(Space.m))
                Column(Modifier.weight(1f)) {
                    Text(item.medicineName, style = MaterialTheme.typography.headlineSmall)
                    Text(listOfNotNull(item.strength, Fmt.dose(d.dosageQuantity, item.dosageUnit)).joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DoseStatusPill(d.status)
            }
            Spacer(Modifier.height(Space.m))
            MedCard {
                KeyValue("For", item.memberName)
                KeyValue("Scheduled", "${Fmt.dateOfMillis(d.scheduledAt)}, ${Fmt.time(d.scheduledAt, s.use24h)}")
                d.snoozedUntil?.let { KeyValue("Snoozed until", Fmt.time(it, s.use24h)) }
                d.actualTakenAt?.let { KeyValue("Taken at", "${Fmt.dateOfMillis(it)}, ${Fmt.time(it, s.use24h)}") }
                d.recordedBy?.let { KeyValue("Recorded by", it) }
                item.foodInstruction?.takeIf { it != FoodInstruction.NONE }?.let { KeyValue("Food", it.label) }
                item.customInstruction?.takeIf { it.isNotBlank() }?.let { KeyValue("Instruction", it) }
            }
            Spacer(Modifier.height(Space.m))
            if (!canRecord) InfoBanner("You can see this dose but your access doesn't allow recording it.")
            else if (d.status.isOpen) {
                if (d.scheduledAt > s.now + 6 * 3_600_000L) InfoBanner("This dose is more than 6 hours away. Record it only if it was actually taken.")
                Spacer(Modifier.height(Space.s))
                PrimaryButton("Mark as Taken", vm::taken, Modifier.fillMaxWidth(), icon = Icons.Filled.Check)
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SecondaryButton("Snooze ${s.snooze}m", { vm.snooze(s.snooze) }, Modifier.weight(1f), icon = Icons.Outlined.Snooze)
                    SecondaryButton("Skip", vm::skip, Modifier.weight(1f), icon = Icons.Outlined.SkipNext)
                }
            } else if (d.status != DoseStatus.CANCELLED) {
                SecondaryButton("Correct this record", { correcting = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.EditNote)
            }
            TextButton(onClick = { nav.navigate(Routes.medicine(d.medicineId)) }) { Text("View medicine") }
            if (s.audit.isNotEmpty()) {
                SectionHeader("Activity")
                MedCard {
                    s.audit.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = Space.s))
                        Text("${a.fromStatus.label} → ${a.toStatus.label}", style = MaterialTheme.typography.titleSmall)
                        Text("${a.changedBy} · ${Fmt.dateOfMillis(a.changedAt)} ${Fmt.time(a.changedAt, s.use24h)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        a.reason?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
        if (correcting) {
            var target by remember { mutableStateOf(if (d.status == DoseStatus.TAKEN) DoseStatus.MISSED else DoseStatus.TAKEN) }
            var reason by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { correcting = false },
                title = { Text("Correct this dose") },
                text = {
                    Column {
                        Text("Currently: ${d.status.label}. Choose what actually happened.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(Space.s))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            listOf(DoseStatus.TAKEN, DoseStatus.MISSED, DoseStatus.SKIPPED).filter { it != d.status }.forEach { o -> FilterChip(target == o, { target = o }, label = { Text(o.label) }) }
                        }
                        Spacer(Modifier.height(Space.s))
                        MedTextField(reason, { reason = it }, "Reason (optional)")
                        Spacer(Modifier.height(Space.xs))
                        Text("Stock is adjusted automatically, and the change is kept in the activity log.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = { TextButton(onClick = { vm.correct(target, reason); correcting = false }) { Text("Save correction") } },
                dismissButton = { TextButton(onClick = { correcting = false }) { Text("Cancel") } },
            )
        }
    }
}
