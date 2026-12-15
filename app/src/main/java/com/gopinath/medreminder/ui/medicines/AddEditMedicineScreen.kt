package com.gopinath.medreminder.ui.medicines

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.DateField
import com.gopinath.medreminder.core.designsystem.DropdownField
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.PhotoStore
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.TimePickerDialog
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.VoiceNotes
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DosageUnit
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedicineCategory
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineInventoryEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineType
import com.gopinath.medreminder.data.db.ScheduleType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.data.repo.PlanLimitException
import com.gopinath.medreminder.domain.FamilyPermissions
import com.gopinath.medreminder.domain.MealTimes
import com.gopinath.medreminder.domain.ScheduleDraft
import com.gopinath.medreminder.domain.ScheduleValidator
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.sync.Analytics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

enum class VoiceState { NONE, SAVED, DRAFT, REMOVED }

data class ScheduleForm(
    val id: String = Ids.new(),
    val type: ScheduleType = ScheduleType.ONCE_DAILY,
    val times: List<String> = ScheduleType.ONCE_DAILY.defaultTimes,
    val days: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val intervalHours: String = "8",
    val intervalDays: String = "2",
    val dosage: String = "1",
    val startDate: LocalDate = LocalDate.now(),
    val endDate: LocalDate? = null,
    val food: FoodInstruction = FoodInstruction.NONE,
    val custom: String = "",
    val reminderEnabled: Boolean = true,
    val error: String? = null,
)

data class MedicineForm(
    val id: String = Ids.new(),
    val isEdit: Boolean = false,
    val name: String = "",
    val generic: String = "",
    val category: MedicineCategory = MedicineCategory.GENERAL,
    val type: MedicineType = MedicineType.TABLET,
    val strength: String = "",
    val dosage: String = "1",
    val unit: DosageUnit = DosageUnit.TABLET,
    val photoPath: String? = null,
    val instructions: String = "",
    val startDate: LocalDate = LocalDate.now(),
    val endDate: LocalDate? = null,
    val prescribedBy: String = "",
    val notes: String = "",
    val memberId: String = "",
    val status: MedicineStatus = MedicineStatus.ACTIVE,
    val schedules: List<ScheduleForm> = listOf(ScheduleForm()),
    /** As needed (PRN): no schedule or reminders; doses are logged when taken. */
    val asNeeded: Boolean = false,
    val prnGapHours: String = "",
    val prnMax: String = "",
    val trackStock: Boolean = true,
    val stock: String = "",
    val threshold: String = "5",
    val expiry: LocalDate? = null,
    val createdAt: Long = 0,
    val errors: Map<String, String> = emptyMap(),
    val banner: String? = null,
    val upgrade: Boolean = false,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val loaded: Boolean = false,
)

@HiltViewModel
class AddEditMedicineViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repo: MedicineRepository,
    family: FamilyRepository,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
    private val analytics: Analytics,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    val form = MutableStateFlow(MedicineForm())
    val members = MutableStateFlow<List<FamilyMemberEntity>>(emptyList())
    var use24h = false; private set
    var meals: MealTimes = MealTimes.DEFAULT; private set
    val voice = MutableStateFlow(VoiceState.NONE)

    init {
        val id = handle.get<String>("id").orEmpty()
        val memberArg = handle.get<String>("memberId").orEmpty()
        viewModelScope.launch {
            use24h = settings.current().use24h
            meals = settings.current().meals
            if (id.isNotBlank() && VoiceNotes.exists(appContext, id)) voice.value = VoiceState.SAVED
            val all = family.members.first().filter { FamilyPermissions.canEditMedicines(it.myRole) }
            members.value = all
            val today = time.today()
            if (id.isNotBlank()) {
                val d = repo.get(id)
                if (d != null) {
                    val m = d.medicine
                    form.value = MedicineForm(
                        id = m.id, isEdit = true, name = m.medicineName, generic = m.genericName.orEmpty(), category = m.category, type = m.medicineType,
                        strength = m.strength.orEmpty(), dosage = Fmt.quantity(m.dosageQuantity), unit = m.dosageUnit, photoPath = m.photoPath,
                        instructions = m.instructions.orEmpty(), startDate = LocalDate.ofEpochDay(m.startDate), endDate = m.endDate?.let(LocalDate::ofEpochDay),
                        prescribedBy = m.prescribedBy.orEmpty(), notes = m.notes.orEmpty(), memberId = m.familyMemberId, status = m.status, createdAt = m.createdAt,
                        schedules = d.schedules.filter { it.isActive }.map { s ->
                            ScheduleForm(s.id, s.scheduleType, s.reminderTimes.split(',').filter { it.isNotBlank() }, s.selectedDays.split(',').mapNotNull { it.toIntOrNull() }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) },
                                (s.intervalHours ?: 8).toString(), (s.intervalDays ?: 2).toString(), Fmt.quantity(s.dosageQuantity), LocalDate.ofEpochDay(s.startDate),
                                s.endDate?.let(LocalDate::ofEpochDay), s.foodInstruction, s.customInstruction.orEmpty(), s.reminderEnabled)
                        }.ifEmpty { listOf(ScheduleForm(startDate = today)) },
                        asNeeded = m.asNeeded, prnGapHours = m.prnMinGapMinutes?.let { Fmt.quantity(it / 60.0) }.orEmpty(), prnMax = m.prnMaxPer24h?.toString().orEmpty(),
                        trackStock = d.inventory != null, stock = d.inventory?.let { Fmt.quantity(it.currentQuantity) } ?: "",
                        threshold = d.inventory?.let { Fmt.quantity(it.lowStockThreshold) } ?: "5", expiry = d.inventory?.expiryDate?.let(LocalDate::ofEpochDay), loaded = true,
                    )
                    return@launch
                }
            }
            form.value = MedicineForm(memberId = memberArg.ifBlank { all.firstOrNull()?.id.orEmpty() }, startDate = today, schedules = listOf(ScheduleForm(startDate = today)), loaded = true)
        }
    }

    fun edit(block: MedicineForm.() -> MedicineForm) = form.update { it.block().copy(banner = null) }
    fun editSchedule(index: Int, block: ScheduleForm.() -> ScheduleForm) = form.update { f ->
        f.copy(schedules = f.schedules.mapIndexed { i, s -> if (i == index) s.block().copy(error = null) else s })
    }
    fun addSchedule() = form.update { it.copy(schedules = it.schedules + ScheduleForm(type = ScheduleType.CUSTOM_TIMES, times = listOf("13:00"), startDate = it.startDate, dosage = it.dosage)) }
    fun removeSchedule(index: Int) = form.update { f -> if (f.schedules.size <= 1) f else f.copy(schedules = f.schedules.filterIndexed { i, _ -> i != index }) }

    /** A finished recording is kept as a draft until Save. */
    fun voiceRecorded(ok: Boolean) { voice.value = if (ok) VoiceState.DRAFT else voice.value }
    fun removeVoice() { VoiceNotes.discardDraft(appContext, form.value.id); voice.value = VoiceState.REMOVED }
    fun voicePlaybackFile() = when (voice.value) {
        VoiceState.DRAFT -> VoiceNotes.draft(appContext, form.value.id)
        VoiceState.SAVED -> VoiceNotes.file(appContext, form.value.id)
        else -> null
    }

    override fun onCleared() {
        // Leaving without saving throws a new recording away.
        if (!form.value.saved) VoiceNotes.discardDraft(appContext, form.value.id)
    }

    private fun applyVoice(medicineId: String) {
        when (voice.value) {
            VoiceState.DRAFT -> VoiceNotes.commitDraft(appContext, medicineId)
            VoiceState.REMOVED -> VoiceNotes.delete(appContext, medicineId)
            else -> Unit
        }
    }

    fun setType(t: MedicineType) = edit {
        copy(type = t, unit = when (t) {
            MedicineType.TABLET -> DosageUnit.TABLET; MedicineType.CAPSULE -> DosageUnit.CAPSULE; MedicineType.SYRUP -> DosageUnit.ML
            MedicineType.DROPS -> DosageUnit.DROPS; MedicineType.INJECTION -> DosageUnit.UNITS; MedicineType.INHALER -> DosageUnit.PUFF
            else -> DosageUnit.OTHER
        })
    }

    fun save() {
        val f = form.value
        val errors = mutableMapOf<String, String>()
        if (f.name.isBlank()) errors["name"] = "Enter the medicine name."
        val dosage = f.dosage.toDoubleOrNull()
        if (dosage == null || dosage <= 0) errors["dosage"] = "Enter a dose greater than zero."
        if (f.memberId.isBlank()) errors["member"] = "Choose who this medicine is for."
        if (f.endDate != null && f.endDate.isBefore(f.startDate)) errors["endDate"] = "End date can't be before the start date."
        val stock = f.stock.toDoubleOrNull()
        val threshold = f.threshold.toDoubleOrNull()
        if (f.trackStock) {
            if (f.stock.isNotBlank() && (stock == null || stock < 0)) errors["stock"] = "Enter a valid quantity."
            if (threshold == null || threshold < 0) errors["threshold"] = "Enter a valid threshold."
        }
        val prnGap = f.prnGapHours.trim().replace(',', '.').ifBlank { null }?.toDoubleOrNull()
        val prnMax = f.prnMax.trim().ifBlank { null }?.toIntOrNull()
        if (f.asNeeded) {
            if (f.prnGapHours.isNotBlank() && (prnGap == null || prnGap <= 0 || prnGap > 72)) errors["prnGap"] = "Enter hours between 0.5 and 72, or leave it blank."
            if (f.prnMax.isNotBlank() && (prnMax == null || prnMax !in 1..24)) errors["prnMax"] = "Enter a number from 1 to 24, or leave it blank."
        }
        val schedules = if (f.asNeeded) f.schedules else f.schedules.map { s ->
            val err = ScheduleValidator.validate(
                ScheduleDraft(s.type, s.times, s.days, s.intervalHours.toIntOrNull(), s.intervalDays.toIntOrNull(), s.dosage.toDoubleOrNull(),
                    s.startDate.toEpochDay(), s.endDate?.toEpochDay()),
            )
            s.copy(error = err)
        }
        if (errors.isNotEmpty() || schedules.any { it.error != null }) {
            form.value = f.copy(errors = errors, schedules = schedules, banner = "Please fix the highlighted fields.")
            return
        }
        val now = time.now()
        val medicine = MedicineEntity(
            id = f.id, familyMemberId = f.memberId, medicineName = f.name.trim(), genericName = f.generic.trim().ifBlank { null }, category = f.category,
            medicineType = f.type, strength = f.strength.trim().ifBlank { null }, dosageQuantity = dosage!!, dosageUnit = f.unit,
            instructions = f.instructions.trim().ifBlank { null }, startDate = f.startDate.toEpochDay(), endDate = f.endDate?.toEpochDay(),
            prescribedBy = f.prescribedBy.trim().ifBlank { null }, notes = f.notes.trim().ifBlank { null }, photoPath = f.photoPath, status = f.status,
            createdAt = if (f.createdAt == 0L) now else f.createdAt, updatedAt = now,
            asNeeded = f.asNeeded, prnMinGapMinutes = if (f.asNeeded) prnGap?.let { Math.round(it * 60).toInt() } else null, prnMaxPer24h = if (f.asNeeded) prnMax else null,
        )
        // As-needed medicines keep no schedule, so saving turns any earlier schedule off.
        val scheduleEntities = if (f.asNeeded) emptyList() else schedules.map { s ->
            MedicineScheduleEntity(
                id = s.id, medicineId = f.id, scheduleType = s.type, reminderTimes = s.times.sorted().joinToString(","),
                selectedDays = if (s.type == ScheduleType.SPECIFIC_DAYS) s.days.sorted().joinToString(",") else "",
                intervalHours = if (s.type == ScheduleType.EVERY_X_HOURS) s.intervalHours.toInt() else null,
                intervalDays = if (s.type == ScheduleType.EVERY_X_DAYS) s.intervalDays.toInt() else null,
                dosageQuantity = s.dosage.toDouble(), startDate = maxOf(s.startDate, f.startDate).toEpochDay(),
                endDate = listOfNotNull(s.endDate, f.endDate).minOrNull()?.toEpochDay(), foodInstruction = s.food,
                customInstruction = s.custom.trim().ifBlank { null }, reminderEnabled = s.reminderEnabled, updatedAt = now,
            )
        }
        val inventory = if (f.trackStock) MedicineInventoryEntity(Ids.new(), f.id, stock ?: 0.0, f.unit, threshold ?: 0.0, expiryDate = f.expiry?.toEpochDay(), purchaseDate = time.today().toEpochDay(),
            lastConfirmedAt = if (stock != null) now else null, lastConfirmedQuantity = stock, updatedAt = now) else null
        form.value = f.copy(saving = true, errors = emptyMap(), schedules = schedules)
        viewModelScope.launch {
            try {
                if (f.isEdit && inventory != null) {
                    val existing = repo.get(f.id)?.inventory
                    // Editing never silently overwrites the running stock estimate; use Inventory to recount.
                    val merged = existing?.copy(lowStockThreshold = inventory.lowStockThreshold, expiryDate = inventory.expiryDate, unit = inventory.unit) ?: inventory
                    repo.save(medicine, scheduleEntities, merged)
                } else repo.save(medicine, scheduleEntities, inventory)
                applyVoice(f.id)
                analytics.event("medicine_saved", "type" to f.type.name, "edit" to f.isEdit.toString())
                form.update { it.copy(saving = false, saved = true) }
            } catch (e: PlanLimitException) {
                form.update { it.copy(saving = false, banner = e.message, upgrade = true) }
            } catch (e: Exception) {
                form.update { it.copy(saving = false, banner = "Couldn't save: ${e.message ?: "unknown error"}. Nothing was lost — please try again.") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditMedicineScreen(nav: NavHostController, vm: AddEditMedicineViewModel = hiltViewModel()) {
    val f by vm.form.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { u -> PhotoStore.importPhoto(context, u)?.let { p -> vm.edit { copy(photoPath = p) } } }
    }
    LaunchedEffect(f.saved) { if (f.saved) nav.popBackStack() }
    val scroll = rememberScrollState()
    LaunchedEffect(f.banner) { if (f.banner != null) scroll.animateScrollTo(0) }

    Scaffold(
        topBar = { MedTopBar(if (f.isEdit) "Edit medicine" else "Add medicine", onBack = { nav.popBackStack() }) },
        bottomBar = {
            Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.screen, vertical = Space.s + 4.dp), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    SecondaryButton("Cancel", { nav.popBackStack() }, Modifier.weight(1f))
                    PrimaryButton("Save Medicine", vm::save, Modifier.weight(1.6f), loading = f.saving)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (!f.loaded) return@Scaffold
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(scroll).padding(horizontal = Space.screen).padding(bottom = Space.l)) {
            f.banner?.let {
                InfoBanner(it, tone = if (f.upgrade) BannerTone.WARNING else BannerTone.DANGER, action = if (f.upgrade) "Upgrade" else null, onAction = { nav.navigate(Routes.PREMIUM) })
                Spacer(Modifier.height(Space.s))
            }
            SectionHeader("Medicine")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                    if (f.photoPath != null) MedicineAvatar(f.type, f.photoPath, size = 72.dp)
                    else Column(Modifier.size(72.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Outlined.AddAPhoto, "Add medicine photo", tint = MaterialTheme.colorScheme.primary)
                        Text("Photo", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.width(Space.m))
                Column(Modifier.weight(1f)) {
                    MedTextField(f.name, { vm.edit { copy(name = it) } }, "Medicine name *", error = f.errors["name"])
                }
            }
            if (f.photoPath != null) TextButton(onClick = { vm.edit { copy(photoPath = null) } }) { Text("Remove photo") }
            Spacer(Modifier.height(Space.s))
            MedTextField(f.generic, { vm.edit { copy(generic = it) } }, "Generic name (optional)")
            Spacer(Modifier.height(Space.s))
            DropdownField("Category", f.category, MedicineCategory.entries, { it.label }, { vm.edit { copy(category = it) } })
            Spacer(Modifier.height(Space.s))
            DropdownField("Type", f.type, MedicineType.entries, { it.label }, vm::setType)
            Spacer(Modifier.height(Space.s))
            MedTextField(f.strength, { vm.edit { copy(strength = it) } }, "Strength", placeholder = "e.g. 500 mg")
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                MedTextField(f.dosage, { vm.edit { copy(dosage = it) } }, "Dose per intake *", Modifier.weight(1f), error = f.errors["dosage"], keyboardType = KeyboardType.Decimal)
                DropdownField("Unit", f.unit, DosageUnit.entries, { it.label }, { vm.edit { copy(unit = it) } }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(Space.s))
            if (members.isNotEmpty()) DropdownField("For", members.firstOrNull { it.id == f.memberId } ?: members.first(), members, { "${it.name} (${it.relationship.label})" }, { vm.edit { copy(memberId = it.id) } })

            SectionHeader("Course")
            DateField("Start date", f.startDate, { d -> d?.let { vm.edit { copy(startDate = it) } } })
            Spacer(Modifier.height(Space.s))
            DateField("End date", f.endDate, { vm.edit { copy(endDate = it) } }, clearable = true, placeholder = "No end date (ongoing)", error = f.errors["endDate"])

            SectionHeader("Schedule")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Take as needed", style = MaterialTheme.typography.bodyLarge)
                    Text("No set times or reminders. Log each dose when it's taken.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(f.asNeeded, { v -> vm.edit { copy(asNeeded = v) } })
            }
            Spacer(Modifier.height(Space.s))
            if (f.asNeeded) {
                MedCard {
                    Text("Limits (optional)", style = MaterialTheme.typography.titleSmall)
                    Text("Copy these from the prescription or the pack label. MedReminder warns you before logging a dose outside them.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(Space.s))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        MedTextField(f.prnGapHours, { v -> vm.edit { copy(prnGapHours = v) } }, "Hours between doses", Modifier.weight(1f), error = f.errors["prnGap"], keyboardType = KeyboardType.Decimal, placeholder = "e.g. 4")
                        MedTextField(f.prnMax, { v -> vm.edit { copy(prnMax = v) } }, "Most in 24 hours", Modifier.weight(1f), error = f.errors["prnMax"], keyboardType = KeyboardType.Number, placeholder = "e.g. 3")
                    }
                }
            } else {
                f.schedules.forEachIndexed { i, s ->
                    ScheduleEditor(i, s, f.schedules.size > 1, vm.use24h, vm)
                    Spacer(Modifier.height(Space.s + 4.dp))
                }
                SecondaryButton("Add another reminder schedule", vm::addSchedule, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
            }

            SectionHeader("Voice reminder")
            VoiceReminderCard(vm, f.id)

            SectionHeader("Stock")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Track stock & refills", style = MaterialTheme.typography.bodyLarge)
                    Text("Stock goes down only when a dose is marked Taken.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(f.trackStock, { vm.edit { copy(trackStock = it) } })
            }
            if (f.trackStock) {
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    MedTextField(f.stock, { vm.edit { copy(stock = it) } }, if (f.isEdit) "Current stock (recount in Inventory)" else "Current stock", Modifier.weight(1f),
                        error = f.errors["stock"], keyboardType = KeyboardType.Decimal)
                    MedTextField(f.threshold, { vm.edit { copy(threshold = it) } }, "Low-stock alert at", Modifier.weight(1f), error = f.errors["threshold"], keyboardType = KeyboardType.Decimal)
                }
                Spacer(Modifier.height(Space.s))
                DateField("Expiry date", f.expiry, { vm.edit { copy(expiry = it) } }, clearable = true)
            }

            SectionHeader("Details")
            MedTextField(f.instructions, { vm.edit { copy(instructions = it) } }, "Instructions", placeholder = "e.g. Swallow whole with water", singleLine = false)
            Spacer(Modifier.height(Space.s))
            MedTextField(f.prescribedBy, { vm.edit { copy(prescribedBy = it) } }, "Prescribed by (optional)")
            Spacer(Modifier.height(Space.s))
            MedTextField(f.notes, { vm.edit { copy(notes = it) } }, "Notes", singleLine = false)
            Spacer(Modifier.height(Space.m))
            Text("MedReminder helps you follow the plan your doctor gave you. It doesn't give medical advice.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditor(index: Int, s: ScheduleForm, removable: Boolean, use24h: Boolean, vm: AddEditMedicineViewModel) {
    var editingTime by remember { mutableStateOf<Int?>(null) }
    MedCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Reminder schedule ${index + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (removable) IconButton(onClick = { vm.removeSchedule(index) }) { Icon(Icons.Outlined.Delete, "Remove schedule ${index + 1}") }
        }
        s.error?.let { InfoBanner(it, tone = BannerTone.DANGER); Spacer(Modifier.height(Space.s)) }
        DropdownField("How often", s.type, ScheduleType.entries, { it.label }, { t ->
            vm.editSchedule(index) {
                // Meal tokens aren't clock times, so switching to or from "Around meals" starts fresh.
                val base = if (type == ScheduleType.AROUND_MEALS || t == ScheduleType.AROUND_MEALS) emptyList() else times
                copy(type = t, times = if (t in listOf(ScheduleType.CUSTOM_TIMES, ScheduleType.SPECIFIC_DAYS, ScheduleType.EVERY_X_DAYS)) base.ifEmpty { t.defaultTimes } else if (t == ScheduleType.EVERY_X_HOURS || t == ScheduleType.ONE_TIME) base.take(1).ifEmpty { t.defaultTimes } else t.defaultTimes)
            }
        })
        Spacer(Modifier.height(Space.s))
        when (s.type) {
            ScheduleType.EVERY_X_HOURS -> MedTextField(s.intervalHours, { v -> vm.editSchedule(index) { copy(intervalHours = v) } }, "Every how many hours", keyboardType = KeyboardType.Number, supporting = "First dose at the time below")
            ScheduleType.EVERY_X_DAYS -> MedTextField(s.intervalDays, { v -> vm.editSchedule(index) { copy(intervalDays = v) } }, "Every how many days", keyboardType = KeyboardType.Number)
            ScheduleType.SPECIFIC_DAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    val on = d.value in s.days
                    FilterChip(on, { vm.editSchedule(index) { copy(days = if (on) days - d.value else days + d.value) } },
                        label = { Text(d.name.take(3).lowercase().replaceFirstChar(Char::uppercase)) })
                }
            }
            ScheduleType.AROUND_MEALS -> MealAnchorPicker(s.times, vm.meals, use24h) { tokens -> vm.editSchedule(index) { copy(times = tokens) } }
            else -> Unit
        }
        if (s.type != ScheduleType.AROUND_MEALS) {
        Spacer(Modifier.height(Space.s))
        Text(if (s.type == ScheduleType.EVERY_X_HOURS) "First dose time" else "Reminder times", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(Space.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            s.times.forEachIndexed { ti, t ->
                val timeRemovable = s.times.size > 1 && s.type in listOf(ScheduleType.CUSTOM_TIMES, ScheduleType.SPECIFIC_DAYS, ScheduleType.EVERY_X_DAYS)
                InputChip(selected = false, onClick = { editingTime = ti }, label = { Text(Fmt.time(t, use24h)) },
                    trailingIcon = if (timeRemovable) {
                        { Icon(Icons.Filled.Close, "Remove ${Fmt.time(t, use24h)}", Modifier.size(18.dp).clickable { vm.editSchedule(index) { copy(times = times.filterIndexed { i, _ -> i != ti }) } }) }
                    } else null,
                )
            }
            val canAdd = s.type in listOf(ScheduleType.CUSTOM_TIMES, ScheduleType.SPECIFIC_DAYS, ScheduleType.EVERY_X_DAYS)
            if (canAdd) AssistChip(onClick = { editingTime = -1 }, label = { Text("Add time") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(16.dp)) })
        }
        }
        Spacer(Modifier.height(Space.s))
        MedTextField(s.dosage, { v -> vm.editSchedule(index) { copy(dosage = v) } }, "Dose at each reminder", keyboardType = KeyboardType.Decimal)
        Spacer(Modifier.height(Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            DateField(if (s.type == ScheduleType.ONE_TIME) "Date" else "Starts", s.startDate, { d -> d?.let { vm.editSchedule(index) { copy(startDate = it) } } }, Modifier.weight(1f))
            if (s.type != ScheduleType.ONE_TIME) DateField("Ends", s.endDate, { d -> vm.editSchedule(index) { copy(endDate = d) } }, Modifier.weight(1f), clearable = true, placeholder = "Ongoing")
        }
        Spacer(Modifier.height(Space.s))
        Text("Food", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FoodInstruction.entries.forEach { fi ->
                FilterChip(s.food == fi, { vm.editSchedule(index) { copy(food = fi) } }, label = { Text(if (fi == FoodInstruction.NONE) "Any time" else fi.label) })
            }
        }
        Spacer(Modifier.height(Space.s))
        MedTextField(s.custom, { v -> vm.editSchedule(index) { copy(custom = v) } }, "Custom instruction (optional)", placeholder = "e.g. Avoid dairy for 2 hours")
        Spacer(Modifier.height(Space.s))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Reminders", style = MaterialTheme.typography.bodyLarge)
                Text(if (s.reminderEnabled) "You'll get a notification at each time" else "Doses are tracked without notifications", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(s.reminderEnabled, { v -> vm.editSchedule(index) { copy(reminderEnabled = v) } })
        }
    }
    editingTime?.let { ti ->
        val initial = if (ti >= 0) LocalTime.parse(s.times[ti]) else LocalTime.of(12, 0)
        TimePickerDialog(initial, use24h, onDismiss = { editingTime = null }) { t ->
            val str = "%02d:%02d".format(t.hour, t.minute)
            vm.editSchedule(index) { copy(times = (if (ti >= 0) times.mapIndexed { i, x -> if (i == ti) str else x } else times + str)) }
            editingTime = null
        }
    }
}
