package com.gopinath.medreminder.ui.history

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.DateField
import com.gopinath.medreminder.core.designsystem.DropdownField
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.ProgressBar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.DataExporter
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.domain.Adherence
import com.gopinath.medreminder.domain.AdherenceCalculator
import com.gopinath.medreminder.domain.PlanLimits
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.ui.home.TimelineRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

enum class HistoryRange(val label: String) { TODAY("Today"), YESTERDAY("Yesterday"), WEEK("Last 7 days"), MONTH("Last 30 days"), CUSTOM("Custom") }

data class HistoryFilters(
    val range: HistoryRange = HistoryRange.WEEK, val from: LocalDate = LocalDate.now().minusDays(6), val to: LocalDate = LocalDate.now(),
    val memberId: String? = null, val medicineId: String? = null, val status: DoseStatus? = null,
)

data class HistoryUi(
    val f: HistoryFilters = HistoryFilters(), val items: List<DoseItem> = emptyList(), val adherence: Adherence = Adherence(0, 0, 0),
    val members: List<FamilyMemberEntity> = emptyList(), val medicines: List<MedicineWithDetails> = emptyList(), val use24h: Boolean = false,
    val isPremium: Boolean = false, val limited: Boolean = false,
    val streak: com.gopinath.medreminder.domain.Streak = com.gopinath.medreminder.domain.Streak(0, 0),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    handle: SavedStateHandle, doses: DoseRepository, medicines: MedicineRepository, family: FamilyRepository, settings: SettingsRepository,
    private val time: TimeProvider, private val exporter: DataExporter,
) : ViewModel() {
    val filters = MutableStateFlow(HistoryFilters(from = time.today().minusDays(6), to = time.today(), memberId = handle.get<String>("memberId")?.ifBlank { null }))

    val ui = combine(settings.settings, filters) { s, f -> s to f }.flatMapLatest { (s, f) ->
        val earliest = if (s.isPremium) LocalDate.MIN else time.today().minusDays(PlanLimits.FREE_HISTORY_DAYS - 1)
        val from = maxOf(f.from, earliest)
        val today = time.today()
        val streakDoses = doses.observeBetween(time.startOfDay(today.minusDays(400)), time.startOfDay(today.plusDays(1)))
        combine(doses.itemsBetween(time.startOfDay(from), time.startOfDay(f.to.plusDays(1))), family.members, medicines.medicines, streakDoses) { items, members, meds, all ->
            val now = time.now()
            val past = items.filter { it.dose.scheduledAt <= now }
            val filtered = past.filter {
                (f.memberId == null || it.dose.familyMemberId == f.memberId) && (f.medicineId == null || it.dose.medicineId == f.medicineId) && (f.status == null || it.dose.status == f.status)
            }.sortedByDescending { it.dose.scheduledAt }
            val streak = com.gopinath.medreminder.domain.StreakCalculator.calculate(
                all.filter { (f.memberId == null || it.familyMemberId == f.memberId) && (f.medicineId == null || it.medicineId == f.medicineId) }, today, time.zone(),
            )
            HistoryUi(f, filtered, AdherenceCalculator.calculate(filtered.map { it.dose }, now), members, meds, s.use24h, s.isPremium, limited = from != f.from, streak = streak)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUi())

    fun range(r: HistoryRange) {
        val t = time.today()
        filters.update {
            when (r) {
                HistoryRange.TODAY -> it.copy(range = r, from = t, to = t)
                HistoryRange.YESTERDAY -> it.copy(range = r, from = t.minusDays(1), to = t.minusDays(1))
                HistoryRange.WEEK -> it.copy(range = r, from = t.minusDays(6), to = t)
                HistoryRange.MONTH -> it.copy(range = r, from = t.minusDays(29), to = t)
                HistoryRange.CUSTOM -> it.copy(range = r)
            }
        }
    }
    fun set(block: HistoryFilters.() -> HistoryFilters) = filters.update(block)

    /** PDF for the doctor, for the chosen profile (or everyone) and date range. Medicine filter doesn't apply. */
    suspend fun exportPdf(uri: android.net.Uri) { val f = filters.value; exporter.exportDoctorPdf(uri, f.memberId, f.from, f.to) }

    suspend fun exportCsv(uri: android.net.Uri) { val f = filters.value; exporter.exportHistoryCsv(uri, time.startOfDay(f.from), time.startOfDay(f.to.plusDays(1))) }

    /** Plain-text summary; medicine names are included only if the user chooses. */
    fun report(includeNames: Boolean): String {
        val u = ui.value
        val who = u.members.firstOrNull { it.id == u.f.memberId }?.name ?: "Everyone"
        val sb = StringBuilder("MedReminder adherence report\n$who · ${Fmt.date(u.f.from)} – ${Fmt.date(u.f.to)}\n\n")
        sb.append("Adherence: ${u.adherence.percent?.let { "$it%" } ?: "—"} (${u.adherence.taken} taken, ${u.adherence.missed} missed, ${u.adherence.skipped} skipped)\n")
        sb.append("Streak: ${u.streak.current} days with every dose taken (best ${u.streak.best})\n")
        if (includeNames) {
            sb.append('\n')
            u.items.groupBy { it.medicineName }.forEach { (name, list) ->
                val a = AdherenceCalculator.calculate(list.map { it.dose }, time.now())
                sb.append("• $name: ${a.percent?.let { "$it%" } ?: "—"} (${a.taken}/${a.eligible})\n")
            }
        }
        sb.append("\nBased on doses recorded in MedReminder. Not medical advice.")
        return sb.toString()
    }
}

@Composable
fun HistoryScreen(nav: NavHostController, vm: HistoryViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val f = ui.f
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var shareDialog by remember { mutableStateOf(false) }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch { runCatching { vm.exportPdf(uri) }.onSuccess { snackbar.showSnackbar("Doctor report saved") }.onFailure { snackbar.showSnackbar("Couldn't make the report: ${it.message}") } }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch { runCatching { vm.exportCsv(uri) }.onSuccess { snackbar.showSnackbar("History exported") }.onFailure { snackbar.showSnackbar("Export failed: ${it.message}") } }
    }
    Scaffold(
        topBar = {
            MedTopBar("Dose history", onBack = { nav.popBackStack() }, actions = {
                IconButton(onClick = { shareDialog = true }) { Icon(Icons.Outlined.Share, "Share adherence report") }
                IconButton(onClick = { if (ui.isPremium) pdfLauncher.launch("medreminder-doctor-report.pdf") else nav.navigate(Routes.PREMIUM) }) { Icon(Icons.Outlined.PictureAsPdf, "Doctor report (PDF)") }
                IconButton(onClick = { if (ui.isPremium) exportLauncher.launch("medreminder-history.csv") else nav.navigate(Routes.PREMIUM) }) { Icon(Icons.Outlined.FileDownload, "Export history") }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xl)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    HistoryRange.entries.forEach { r -> FilterChip(f.range == r, { vm.range(r) }, label = { Text(r.label) }) }
                }
            }
            if (f.range == HistoryRange.CUSTOM) item {
                Row(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    DateField("From", f.from, { d -> d?.let { vm.set { copy(from = minOf(it, to)) } } }, Modifier.weight(1f))
                    DateField("To", f.to, { d -> d?.let { vm.set { copy(to = maxOf(it, from)) } } }, Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    if (ui.members.size > 1) DropdownField("Member", ui.members.firstOrNull { it.id == f.memberId }, listOf(null) + ui.members, { it?.name ?: "Everyone" }, { m -> vm.set { copy(memberId = m?.id) } }, Modifier.weight(1f))
                    DropdownField("Medicine", ui.medicines.firstOrNull { it.medicine.id == f.medicineId }, listOf(null) + ui.medicines, { it?.medicine?.medicineName ?: "All" }, { m -> vm.set { copy(medicineId = m?.medicine?.id) } }, Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    listOf(null, DoseStatus.TAKEN, DoseStatus.MISSED, DoseStatus.SKIPPED, DoseStatus.SNOOZED, DoseStatus.PENDING).forEach { s ->
                        FilterChip(f.status == s, { vm.set { copy(status = s) } }, label = { Text(s?.label ?: "Any status") })
                    }
                }
            }
            if (ui.limited) item {
                Spacer(Modifier.height(Space.s))
                InfoBanner("The free plan shows the last ${PlanLimits.FREE_HISTORY_DAYS} days. Older records are kept safely on your device.", tone = BannerTone.WARNING, action = "Upgrade", onAction = { nav.navigate(Routes.PREMIUM) })
            }
            item {
                Spacer(Modifier.height(Space.m))
                AdherenceCard(ui.adherence, ui.streak)
                Spacer(Modifier.height(Space.s))
            }
            if (ui.items.isEmpty()) item { EmptyState(Icons.Outlined.History, "No doses in this range", "Try a wider date range or different filters.") }
            ui.items.groupBy { java.time.Instant.ofEpochMilli(it.dose.scheduledAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.forEach { (day, list) ->
                item(key = "d$day") { Text(Fmt.dayHeader(day), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Space.m, bottom = Space.xs)) }
                items(list, key = { it.dose.id }) { TimelineRow(it, ui.use24h, isLast = it == list.last()) { nav.navigate(Routes.dose(it.dose.id)) } }
            }
        }
    }
    if (shareDialog) {
        var names by remember { mutableStateOf(false) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { shareDialog = false },
            title = { Text("Share adherence report") },
            text = {
                Column {
                    Text("You choose who to send it to. Only a summary for the current filters is shared.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(Space.s))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(names, { names = it })
                        Text("Include medicine names", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    shareDialog = false
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.report(names)), "Share report"))
                }) { Text("Share") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { shareDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AdherenceCard(a: Adherence, streak: com.gopinath.medreminder.domain.Streak) {
    val c = LocalStatusColors.current
    MedCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Adherence", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(a.percent?.let { "$it%" } ?: "—", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${a.taken} taken", style = MaterialTheme.typography.bodyMedium, color = c.success)
                Text("${a.missed} missed", style = MaterialTheme.typography.bodyMedium, color = c.danger)
                Text("${a.skipped} skipped", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
        }
        Spacer(Modifier.height(Space.s))
        ProgressBar((a.percent ?: 0) / 100f)
        Spacer(Modifier.height(Space.xs))
        Text("Streak: ${streak.current} day${if (streak.current == 1) "" else "s"} in a row with every dose taken · Best ${streak.best}", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(Space.xs))
        Text("Counts only doses that were due. Upcoming, pending, cancelled and as-needed doses are excluded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
