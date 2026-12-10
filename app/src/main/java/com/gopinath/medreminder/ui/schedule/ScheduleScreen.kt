package com.gopinath.medreminder.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.DropdownField
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.domain.ScheduleGenerator
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.reminder.ReminderEngine
import com.gopinath.medreminder.ui.home.TimelineRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject

enum class CalView { DAY, WEEK, MONTH }

data class CalFilters(val view: CalView = CalView.DAY, val date: LocalDate = LocalDate.now(), val memberId: String? = null, val medicineId: String? = null, val status: DoseStatus? = null)

data class CalUi(
    val f: CalFilters = CalFilters(),
    val items: List<DoseItem> = emptyList(),
    val members: List<FamilyMemberEntity> = emptyList(),
    val medicines: List<MedicineWithDetails> = emptyList(),
    val use24h: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val doses: DoseRepository, medicines: MedicineRepository, family: FamilyRepository, settings: SettingsRepository, private val time: TimeProvider,
) : ViewModel() {
    val filters = MutableStateFlow(CalFilters(date = time.today()))

    private fun range(f: CalFilters): Pair<LocalDate, LocalDate> = when (f.view) {
        CalView.DAY -> f.date to f.date
        CalView.WEEK -> f.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
        CalView.MONTH -> YearMonth.from(f.date).let { it.atDay(1) to it.atEndOfMonth() }
    }

    val ui = combine(
        filters.flatMapLatest { f -> val (a, b) = range(f); doses.itemsBetween(time.startOfDay(a), time.startOfDay(b.plusDays(1))) },
        filters, family.members, medicines.medicines, settings.settings,
    ) { stored, f, members, meds, s ->
        val (a, b) = range(f)
        // Beyond the stored horizon, show projected occurrences so the calendar can look ahead.
        val horizonEnd = time.today().plusDays(ReminderEngine.HORIZON_DAYS)
        val projected = if (b.isAfter(horizonEnd)) project(meds, members, maxOf(a, horizonEnd.plusDays(1)), b, s.meals) else emptyList()
        val all = (stored + projected).filter {
            (f.memberId == null || it.dose.familyMemberId == f.memberId) && (f.medicineId == null || it.dose.medicineId == f.medicineId) &&
                (f.status == null || it.dose.status == f.status || (f.status == DoseStatus.PENDING && it.dose.status.isOpen))
        }.sortedBy { it.dose.scheduledAt }
        CalUi(f, all, members, meds.filter { !it.medicine.deleted }, s.use24h)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalUi())

    private fun project(meds: List<MedicineWithDetails>, members: List<FamilyMemberEntity>, from: LocalDate, to: LocalDate, meals: com.gopinath.medreminder.domain.MealTimes): List<DoseItem> {
        val byId = members.associateBy { it.id }
        return meds.filter { it.medicine.status == MedicineStatus.ACTIVE && !it.medicine.deleted }.flatMap { m ->
            m.schedules.filter { it.isActive }.flatMap { s ->
                ScheduleGenerator.generate(m.medicine, s, from, to, time.zone(), meals).map { o ->
                    DoseItem(
                        DoseRecordEntity(o.doseId, m.medicine.id, s.id, m.medicine.familyMemberId, o.instantMillis, o.local.toString(), o.quantity, updatedAt = 0),
                        m.medicine.medicineName, m.medicine.strength, m.medicine.dosageUnit, m.medicine.medicineType, m.medicine.instructions, m.medicine.photoPath,
                        byId[m.medicine.familyMemberId]?.name ?: "", byId[m.medicine.familyMemberId]?.colorIndex ?: 0, s.foodInstruction, s.customInstruction, s.reminderEnabled,
                    )
                }
            }
        }
    }

    fun set(block: CalFilters.() -> CalFilters) = filters.update(block)
    fun shift(dir: Int) = filters.update { f ->
        f.copy(date = when (f.view) { CalView.DAY -> f.date.plusDays(dir.toLong()); CalView.WEEK -> f.date.plusWeeks(dir.toLong()); CalView.MONTH -> f.date.plusMonths(dir.toLong()) })
    }
    fun today() = time.today()
}

@Composable
fun ScheduleScreen(nav: NavHostController, vm: ScheduleViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val f = ui.f
    Scaffold(
        topBar = { MedTopBar("Schedule", actions = { IconButton(onClick = { nav.navigate(Routes.history()) }) { Icon(Icons.Outlined.History, "Dose history") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { nav.navigate(Routes.addMedicine()) }, containerColor = MaterialTheme.colorScheme.primary) { Icon(Icons.Filled.Add, "Add medicine") } },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 96.dp)) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CalView.entries.forEachIndexed { i, v ->
                        SegmentedButton(selected = f.view == v, onClick = { vm.set { copy(view = v) } }, shape = SegmentedButtonDefaults.itemShape(i, CalView.entries.size)) {
                            Text(v.name.lowercase().replaceFirstChar(Char::uppercase))
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") }
                    Text(
                        when (f.view) {
                            CalView.DAY -> Fmt.dayHeader(f.date)
                            CalView.WEEK -> f.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { "${Fmt.dateShort(it)} – ${Fmt.dateShort(it.plusDays(6))}" }
                            CalView.MONTH -> "${f.date.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${f.date.year}"
                        }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    )
                    IconButton(onClick = { vm.shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next") }
                }
                if (f.date != vm.today()) TextButton(onClick = { vm.set { copy(date = vm.today()) } }, modifier = Modifier.fillMaxWidth()) { Text("Jump to today") }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    listOf(null, DoseStatus.TAKEN, DoseStatus.PENDING, DoseStatus.MISSED, DoseStatus.SKIPPED).forEach { st ->
                        FilterChip(f.status == st, { vm.set { copy(status = st) } }, label = { Text(when (st) { null -> "All"; DoseStatus.TAKEN -> "Completed"; DoseStatus.PENDING -> "Upcoming"; else -> st.label }) })
                    }
                }
            }
            item {
                Row(Modifier.padding(vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    if (ui.members.size > 1) DropdownField("Member", ui.members.firstOrNull { it.id == f.memberId }, listOf(null) + ui.members, { it?.name ?: "Everyone" }, { m -> vm.set { copy(memberId = m?.id) } }, Modifier.weight(1f))
                    DropdownField("Medicine", ui.medicines.firstOrNull { it.medicine.id == f.medicineId }, listOf(null) + ui.medicines, { it?.medicine?.medicineName ?: "All medicines" }, { m -> vm.set { copy(medicineId = m?.medicine?.id) } }, Modifier.weight(1f))
                }
            }
            when (f.view) {
                CalView.MONTH -> item { MonthGrid(f.date, ui.items, vm.today()) { d -> vm.set { copy(date = d, view = CalView.DAY) } } }
                CalView.WEEK -> item { WeekStrip(f.date, ui.items, vm.today()) { d -> vm.set { copy(date = d, view = CalView.DAY) } } }
                CalView.DAY -> Unit
            }
            val groups = ui.items.groupBy { java.time.Instant.ofEpochMilli(it.dose.scheduledAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
            if (ui.items.isEmpty()) item { EmptyState(Icons.Outlined.EventAvailable, "No doses", "Nothing scheduled for this period with the current filters.") }
            if (f.view != CalView.MONTH) groups.forEach { (day, list) ->
                if (f.view != CalView.DAY) item(key = "h$day") { Text(Fmt.dayHeader(day), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Space.m, bottom = Space.xs)) }
                items(list, key = { it.dose.id }) { item ->
                    TimelineRow(item, ui.use24h, isLast = item == list.last()) { if (item.dose.updatedAt != 0L) nav.navigate(Routes.dose(item.dose.id)) else nav.navigate(Routes.medicine(item.dose.medicineId)) }
                }
            }
        }
    }
}

@Composable
private fun statusColor(s: DoseStatus): Color {
    val c = LocalStatusColors.current
    return when (s) { DoseStatus.TAKEN -> c.success; DoseStatus.MISSED -> c.danger; DoseStatus.SNOOZED -> c.warning; DoseStatus.SKIPPED, DoseStatus.CANCELLED -> c.muted; DoseStatus.PENDING -> MaterialTheme.colorScheme.primary }
}

@Composable
private fun DayDots(items: List<DoseItem>) {
    val statuses = items.map { it.dose.status }.distinct().sortedBy { it.ordinal }.take(4)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { statuses.forEach { Box(Modifier.size(6.dp).clip(CircleShape).background(statusColor(it))) } }
}

@Composable
private fun WeekStrip(date: LocalDate, items: List<DoseItem>, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val byDay = items.groupBy { java.time.Instant.ofEpochMilli(it.dose.scheduledAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
    Row(Modifier.fillMaxWidth().padding(vertical = Space.s), horizontalArrangement = Arrangement.SpaceBetween) {
        (0..6).forEach { i ->
            val d = start.plusDays(i.toLong())
            val list = byDay[d].orEmpty()
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(if (d == today) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { onPick(d) }.padding(vertical = Space.s)
                    .semantics(mergeDescendants = true) { contentDescription = "${Fmt.dayHeader(d)}, ${list.size} doses" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp)); DayDots(list)
            }
        }
    }
}

@Composable
private fun MonthGrid(date: LocalDate, items: List<DoseItem>, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val ym = YearMonth.from(date)
    val byDay = items.groupBy { java.time.Instant.ofEpochMilli(it.dose.scheduledAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
    val lead = ym.atDay(1).dayOfWeek.value - 1
    val cells = List(lead) { null } + (1..ym.lengthOfMonth()).map { ym.atDay(it) }
    Column(Modifier.padding(vertical = Space.s)) {
        Row { DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        cells.chunked(7).forEach { week ->
            Row {
                (0..6).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (d != null) {
                            val list = byDay[d].orEmpty()
                            Column(
                                Modifier.fillMaxSize().clip(MaterialTheme.shapes.small).background(if (d == today) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                                    .clickable { onPick(d) }.semantics(mergeDescendants = true) { contentDescription = "${Fmt.date(d)}, ${list.size} doses" },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(2.dp)); DayDots(list)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            listOf(DoseStatus.TAKEN to "Taken", DoseStatus.PENDING to "Upcoming", DoseStatus.MISSED to "Missed", DoseStatus.SKIPPED to "Skipped").forEach { (s, l) ->
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor(s))); Spacer(Modifier.size(4.dp)); Text(l, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}
