package com.gopinath.medreminder.ui.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.DateField
import com.gopinath.medreminder.core.designsystem.DropdownField
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.Pill
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.TimePickerDialog
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.AppointmentEntity
import com.gopinath.medreminder.data.db.AppointmentStatus
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.AppointmentRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.ui.common.CollectMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** Reminder choices, in minutes before the appointment (null = no reminder). */
val ReminderChoices: List<Int?> = listOf(null, 30, 60, 120, 24 * 60)
fun reminderLabel(m: Int?): String = when {
    m == null -> "No reminder"
    m == 24 * 60 -> "1 day before"
    m >= 60 -> "${m / 60} h before"
    else -> "$m min before"
}

data class AppointmentsUi(val upcoming: List<AppointmentEntity> = emptyList(), val past: List<AppointmentEntity> = emptyList(), val members: Map<String, FamilyMemberEntity> = emptyMap(), val use24h: Boolean = false)

@HiltViewModel
class AppointmentsViewModel @Inject constructor(private val repo: AppointmentRepository, family: FamilyRepository, settings: SettingsRepository, private val time: TimeProvider) : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    val ui = combine(repo.all, family.members, settings.settings) { all, members, s ->
        val now = time.now()
        val (up, past) = all.partition { it.status == AppointmentStatus.UPCOMING && it.startsAt > now }
        AppointmentsUi(up.sortedBy { it.startsAt }, past.sortedByDescending { it.startsAt }, members.associateBy { it.id }, s.use24h)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppointmentsUi())

    fun setStatus(a: AppointmentEntity, s: AppointmentStatus) = viewModelScope.launch {
        repo.setStatus(a.id, s)
        _messages.send(if (s == AppointmentStatus.DONE) "Marked as done" else "Appointment cancelled. Its reminder is off.")
    }
    fun delete(a: AppointmentEntity) = viewModelScope.launch { repo.delete(a.id); _messages.send("Appointment deleted") }
}

@Composable
fun AppointmentsScreen(nav: NavHostController, vm: AppointmentsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CollectMessages(vm.messages, snackbar)
    var deleting by remember { mutableStateOf<AppointmentEntity?>(null) }
    Scaffold(
        topBar = { MedTopBar("Appointments", onBack = { nav.popBackStack() }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.editAppointment()) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add appointment") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 96.dp)) {
            if (ui.upcoming.isEmpty() && ui.past.isEmpty()) item {
                EmptyState(Icons.Outlined.Event, "No appointments", "Add a doctor visit and MedReminder will remind you before it.")
            }
            if (ui.upcoming.isNotEmpty()) item { SectionHeader("Upcoming") }
            items(ui.upcoming, key = { it.id }) { a ->
                AppointmentCard(a, ui, onClick = { nav.navigate(Routes.editAppointment(a.id)) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        TextButton(onClick = { vm.setStatus(a, AppointmentStatus.DONE) }) { Text("Mark as done") }
                        TextButton(onClick = { vm.setStatus(a, AppointmentStatus.CANCELLED) }) { Text("Cancel visit") }
                    }
                }
                Spacer(Modifier.height(Space.s))
            }
            if (ui.past.isNotEmpty()) item { SectionHeader("Past") }
            items(ui.past, key = { it.id }) { a ->
                AppointmentCard(a, ui, onClick = { nav.navigate(Routes.editAppointment(a.id)) }) {
                    TextButton(onClick = { deleting = a }) { Text("Delete") }
                }
                Spacer(Modifier.height(Space.s))
            }
        }
    }
    deleting?.let { a ->
        ConfirmDialog("Delete this appointment?", "${a.doctorName} on ${Fmt.dateOfMillis(a.startsAt)} will be removed.", "Delete", { vm.delete(a); deleting = null }, { deleting = null }, destructive = true)
    }
}

@Composable
private fun AppointmentCard(a: AppointmentEntity, ui: AppointmentsUi, onClick: () -> Unit, actions: @Composable () -> Unit) {
    val c = LocalStatusColors.current
    MedCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.doctorName, style = MaterialTheme.typography.titleMedium)
                Text("${Fmt.dateOfMillis(a.startsAt)}, ${Fmt.time(a.startsAt, ui.use24h)}", style = MaterialTheme.typography.bodyMedium)
                val extra = listOfNotNull(a.reason, a.place, ui.members[a.familyMemberId]?.name?.let { "For $it" })
                if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (a.status == AppointmentStatus.UPCOMING) Text(reminderLabel(a.remindMinutesBefore), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            when (a.status) {
                AppointmentStatus.DONE -> Pill("Done", c.success, c.successContainer)
                AppointmentStatus.CANCELLED -> Pill("Cancelled", c.muted, c.mutedContainer)
                AppointmentStatus.UPCOMING -> Unit
            }
        }
        actions()
    }
}

data class AppointmentForm(
    val existing: AppointmentEntity? = null,
    val memberId: String = "",
    val doctor: String = "",
    val reason: String = "",
    val place: String = "",
    val date: LocalDate = LocalDate.now().plusDays(1),
    val time: LocalTime = LocalTime.of(10, 0),
    val remind: Int? = 24 * 60,
    val notes: String = "",
    val error: String? = null,
    val saved: Boolean = false,
    val loaded: Boolean = false,
)

@HiltViewModel
class AppointmentEditViewModel @Inject constructor(
    handle: SavedStateHandle, private val repo: AppointmentRepository, family: FamilyRepository, settings: SettingsRepository, private val clock: TimeProvider,
) : ViewModel() {
    val form = MutableStateFlow(AppointmentForm())
    val members = MutableStateFlow<List<FamilyMemberEntity>>(emptyList())
    var use24h = false; private set

    init {
        val id = handle.get<String>("id").orEmpty()
        viewModelScope.launch {
            use24h = settings.current().use24h
            members.value = family.members.first()
            val a = id.takeIf { it.isNotBlank() }?.let { repo.get(it) }
            form.value = if (a != null) {
                val z = clock.zoned(a.startsAt)
                AppointmentForm(a, a.familyMemberId, a.doctorName, a.reason.orEmpty(), a.place.orEmpty(), z.toLocalDate(), z.toLocalTime().withSecond(0).withNano(0), a.remindMinutesBefore, a.notes.orEmpty(), loaded = true)
            } else AppointmentForm(memberId = members.value.firstOrNull()?.id.orEmpty(), date = clock.today().plusDays(1), loaded = true)
        }
    }

    fun edit(block: AppointmentForm.() -> AppointmentForm) { form.value = form.value.block().copy(error = null) }

    fun save() {
        val f = form.value
        val startsAt = f.date.atTime(f.time).atZone(clock.zone()).toInstant().toEpochMilli()
        when {
            f.doctor.isBlank() -> { form.value = f.copy(error = "Enter the doctor or clinic."); return }
            f.memberId.isBlank() -> { form.value = f.copy(error = "Choose who the appointment is for."); return }
            f.existing == null && startsAt <= clock.now() -> { form.value = f.copy(error = "Pick a date and time in the future."); return }
        }
        viewModelScope.launch {
            runCatching { repo.save(f.existing, f.memberId, f.doctor, f.reason, f.place, startsAt, f.remind, f.notes) }
                .onSuccess { form.value = form.value.copy(saved = true) }
                .onFailure { form.value = form.value.copy(error = it.message ?: "Couldn't save") }
        }
    }
}

@Composable
fun AppointmentEditScreen(nav: NavHostController, vm: AppointmentEditViewModel = hiltViewModel()) {
    val f by vm.form.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(f.saved) { if (f.saved) nav.popBackStack() }
    Scaffold(
        topBar = { MedTopBar(if (f.existing == null) "Add appointment" else "Edit appointment", onBack = { nav.popBackStack() }) },
        bottomBar = {
            Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.screen, vertical = Space.s + 4.dp), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SecondaryButton("Cancel", { nav.popBackStack() }, Modifier.weight(1f))
                    PrimaryButton("Save", vm::save, Modifier.weight(1.6f))
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (!f.loaded) return@Scaffold
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.l)) {
            f.error?.let { InfoBanner(it, tone = BannerTone.DANGER); Spacer(Modifier.height(Space.s)) }
            MemberPicker(members, f.memberId, { id -> vm.edit { copy(memberId = id) } })
            Spacer(Modifier.height(Space.s))
            MedTextField(f.doctor, { v -> vm.edit { copy(doctor = v) } }, "Doctor or clinic *", placeholder = "e.g. Dr. Anand")
            Spacer(Modifier.height(Space.s))
            MedTextField(f.reason, { v -> vm.edit { copy(reason = v) } }, "Reason (optional)", placeholder = "e.g. Diabetes review")
            Spacer(Modifier.height(Space.s))
            MedTextField(f.place, { v -> vm.edit { copy(place = v) } }, "Place (optional)")
            Spacer(Modifier.height(Space.s))
            DateField("Date", f.date, { d -> d?.let { vm.edit { copy(date = it) } } })
            Spacer(Modifier.height(Space.xs))
            AssistChip(onClick = { picking = true }, label = { Text("Time: ${Fmt.time(f.time, vm.use24h)}") })
            Spacer(Modifier.height(Space.s))
            DropdownField("Reminder", f.remind, ReminderChoices, ::reminderLabel, { v -> vm.edit { copy(remind = v) } })
            Spacer(Modifier.height(Space.s))
            MedTextField(f.notes, { v -> vm.edit { copy(notes = v) } }, "Notes (optional)", placeholder = "e.g. Bring last blood test", singleLine = false)
            Spacer(Modifier.height(Space.m))
            Text("Tip: make a doctor report from Dose history to take with you.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (picking) TimePickerDialog(f.time, vm.use24h, onDismiss = { picking = false }) { t -> vm.edit { copy(time = t) }; picking = false }
}
