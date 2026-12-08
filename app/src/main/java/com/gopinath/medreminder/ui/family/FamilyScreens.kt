package com.gopinath.medreminder.ui.family

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.MemberAvatar
import com.gopinath.medreminder.core.designsystem.Pill
import com.gopinath.medreminder.core.designsystem.PhotoStore
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.ProgressBar
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.StockStatusPill
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyInvitationEntity
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.FamilyRole
import com.gopinath.medreminder.data.db.InvitationStatus
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.data.repo.PlanLimitException
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.domain.FamilyPermissions
import com.gopinath.medreminder.domain.PlanLimits
import com.gopinath.medreminder.domain.StockStatus
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.reminder.DoseActionResult
import com.gopinath.medreminder.reminder.DoseActions
import com.gopinath.medreminder.sync.FirebaseGateway
import com.gopinath.medreminder.sync.RemoteInvitation
import com.gopinath.medreminder.sync.SyncManager
import com.gopinath.medreminder.ui.common.stockInfo
import com.gopinath.medreminder.ui.home.TimelineRow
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
import java.time.Period
import javax.inject.Inject

// ---------------------------------------------------------------- Family list

data class MemberSummary(val member: FamilyMemberEntity, val taken: Int, val total: Int, val activeMeds: Int)
data class FamilyUi(val members: List<MemberSummary> = emptyList(), val invitations: List<FamilyInvitationEntity> = emptyList(), val settings: AppSettings = AppSettings(), val allDone: Boolean = false)

@HiltViewModel
class FamilyViewModel @Inject constructor(family: FamilyRepository, doses: DoseRepository, meds: MedicineRepository, settings: SettingsRepository, time: TimeProvider) : ViewModel() {
    val ui = combine(family.members, doses.itemsForDay(time.today()), meds.medicines, family.invitations, settings.settings) { members, today, m, inv, s ->
        val sums = members.map { mem ->
            val mine = today.filter { it.dose.familyMemberId == mem.id }
            MemberSummary(mem, mine.count { it.dose.status == DoseStatus.TAKEN }, mine.size, m.count { it.medicine.familyMemberId == mem.id && it.medicine.status == MedicineStatus.ACTIVE })
        }
        val withDoses = sums.filter { it.total > 0 }
        FamilyUi(sums, inv, s, allDone = withDoses.size > 1 && withDoses.all { it.taken == it.total })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FamilyUi())
}

@Composable
fun FamilyScreen(nav: NavHostController, vm: FamilyViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val owned = ui.members.count { !it.member.isShared }
    val canAdd = PlanLimits.canAddProfile(ui.settings.isPremium, owned)
    Scaffold(
        topBar = { MedTopBar("Family", actions = { IconButton(onClick = { nav.navigate(Routes.invite()) }) { Icon(Icons.Outlined.GroupAdd, "Invite a caregiver") } }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { if (canAdd) nav.navigate(Routes.FAMILY_ADD) else nav.navigate(Routes.PREMIUM) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add member") },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(Space.s + 2.dp)) {
            if (ui.allDone) item {
                MedCard(container = MaterialTheme.colorScheme.primaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Celebration, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Space.m))
                        Column {
                            Text("Everyone's doses are done for today", style = MaterialTheme.typography.titleSmall)
                            Text("Nice teamwork looking after each other.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (!canAdd && !ui.settings.isPremium) item {
                InfoBanner("The free plan includes your personal profile. Premium adds up to ${PlanLimits.PREMIUM_PROFILES} family profiles with their own schedules, stock and history.",
                    action = "See Premium", onAction = { nav.navigate(Routes.PREMIUM) })
            }
            items(ui.members, key = { it.member.id }) { s ->
                val c = LocalStatusColors.current
                val showDetails = FamilyPermissions.canSeeCompletionSummary(s.member.myRole)
                MedCard(onClick = { nav.navigate(Routes.familyMember(s.member.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(s.member.name, s.member.colorIndex, s.member.profileImage, size = 48.dp)
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text(s.member.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOf(s.member.relationship.label, "${s.activeMeds} active medicine${if (s.activeMeds == 1) "" else "s"}").joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (s.member.isShared) Pill("Shared · ${s.member.myRole.label}", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    }
                    if (showDetails && s.total > 0) {
                        Spacer(Modifier.height(Space.s + 2.dp))
                        ProgressBar(s.taken.toFloat() / s.total, color = if (s.taken == s.total) c.success else MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        Text("Today: ${s.taken} of ${s.total} doses taken", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (ui.members.size <= 1) item {
                EmptyState(Icons.Outlined.FamilyRestroom, "Care for your family", "Add parents, a partner or children to manage their medicines alongside yours.")
            }
            val pending = ui.invitations.filter { it.status == InvitationStatus.PENDING }
            if (pending.isNotEmpty()) {
                item { SectionHeader("Pending invitations") }
                items(pending, key = { it.id }) { inv ->
                    MedCard { Text(inv.invitedEmail, style = MaterialTheme.typography.titleSmall); Text("${inv.role.label} · invited ${Fmt.dateOfMillis(inv.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            item {
                SectionHeader("Sharing")
                MedCard(onClick = { nav.navigate(Routes.invite()) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text("Invite a caregiver or family member", style = MaterialTheme.typography.titleSmall)
                            Text("Sharing needs an explicit invitation and their consent. You choose what each person can see.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Add / edit member

@HiltViewModel
class AddFamilyMemberViewModel @Inject constructor(handle: SavedStateHandle, private val family: FamilyRepository) : ViewModel() {
    val id: String? = handle.get<String>("id")
    val existing = MutableStateFlow<FamilyMemberEntity?>(null)
    val error = MutableStateFlow<String?>(null)
    val upgrade = MutableStateFlow(false)
    val done = MutableStateFlow(false)
    init { if (id != null) viewModelScope.launch { existing.value = family.member(id).first() } }
    fun save(name: String, rel: Relationship, dob: LocalDate?, contact: String, photo: String?) {
        if (name.isBlank()) { error.value = "Enter a name."; return }
        if (dob != null && dob.isAfter(LocalDate.now())) { error.value = "Date of birth can't be in the future."; return }
        viewModelScope.launch {
            try { family.save(existing.value, name, rel, dob?.toEpochDay(), contact, photo); done.value = true }
            catch (e: PlanLimitException) { error.value = e.message; upgrade.value = true }
            catch (e: Exception) { error.value = e.message ?: "Couldn't save" }
        }
    }
    fun remove() = viewModelScope.launch {
        runCatching { family.remove(id!!) }.onSuccess { done.value = true }.onFailure { error.value = it.message }
    }
}

@Composable
fun AddFamilyMemberScreen(nav: NavHostController, vm: AddFamilyMemberViewModel = hiltViewModel()) {
    val existing by vm.existing.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val upgrade by vm.upgrade.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    LaunchedEffect(done) { if (done) nav.popBackStack() }
    if (vm.id != null && existing == null) return
    val context = LocalContext.current
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var rel by remember(existing) { mutableStateOf(existing?.relationship ?: Relationship.MOTHER) }
    var dob by remember(existing) { mutableStateOf(existing?.dateOfBirth?.let(LocalDate::ofEpochDay)) }
    var contact by remember(existing) { mutableStateOf(existing?.contact ?: "") }
    var photo by remember(existing) { mutableStateOf(existing?.profileImage) }
    var confirmRemove by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { PhotoStore.importPhoto(context, it)?.let { p -> photo = p } } }

    Scaffold(topBar = { MedTopBar(if (existing == null) "Add family member" else "Edit profile", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s + 2.dp)) {
            error?.let { InfoBanner(it, tone = if (upgrade) BannerTone.WARNING else BannerTone.DANGER, action = if (upgrade) "Upgrade" else null, onAction = { nav.navigate(Routes.PREMIUM) }) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, shape = androidx.compose.foundation.shape.CircleShape) {
                    MemberAvatar(name.ifBlank { "?" }, existing?.colorIndex ?: 1, photo, size = 72.dp)
                }
                Spacer(Modifier.width(Space.m))
                TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (photo == null) "Add photo" else "Change photo") }
            }
            MedTextField(name, { name = it }, "Name *")
            if (existing?.relationship != Relationship.SELF) DropdownField("Relationship", rel, Relationship.entries.filter { it != Relationship.SELF }, { it.label }, { rel = it })
            DateField("Date of birth (optional)", dob, { dob = it }, clearable = true)
            MedTextField(contact, { contact = it }, "Phone or email (optional)", keyboardType = KeyboardType.Email)
            Text("Only what's needed to tell profiles apart is collected. Nothing here is shared unless you invite someone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.s))
            PrimaryButton("Save", { vm.save(name, if (existing?.relationship == Relationship.SELF) Relationship.SELF else rel, dob, contact, photo) }, Modifier.fillMaxWidth())
            if (existing != null && existing?.relationship != Relationship.SELF) SecondaryButton("Remove profile", { confirmRemove = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Delete)
        }
    }
    if (confirmRemove) ConfirmDialog("Remove ${existing?.name}?", "Their medicines will be stopped and reminders cancelled. Dose history is kept.", "Remove",
        { vm.remove(); confirmRemove = false }, { confirmRemove = false }, destructive = true)
}

// ---------------------------------------------------------------- Member dashboard

data class MemberDash(
    val member: FamilyMemberEntity?, val today: List<DoseItem>, val meds: List<MedicineWithDetails>, val missed: List<DoseItem>, val settings: AppSettings,
)

@HiltViewModel
class FamilyMemberViewModel @Inject constructor(
    handle: SavedStateHandle, family: FamilyRepository, doses: DoseRepository, meds: MedicineRepository, settings: SettingsRepository,
    val time: TimeProvider, private val actions: DoseActions, private val session: UserSession,
) : ViewModel() {
    val id: String = handle["id"]!!
    val ui = combine(family.member(id), doses.itemsForDay(time.today()), meds.medicines, doses.missedForMember(id), settings.settings) { m, t, md, missed, s ->
        MemberDash(m, t.filter { it.dose.familyMemberId == id }, md.filter { it.medicine.familyMemberId == id }, missed, s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Caregiver action: recorded with the caregiver's name in recordedBy and the audit log. */
    fun taken(item: DoseItem) = viewModelScope.launch {
        val r = actions.markTaken(item.dose.id, session.actorName())
        _messages.send(when (r) { DoseActionResult.Done -> "Recorded for ${item.memberName}"; DoseActionResult.AlreadyRecorded -> "Already recorded"; is DoseActionResult.InsufficientStock -> "Recorded — stock is now 0"; else -> "Dose not found" })
    }
}

@Composable
fun FamilyMemberScreen(nav: NavHostController, vm: FamilyMemberViewModel = hiltViewModel()) {
    val st by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    val d = st ?: return
    val m = d.member ?: return
    val role = m.myRole
    val details = FamilyPermissions.canViewMedicineDetails(role)
    val canRecord = FamilyPermissions.canRecordDoses(role)
    val c = LocalStatusColors.current
    Scaffold(
        topBar = {
            MedTopBar(m.name, onBack = { nav.popBackStack() }, actions = {
                if (FamilyPermissions.canEditMedicines(role)) IconButton(onClick = { nav.navigate(Routes.editFamilyMember(m.id)) }) { Icon(Icons.Outlined.Edit, "Edit profile") }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xl)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatar(m.name, m.colorIndex, m.profileImage, size = 72.dp)
                    Spacer(Modifier.width(Space.m))
                    Column {
                        Text(m.name, style = MaterialTheme.typography.headlineSmall)
                        Text(listOfNotNull(m.relationship.label, m.dateOfBirth?.let { "${Period.between(LocalDate.ofEpochDay(it), vm.time.today()).years} yrs" }, if (m.isShared) "${role.label} access" else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                val taken = d.today.count { it.dose.status == DoseStatus.TAKEN }
                SectionHeader("Today")
                MedCard {
                    Text(if (d.today.isEmpty()) "Nothing scheduled today" else "$taken of ${d.today.size} doses taken", style = MaterialTheme.typography.titleMedium)
                    if (d.today.isNotEmpty()) { Spacer(Modifier.height(Space.s)); ProgressBar(taken.toFloat() / d.today.size, color = if (taken == d.today.size) c.success else MaterialTheme.colorScheme.primary) }
                    val next = d.today.filter { it.dose.status.isOpen }.minByOrNull { it.dose.scheduledAt }
                    if (next != null) {
                        Spacer(Modifier.height(Space.m))
                        Text("Next dose", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (details) next.medicineName else "Scheduled dose", style = MaterialTheme.typography.titleSmall)
                                Text(Fmt.time(next.dose.scheduledAt, d.settings.use24h) + if (details) " · ${Fmt.dose(next.dose.dosageQuantity, next.dosageUnit)}" else "", style = MaterialTheme.typography.bodySmall)
                            }
                            if (canRecord) TextButton(onClick = { vm.taken(next) }) { Text("Mark taken") }
                        }
                    }
                }
            }
            if (!details) item {
                Spacer(Modifier.height(Space.m))
                InfoBanner("${m.name} shared a completion summary with you. Medicine details stay private.")
            } else {
                if (d.today.isNotEmpty()) {
                    item { SectionHeader("Today's schedule") }
                    items(d.today, key = { it.dose.id }) { TimelineRow(it, d.settings.use24h, it == d.today.last(), showMember = false) { nav.navigate(Routes.dose(it.dose.id)) } }
                }
                val active = d.meds.filter { it.medicine.status == MedicineStatus.ACTIVE }
                item { SectionHeader("Active medicines (${active.size})", action = if (FamilyPermissions.canEditMedicines(role)) "Add" else null, onAction = { nav.navigate(Routes.addMedicine(m.id)) }) }
                if (active.isEmpty()) item { Text("No active medicines.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(active, key = { it.medicine.id }) { md ->
                    MedCard(Modifier.padding(bottom = Space.s), onClick = { nav.navigate(Routes.medicine(md.medicine.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MedicineAvatar(md.medicine.medicineType, md.medicine.photoPath, size = 40.dp)
                            Spacer(Modifier.width(Space.m))
                            Column(Modifier.weight(1f)) {
                                Text(md.medicine.medicineName + (md.medicine.strength?.let { " $it" } ?: ""), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(com.gopinath.medreminder.ui.medicines.scheduleSummary(md, d.settings.use24h), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                val low = active.mapNotNull { md -> md.stockInfo(d.settings.refillAlertDays, vm.time.today(), vm.time.zone())?.let { md to it } }
                    .filter { it.second.status != StockStatus.IN_STOCK || it.second.estimate.needsRefill }
                if (low.isNotEmpty()) {
                    item { SectionHeader("Low-stock alerts") }
                    items(low, key = { "low" + it.first.medicine.id }) { (md, info) ->
                        MedCard(Modifier.padding(bottom = Space.s), onClick = { nav.navigate(Routes.refill(md.medicine.id)) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(md.medicine.medicineName, style = MaterialTheme.typography.titleSmall)
                                    Text("${Fmt.quantity(md.inventory!!.currentQuantity)} left" + (info.estimate.daysRemaining?.let { " · ~$it days" } ?: ""), style = MaterialTheme.typography.bodySmall)
                                }
                                StockStatusPill(info.status)
                            }
                        }
                    }
                }
                item { SectionHeader("Missed doses", action = "Full history", onAction = { nav.navigate(Routes.history(m.id)) }) }
                if (d.missed.isEmpty()) item { Text("No missed doses recorded.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(d.missed.take(10), key = { "m" + it.dose.id }) { TimelineRow(it, d.settings.use24h, it == d.missed.take(10).last(), showMember = false) { nav.navigate(Routes.dose(it.dose.id)) } }
            }
            if (FamilyPermissions.canManageSharing(role) && m.relationship != Relationship.SELF) item {
                Spacer(Modifier.height(Space.l))
                SecondaryButton("Invite someone to help with ${m.name}", { nav.navigate(Routes.invite(m.id)) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.GroupAdd)
                Spacer(Modifier.height(Space.s))
                SecondaryButton("Dose history", { nav.navigate(Routes.history(m.id)) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.History)
            }
        }
    }
}

// ---------------------------------------------------------------- Invitations

@HiltViewModel
class InviteViewModel @Inject constructor(
    handle: SavedStateHandle, private val family: FamilyRepository, private val sync: SyncManager, private val firebase: FirebaseGateway, settings: SettingsRepository,
) : ViewModel() {
    val presetMember: String? = handle.get<String>("memberId")?.ifBlank { null }
    val members = family.members.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val invitations = family.invitations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
    val incoming = MutableStateFlow<List<RemoteInvitation>>(emptyList())
    val cloudReady get() = firebase.isConfigured && firebase.uid != null
    val cloudConfigured get() = firebase.isConfigured
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    val shareText = MutableStateFlow<String?>(null)

    init { refreshIncoming() }
    fun refreshIncoming() = viewModelScope.launch { incoming.value = runCatching { sync.fetchMyInvitations() }.getOrDefault(emptyList()) }

    fun invite(email: String, role: FamilyRole, member: FamilyMemberEntity?) = viewModelScope.launch {
        if (!email.contains('@')) { _messages.send("Enter a valid email address."); return@launch }
        if (member == null) { _messages.send("Choose which profile to share."); return@launch }
        val inv = family.createInvitation(email, role, member.id)
        runCatching { sync.publishInvitation(inv, member.name) }
            .onSuccess {
                shareText.value = "I've invited you to help with ${member.name}'s medicines on MedReminder (${role.label.lowercase()} access). Sign in with $email to accept — nothing is shared until you do."
                _messages.send("Invitation created. They'll see it after signing in with $email.")
            }
            .onFailure { family.setInvitationStatus(inv, InvitationStatus.REVOKED); _messages.send(it.message ?: "Couldn't send the invitation.") }
    }
    fun revoke(inv: FamilyInvitationEntity) = viewModelScope.launch {
        runCatching { sync.revokeInvitation(inv) }; family.setInvitationStatus(inv, InvitationStatus.REVOKED); _messages.send("Access revoked")
    }
    fun respond(inv: RemoteInvitation, accept: Boolean) = viewModelScope.launch {
        runCatching { sync.respondToInvitation(inv, accept) }.onSuccess {
            _messages.send(if (accept) "Accepted. ${inv.memberName}'s shared data will appear after the next sync." else "Declined")
            if (accept) sync.syncNow()
            refreshIncoming()
        }.onFailure { _messages.send(it.message ?: "Couldn't respond") }
    }
}

@Composable
fun InviteScreen(nav: NavHostController, vm: InviteViewModel = hiltViewModel()) {
    val members by vm.members.collectAsStateWithLifecycle()
    val invitations by vm.invitations.collectAsStateWithLifecycle()
    val incoming by vm.incoming.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val shareText by vm.shareText.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(FamilyRole.CAREGIVER) }
    val owned = members.filter { !it.isShared }
    var member by remember(owned) { mutableStateOf(owned.firstOrNull { it.id == vm.presetMember } ?: owned.firstOrNull { it.relationship != Relationship.SELF } ?: owned.firstOrNull()) }

    Scaffold(topBar = { MedTopBar("Share & invite", onBack = { nav.popBackStack() }) }, snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s + 2.dp)) {
            if (incoming.isNotEmpty()) {
                SectionHeader("Invitations for you")
                incoming.forEach { inv ->
                    MedCard {
                        Text("${inv.ownerName} invited you", style = MaterialTheme.typography.titleSmall)
                        Text("${inv.role.label} access to ${inv.memberName}'s medicines: ${inv.role.description.lowercase()}.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(Space.s))
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            SecondaryButton("Decline", { vm.respond(inv, false) }, Modifier.weight(1f))
                            PrimaryButton("Accept", { vm.respond(inv, true) }, Modifier.weight(1f))
                        }
                    }
                }
            }
            SectionHeader("Invite someone")
            when {
                !vm.cloudConfigured -> InfoBanner("Family sharing needs cloud setup, which isn't available in this build. You can still manage every family profile on this device.")
                !vm.cloudReady -> InfoBanner("Sign in to invite family members — invitations are tied to accounts so only the right person can accept.", action = "Sign in", onAction = { nav.navigate(Routes.PROFILE) })
                !settings.isPremium -> InfoBanner("Caregiver access is part of Premium.", tone = BannerTone.WARNING, action = "Upgrade", onAction = { nav.navigate(Routes.PREMIUM) })
            }
            val enabled = vm.cloudReady && settings.isPremium
            if (owned.isNotEmpty()) DropdownField("Profile to share", member ?: owned.first(), owned, { "${it.name} (${it.relationship.label})" }, { member = it })
            MedTextField(email, { email = it }, "Their email", keyboardType = KeyboardType.Email)
            Text("Access level", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf(FamilyRole.CAREGIVER, FamilyRole.VIEWER).forEach { r -> FilterChip(role == r, { role = r }, label = { Text(r.label) }) }
            }
            Text(role.description + ".", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PrimaryButton("Send invitation", { vm.invite(email, role, member) }, Modifier.fillMaxWidth(), enabled = enabled)
            shareText?.let { text ->
                SecondaryButton("Let them know (share message)", { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share invitation")) }, Modifier.fillMaxWidth())
            }
            Text("Nothing is shared until they accept. You can revoke access at any time, and medicine names are never included in invitation messages.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val sent = invitations.filter { it.status != InvitationStatus.REVOKED }
            if (sent.isNotEmpty()) {
                SectionHeader("Manage family access")
                sent.forEach { inv ->
                    MedCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(inv.invitedEmail, style = MaterialTheme.typography.titleSmall)
                                Text("${inv.role.label} · ${members.firstOrNull { it.id == inv.familyMemberId }?.name ?: ""} · ${inv.status.name.lowercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { vm.revoke(inv) }) { Text("Revoke") }
                        }
                    }
                }
            }
        }
    }
}
