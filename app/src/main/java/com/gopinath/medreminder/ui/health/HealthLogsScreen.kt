package com.gopinath.medreminder.ui.health

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.DateField
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.TimePickerDialog
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.HealthLogEntity
import com.gopinath.medreminder.data.db.HealthLogType
import com.gopinath.medreminder.data.db.SugarContext
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.HealthRepository
import com.gopinath.medreminder.ui.common.CollectMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

data class HealthLogsUi(
    val members: List<FamilyMemberEntity> = emptyList(),
    val memberId: String? = null,
    val type: HealthLogType = HealthLogType.BLOOD_PRESSURE,
    val logs: List<HealthLogEntity> = emptyList(),
    val use24h: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HealthLogsViewModel @Inject constructor(
    family: FamilyRepository, private val repo: HealthRepository, settings: SettingsRepository, val time: TimeProvider,
) : ViewModel() {
    val member = MutableStateFlow<String?>(null)
    val type = MutableStateFlow(HealthLogType.BLOOD_PRESSURE)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val ui = combine(family.members, member, type, settings.settings) { members, m, t, s -> HealthLogsUi(members, m ?: members.firstOrNull()?.id, t, use24h = s.use24h) }
        .flatMapLatest { base ->
            val id = base.memberId ?: return@flatMapLatest flowOf(base)
            repo.logs(id, base.type).let { f -> combine(f, flowOf(base)) { logs, b -> b.copy(logs = logs) } }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthLogsUi())

    /** Returns an error to show in the dialog, or null when saved. */
    suspend fun add(at: Long, v1: String, v2: String, v3: String, context: SugarContext?, notes: String): String? {
        val u = ui.value
        val id = u.memberId ?: return "Add a profile first."
        return runCatching {
            repo.addLog(id, u.type, at, v1.toNum(), v2.toNum(), v3.toNum(), context?.name, notes)
        }.fold({ _messages.send("${u.type.label} saved"); null }, { it.message ?: "Couldn't save" })
    }

    fun delete(id: String) = viewModelScope.launch { repo.deleteLog(id); _messages.send("Reading deleted") }

    private fun String.toNum() = trim().replace(',', '.').ifBlank { null }?.toDoubleOrNull()
}

@Composable
fun HealthLogsScreen(nav: NavHostController, vm: HealthLogsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CollectMessages(vm.messages, snackbar)
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HealthLogEntity?>(null) }
    val c = LocalStatusColors.current

    Scaffold(
        topBar = { MedTopBar("Health logs", onBack = { nav.popBackStack() }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add reading") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 96.dp)) {
            item { MemberPicker(ui.members, ui.memberId, { vm.member.value = it }, Modifier.padding(bottom = Space.s)) }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    HealthLogType.entries.forEach { t -> FilterChip(ui.type == t, { vm.type.value = t }, label = { Text(t.label) }) }
                }
                Spacer(Modifier.height(Space.s))
            }
            item {
                MedCard {
                    Text("${ui.type.label} trend", style = MaterialTheme.typography.titleSmall)
                    Text(ui.type.unit + " · last ${minOf(ui.logs.size, 30)} readings", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(Space.s))
                    val recent = ui.logs.take(30)
                    val series = when (ui.type) {
                        HealthLogType.BLOOD_PRESSURE -> listOf(
                            ChartSeries("Systolic", MaterialTheme.colorScheme.primary, recent.map { it.measuredAt to it.value1 }),
                            ChartSeries("Diastolic", c.warning, recent.mapNotNull { l -> l.value2?.let { l.measuredAt to it } }),
                        )
                        else -> listOf(ChartSeries(ui.type.label, MaterialTheme.colorScheme.primary, recent.map { it.measuredAt to it.value1 }))
                    }
                    TrendChart(series, ui.type.unit)
                }
                Spacer(Modifier.height(Space.s))
                Text("Readings are for your records and your doctor. MedReminder doesn't judge whether a reading is high or low.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ui.logs.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, "No readings yet", "Add a ${ui.type.label.lowercase()} reading to start a log.") }
            items(ui.logs, key = { it.id }) { l ->
                Spacer(Modifier.height(Space.s))
                MedCard(contentPadding = PaddingValues(start = Space.m, top = Space.s, bottom = Space.s, end = Space.xs)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(readingText(l), style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull("${Fmt.dateOfMillis(l.measuredAt)}, ${Fmt.time(l.measuredAt, ui.use24h)}", l.sugarContext?.label, l.notes).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { deleting = l }) { Icon(Icons.Outlined.Delete, "Delete reading") }
                    }
                }
            }
        }
    }
    if (adding) AddReadingDialog(ui.type, ui.use24h, vm.time, onDismiss = { adding = false }) { at, a, b, p, ctx, notes -> vm.add(at, a, b, p, ctx, notes) }
    deleting?.let { l ->
        ConfirmDialog("Delete this reading?", "${readingText(l)} on ${Fmt.dateOfMillis(l.measuredAt)} will be removed.", "Delete",
            { vm.delete(l.id); deleting = null }, { deleting = null }, destructive = true)
    }
}

fun readingText(l: HealthLogEntity): String = when (l.type) {
    HealthLogType.BLOOD_PRESSURE -> "${Fmt.quantity(l.value1)}/${Fmt.quantity(l.value2 ?: 0.0)} mmHg" + (l.value3?.let { " · pulse ${Fmt.quantity(it)}" } ?: "")
    HealthLogType.BLOOD_SUGAR -> "${Fmt.quantity(l.value1)} mg/dL"
    HealthLogType.WEIGHT -> "${Fmt.quantity(l.value1)} kg"
}

@Composable
private fun AddReadingDialog(
    type: HealthLogType, use24h: Boolean, time: TimeProvider, onDismiss: () -> Unit,
    onSave: suspend (Long, String, String, String, SugarContext?, String) -> String?,
) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("") }
    var ctx by remember { mutableStateOf(SugarContext.FASTING) }
    var notes by remember { mutableStateOf("") }
    val now = time.zoned(time.now())
    var date by remember { mutableStateOf(now.toLocalDate()) }
    var clock by remember { mutableStateOf(now.toLocalTime().withSecond(0).withNano(0)) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${type.label.lowercase()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { InfoBanner(it, tone = BannerTone.DANGER); Spacer(Modifier.height(Space.s)) }
                when (type) {
                    HealthLogType.BLOOD_PRESSURE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            MedTextField(a, { a = it }, "Top (systolic)", Modifier.weight(1f), keyboardType = KeyboardType.Number)
                            MedTextField(b, { b = it }, "Bottom (diastolic)", Modifier.weight(1f), keyboardType = KeyboardType.Number)
                        }
                        Spacer(Modifier.height(Space.s))
                        MedTextField(p, { p = it }, "Pulse (optional)", keyboardType = KeyboardType.Number)
                    }
                    HealthLogType.BLOOD_SUGAR -> {
                        MedTextField(a, { a = it }, "Blood sugar (mg/dL)", keyboardType = KeyboardType.Decimal)
                        Spacer(Modifier.height(Space.s))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SugarContext.entries.forEach { s -> FilterChip(ctx == s, { ctx = s }, label = { Text(s.label) }) }
                        }
                    }
                    HealthLogType.WEIGHT -> MedTextField(a, { a = it }, "Weight (kg)", keyboardType = KeyboardType.Decimal)
                }
                Spacer(Modifier.height(Space.s))
                DateField("Date", date, { d -> d?.let { date = it } })
                Spacer(Modifier.height(Space.xs))
                AssistChip(onClick = { picking = true }, label = { Text("Time: ${Fmt.time(clock, use24h)}") })
                Spacer(Modifier.height(Space.xs))
                MedTextField(notes, { notes = it }, "Note (optional)", placeholder = "e.g. Left arm, after a walk")
            }
        },
        confirmButton = {
            TextButton(enabled = !saving, onClick = {
                saving = true
                scope.launch {
                    val at = date.atTime(clock).atZone(time.zone()).toInstant().toEpochMilli()
                    error = onSave(at, a, b, p, if (type == HealthLogType.BLOOD_SUGAR) ctx else null, notes)
                    saving = false
                    if (error == null) onDismiss()
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picking) TimePickerDialog(clock, use24h, onDismiss = { picking = false }) { clock = it; picking = false }
}

