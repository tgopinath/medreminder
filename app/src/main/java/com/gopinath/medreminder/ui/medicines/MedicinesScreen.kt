package com.gopinath.medreminder.ui.medicines

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.Pill
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.StockStatusPill
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.domain.ScheduleGenerator
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.ui.common.stockInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class MedicinesUi(val items: List<MedicineWithDetails> = emptyList(), val members: List<com.gopinath.medreminder.data.db.FamilyMemberEntity> = emptyList(), val settings: AppSettings = AppSettings())

@HiltViewModel
class MedicinesViewModel @Inject constructor(repo: MedicineRepository, family: FamilyRepository, settings: SettingsRepository, val time: TimeProvider) : ViewModel() {
    val ui = combine(repo.medicines, family.members, settings.settings) { m, f, s -> MedicinesUi(m, f, s) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MedicinesUi())
}

fun scheduleSummary(m: MedicineWithDetails, use24h: Boolean): String {
    val active = m.schedules.filter { it.isActive }
    if (active.isEmpty()) return "No schedule"
    return active.joinToString(" + ") { s ->
        val times = ScheduleGenerator.parseTimes(s.reminderTimes).joinToString(", ") { Fmt.time(it, use24h) }
        when (s.scheduleType) {
            com.gopinath.medreminder.data.db.ScheduleType.EVERY_X_HOURS -> "Every ${s.intervalHours}h from $times"
            com.gopinath.medreminder.data.db.ScheduleType.EVERY_X_DAYS -> "Every ${s.intervalDays} days · $times"
            com.gopinath.medreminder.data.db.ScheduleType.SPECIFIC_DAYS -> ScheduleGenerator.parseDays(s.selectedDays).sorted().joinToString("/") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) } + " · $times"
            com.gopinath.medreminder.data.db.ScheduleType.AROUND_MEALS -> com.gopinath.medreminder.domain.MealAnchor.parseAll(s.reminderTimes).joinToString(", ") { it.label }.replaceFirstChar(Char::uppercase)
            com.gopinath.medreminder.data.db.ScheduleType.ONE_TIME -> "Once on ${Fmt.date(s.startDate)} · $times"
            else -> "${s.scheduleType.label} · $times"
        }
    }
}

@Composable
fun MedicinesScreen(nav: NavHostController, vm: MedicinesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var member by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<MedicineStatus?>(MedicineStatus.ACTIVE) }
    var searching by remember { mutableStateOf(false) }
    val filtered = ui.items.filter {
        (member == null || it.medicine.familyMemberId == member) && (status == null || it.medicine.status == status) &&
            (query.isBlank() || it.medicine.medicineName.contains(query, true) || it.medicine.genericName?.contains(query, true) == true)
    }
    Scaffold(
        topBar = {
            MedTopBar("Medicines", actions = {
                IconButton(onClick = { searching = !searching }) { Icon(Icons.Outlined.Search, "Search medicines") }
                IconButton(onClick = { nav.navigate(Routes.INVENTORY) }) { Icon(Icons.Outlined.Inventory2, "Inventory") }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.addMedicine()) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add medicine") },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(Space.s + 2.dp)) {
            if (searching) item { MedTextField(query, { query = it }, "Search by name") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    listOf(MedicineStatus.ACTIVE, MedicineStatus.PAUSED, MedicineStatus.STOPPED, null).forEach { s ->
                        FilterChip(selected = status == s, onClick = { status = s }, label = { Text(s?.label ?: "All") })
                    }
                }
            }
            if (ui.members.size > 1) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    FilterChip(selected = member == null, onClick = { member = null }, label = { Text("Everyone") })
                    ui.members.forEach { m -> FilterChip(selected = member == m.id, onClick = { member = m.id }, label = { Text(m.name) }) }
                }
            }
            if (filtered.isEmpty()) item {
                EmptyState(Icons.Outlined.MedicalServices, if (ui.items.isEmpty()) "No medicines yet" else "Nothing matches",
                    if (ui.items.isEmpty()) "Add a medicine to create its schedule and reminders." else "Try a different filter.",
                    action = if (ui.items.isEmpty()) "Add medicine" else null, onAction = { nav.navigate(Routes.addMedicine()) })
            }
            items(filtered, key = { it.medicine.id }) { m -> MedicineRow(m, ui.settings, vm.time) { nav.navigate(Routes.medicine(m.medicine.id)) } }
        }
    }
}

@Composable
private fun MedicineRow(m: MedicineWithDetails, s: AppSettings, time: TimeProvider, onClick: () -> Unit) {
    val info = m.stockInfo(s.refillAlertDays, time.today(), time.zone())
    MedCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MedicineAvatar(m.medicine.medicineType, m.medicine.photoPath)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text(m.medicine.medicineName + (m.medicine.strength?.let { " $it" } ?: ""), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Fmt.dose(m.medicine.dosageQuantity, m.medicine.dosageUnit)} · ${m.member?.name ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(scheduleSummary(m, s.use24h), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (info != null || m.medicine.status != MedicineStatus.ACTIVE) {
            Spacer(Modifier.height(Space.s + 2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                if (m.medicine.status != MedicineStatus.ACTIVE) {
                    val c = LocalStatusColors.current
                    Pill(m.medicine.status.label, c.muted, c.mutedContainer)
                }
                if (info != null) {
                    StockStatusPill(info.status)
                    Text("${Fmt.quantity(m.inventory!!.currentQuantity)} left" + (info.estimate.daysRemaining?.let { " · ~$it days" } ?: ""),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
