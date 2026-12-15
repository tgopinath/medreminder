package com.gopinath.medreminder.ui.medicines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.KeyValue
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.Pill
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.StockStatusPill
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.domain.FamilyPermissions
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.ui.common.stockInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MedicineDetailViewModel @Inject constructor(handle: SavedStateHandle, private val repo: MedicineRepository, settings: SettingsRepository, val time: TimeProvider) : ViewModel() {
    val id: String = handle["id"]!!
    val state = combine(repo.medicine(id), settings.settings) { m, s -> m to s }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    val deleted = mutableStateOf(false)

    fun setStatus(s: MedicineStatus) = viewModelScope.launch {
        runCatching { repo.setStatus(id, s) }.onSuccess {
            _messages.send(when (s) { MedicineStatus.PAUSED -> "Paused. Future reminders are cancelled; history is kept."; MedicineStatus.STOPPED -> "Stopped. Future reminders are cancelled; history is kept."; else -> "Resumed. Reminders are back on." })
        }.onFailure { _messages.send(it.message ?: "Couldn't update") }
    }
    fun delete() = viewModelScope.launch { repo.delete(id); deleted.value = true }
}

@Composable
fun MedicineDetailScreen(nav: NavHostController, vm: MedicineDetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(vm.deleted.value) { if (vm.deleted.value) nav.popBackStack() }
    val (m, s) = state ?: return
    if (m == null) return
    val role = m.member?.myRole ?: FamilyRole.OWNER
    val canEdit = FamilyPermissions.canEditMedicines(role)

    Scaffold(
        topBar = {
            MedTopBar("Medicine details", onBack = { nav.popBackStack() }, actions = {
                if (canEdit && !m.medicine.deleted) IconButton(onClick = { nav.navigate(Routes.editMedicine(m.medicine.id)) }) { Icon(Icons.Outlined.Edit, "Edit") }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl)) {
            Header(m)
            if (m.medicine.deleted) { Spacer(Modifier.height(Space.m)); InfoBanner("This medicine was deleted. Its dose history is kept for your records.") }
            SectionHeader("Dosage")
            MedCard {
                KeyValue("Type", m.medicine.medicineType.label)
                KeyValue("Strength", m.medicine.strength ?: "—")
                KeyValue("Dose", Fmt.dose(m.medicine.dosageQuantity, m.medicine.dosageUnit))
                KeyValue("Category", m.medicine.category.label)
                KeyValue("For", m.member?.let { "${it.name} (${it.relationship.label})" } ?: "—")
                m.medicine.genericName?.let { KeyValue("Generic name", it) }
                m.medicine.prescribedBy?.let { KeyValue("Prescribed by", it) }
            }
            if (m.medicine.asNeeded) {
                val prn: AsNeededViewModel = hiltViewModel()
                LaunchedEffect(Unit) { prn.messages.collect { snackbar.showSnackbar(it) } }
                AsNeededList(prn, onOpen = {}, medicineId = m.medicine.id) { SectionHeader("As needed") }
            }
            SectionHeader("Schedule")
            MedCard {
                val active = m.schedules.filter { it.isActive }
                Text(scheduleSummary(m, s.use24h), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(Space.s))
                KeyValue("Start date", Fmt.date(m.medicine.startDate))
                KeyValue("End date", m.medicine.endDate?.let { Fmt.date(it) } ?: "Ongoing")
                val food = active.map { it.foodInstruction }.filter { it != FoodInstruction.NONE }.distinct()
                KeyValue("Food", food.joinToString { it.label }.ifBlank { "Any time" })
                active.mapNotNull { it.customInstruction }.distinct().forEach { KeyValue("Instruction", it) }
                KeyValue("Reminders", if (m.medicine.asNeeded) "None (as needed)" else if (active.any { it.reminderEnabled }) "On" else "Off")
            }
            val info = m.stockInfo(s.refillAlertDays, vm.time.today(), vm.time.zone())
            if (m.inventory != null && info != null) {
                SectionHeader("Stock", action = "Refill & stock", onAction = { nav.navigate(Routes.refill(m.medicine.id)) })
                MedCard(onClick = { nav.navigate(Routes.refill(m.medicine.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${Fmt.quantity(m.inventory.currentQuantity)} ${m.inventory.unit.label.lowercase()} remaining", style = MaterialTheme.typography.titleMedium)
                            Text("Estimated from doses recorded" + (info.estimate.daysRemaining?.let { " · ~$it days left" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StockStatusPill(info.status)
                    }
                    Spacer(Modifier.height(Space.s))
                    KeyValue("Expiry date", Fmt.date(m.inventory.expiryDate))
                }
            }
            if (!m.medicine.instructions.isNullOrBlank() || !m.medicine.notes.isNullOrBlank()) {
                SectionHeader("Notes")
                MedCard {
                    m.medicine.instructions?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    if (!m.medicine.instructions.isNullOrBlank() && !m.medicine.notes.isNullOrBlank()) HorizontalDivider(Modifier.padding(vertical = Space.s))
                    m.medicine.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            SectionHeader("Actions")
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                SecondaryButton("Dose history", { nav.navigate(Routes.history(m.medicine.familyMemberId)) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.History)
                if (canEdit && !m.medicine.deleted) {
                    SecondaryButton("Edit", { nav.navigate(Routes.editMedicine(m.medicine.id)) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Edit)
                    when (m.medicine.status) {
                        MedicineStatus.ACTIVE -> {
                            SecondaryButton("Pause", { confirm = "pause" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Pause)
                            SecondaryButton("Stop", { confirm = "stop" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.StopCircle)
                        }
                        MedicineStatus.PAUSED -> {
                            SecondaryButton("Resume", { vm.setStatus(MedicineStatus.ACTIVE) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.PlayArrow)
                            SecondaryButton("Stop", { confirm = "stop" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.StopCircle)
                        }
                        MedicineStatus.STOPPED -> SecondaryButton("Resume", { vm.setStatus(MedicineStatus.ACTIVE) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.PlayArrow)
                    }
                    SecondaryButton("Delete", { confirm = "delete" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Delete)
                }
                if (!canEdit) InfoBanner("${m.member?.name ?: "The owner"} manages this medicine. You can view it and record doses.")
            }
        }
    }
    when (confirm) {
        "pause" -> ConfirmDialog("Pause ${m.medicine.medicineName}?", "Upcoming reminders will be cancelled until you resume. Past doses stay in history.", "Pause",
            { vm.setStatus(MedicineStatus.PAUSED); confirm = null }, { confirm = null })
        "stop" -> ConfirmDialog("Stop ${m.medicine.medicineName}?", "This ends the course today and cancels future reminders. Dose history is kept.", "Stop",
            { vm.setStatus(MedicineStatus.STOPPED); confirm = null }, { confirm = null }, destructive = true)
        "delete" -> ConfirmDialog("Delete ${m.medicine.medicineName}?", "It will be removed from your lists and all future reminders cancelled. Past dose records are kept in history so your records stay complete.", "Delete",
            { vm.delete(); confirm = null }, { confirm = null }, destructive = true)
    }
}

@Composable
private fun Header(m: MedicineWithDetails) {
    Row(Modifier.padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
        MedicineAvatar(m.medicine.medicineType, m.medicine.photoPath, size = 72.dp)
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(m.medicine.medicineName, style = MaterialTheme.typography.headlineMedium)
            Text(listOfNotNull(m.medicine.strength, m.medicine.medicineType.label).joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.xs))
            val c = LocalStatusColors.current
            val (fg, bg) = when (m.medicine.status) { MedicineStatus.ACTIVE -> c.success to c.successContainer; MedicineStatus.PAUSED -> c.warning to c.warningContainer; MedicineStatus.STOPPED -> c.muted to c.mutedContainer }
            Pill(m.medicine.status.label, fg, bg)
        }
    }
}
