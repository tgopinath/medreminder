package com.gopinath.medreminder.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.outlined.AddAlarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.DoseStatusPill
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.designsystem.MemberAvatar
import com.gopinath.medreminder.core.designsystem.ProgressBar
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.StatTile
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedicineStatus
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.data.repo.NotificationRepository
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.domain.DayOverview
import com.gopinath.medreminder.domain.OverviewCalculator
import com.gopinath.medreminder.domain.StockStatus
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.navigation.goTab
import com.gopinath.medreminder.reminder.AlarmScheduler
import com.gopinath.medreminder.reminder.DoseActionResult
import com.gopinath.medreminder.reminder.DoseActions
import com.gopinath.medreminder.reminder.MealLogger
import com.gopinath.medreminder.domain.Meal
import com.gopinath.medreminder.ui.common.greeting
import com.gopinath.medreminder.ui.common.rememberNotificationPermission
import com.gopinath.medreminder.ui.common.stockInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class StockSummary(val total: Int, val low: Int, val refill: Int, val expired: Int)
data class MemberToday(val member: FamilyMemberEntity, val taken: Int, val total: Int, val nextLabel: String?)

data class HomeUi(
    val name: String = "",
    val now: Long = System.currentTimeMillis(),
    val today: List<DoseItem> = emptyList(),
    val overview: DayOverview = DayOverview(0, 0, 0, 0, 0),
    val next: DoseItem? = null,
    val stock: StockSummary = StockSummary(0, 0, 0, 0),
    val family: List<MemberToday> = emptyList(),
    val unread: Int = 0,
    val settings: AppSettings = AppSettings(),
    val exactAlarms: Boolean = true,
    val hasMedicines: Boolean = true,
    /** Shown only when some active medicine is scheduled around meals. */
    val hasMealSchedules: Boolean = false,
    val mealsLogged: Map<Meal, Long> = emptyMap(),
    /** Days in a row with every scheduled dose taken, across all profiles on this phone. */
    val streak: com.gopinath.medreminder.domain.Streak = com.gopinath.medreminder.domain.Streak(0, 0),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    doses: DoseRepository,
    medicines: MedicineRepository,
    family: FamilyRepository,
    notifications: NotificationRepository,
    settings: SettingsRepository,
    session: UserSession,
    private val time: TimeProvider,
    private val actions: DoseActions,
    private val alarms: AlarmScheduler,
    private val userSession: UserSession,
    private val mealLogger: MealLogger,
) : ViewModel() {
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    private val ticker = flow { while (true) { emit(time.now()); delay(30_000) } }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val todayDoses = ticker.map { time.today() }.distinctUntilChanged().flatMapLatest { doses.itemsForDay(it) }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val streak = ticker.map { time.today() }.distinctUntilChanged().flatMapLatest { day ->
        doses.observeBetween(time.startOfDay(day.minusDays(STREAK_LOOKBACK_DAYS)), time.startOfDay(day.plusDays(1)))
            .map { com.gopinath.medreminder.domain.StreakCalculator.calculate(it, day, time.zone()) }
    }

    val ui = combine(
        todayDoses, medicines.medicines, family.members,
        combine(notifications.unreadCount, settings.settings, session.user, ticker) { a, b, c, d -> Quad(a, b, c, d) },
        streak,
    ) { today, meds, members, (unread, s, user, now), streak ->
        val zone = time.zone()
        val date = time.today()
        val open = today.filter { it.dose.status.isOpen }
        val next = open.minByOrNull { it.dose.snoozedUntil ?: it.dose.scheduledAt }
        val stockInfos = meds.filter { it.medicine.status == MedicineStatus.ACTIVE }.mapNotNull { it.stockInfo(s.refillAlertDays, date, zone) }
        HomeUi(
            name = user?.name ?: "",
            now = now,
            today = today,
            overview = OverviewCalculator.forDay(today.map { it.dose }),
            next = next,
            stock = StockSummary(
                total = meds.count { it.medicine.status == MedicineStatus.ACTIVE },
                low = stockInfos.count { it.status == StockStatus.LOW_STOCK || it.status == StockStatus.OUT_OF_STOCK },
                refill = stockInfos.count { it.estimate.needsRefill },
                expired = stockInfos.count { it.status == StockStatus.EXPIRED },
            ),
            family = members.filter { it.relationship.name != "SELF" || members.size > 1 }.map { m ->
                val mine = today.filter { it.dose.familyMemberId == m.id }
                val nextForMember = mine.filter { it.dose.status.isOpen }.minByOrNull { it.dose.scheduledAt }
                MemberToday(m, mine.count { it.dose.status == DoseStatus.TAKEN }, mine.size,
                    nextForMember?.let { "${if (com.gopinath.medreminder.domain.FamilyPermissions.canViewMedicineDetails(m.myRole)) it.medicineName else "Next dose"} · ${Fmt.time(it.dose.scheduledAt, s.use24h)}" })
            },
            unread = unread,
            settings = s,
            exactAlarms = alarms.canScheduleExact(),
            hasMedicines = meds.isNotEmpty(),
            hasMealSchedules = meds.any { m ->
                m.medicine.status == MedicineStatus.ACTIVE && !m.medicine.deleted &&
                    m.schedules.any { it.isActive && it.scheduleType == com.gopinath.medreminder.data.db.ScheduleType.AROUND_MEALS }
            },
            mealsLogged = s.mealsLoggedOn(date.toEpochDay()),
            streak = streak,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUi())

    fun taken(item: DoseItem) = viewModelScope.launch {
        when (val r = actions.markTaken(item.dose.id, userSession.actorName())) {
            DoseActionResult.Done -> _messages.send("${item.medicineName} marked as taken")
            DoseActionResult.AlreadyRecorded -> _messages.send("Already recorded")
            is DoseActionResult.InsufficientStock -> _messages.send("Recorded. Stock for ${item.medicineName} is now 0 — please recount.")
            DoseActionResult.NotFound -> _messages.send("This dose no longer exists")
        }
    }

    fun snooze(item: DoseItem, minutes: Int) = viewModelScope.launch {
        if (actions.snooze(item.dose.id, minutes, userSession.actorName()) == DoseActionResult.Done) _messages.send("Snoozed for $minutes min. The schedule is unchanged.")
    }

    fun logMeal(meal: Meal) = viewModelScope.launch {
        val moved = mealLogger.logMeal(meal, userSession.actorName())
        _messages.send(
            if (moved == 0) "${meal.label} logged"
            else "${meal.label} logged. Moved $moved reminder${if (moved == 1) "" else "s"} to match."
        )
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private companion object { const val STREAK_LOOKBACK_DAYS = 400L }
}

@Composable
fun HomeScreen(nav: NavHostController, vm: HomeViewModel = hiltViewModel(), prn: com.gopinath.medreminder.ui.medicines.AsNeededViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { prn.messages.collect { snackbar.showSnackbar(it) } }
    val (notifGranted, requestNotif) = rememberNotificationPermission()
    LaunchedEffect(Unit) { if (!notifGranted) requestNotif() }
    val zoned = Instant.ofEpochMilli(ui.now).atZone(java.time.ZoneId.systemDefault())

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).statusBarsPadding(),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xl),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.dayHeader(zoned.toLocalDate()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${greeting(zoned.hour)}${if (ui.name.isNotBlank()) ", ${ui.name.split(" ").first()}" else ""}", style = MaterialTheme.typography.headlineSmall)
                    }
                    IconButton(onClick = { nav.navigate(Routes.NOTIFICATIONS) }) {
                        BadgedBox(badge = { if (ui.unread > 0) Badge { Text(if (ui.unread > 99) "99+" else ui.unread.toString()) } }) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Notifications, ${ui.unread} unread")
                        }
                    }
                    Box(Modifier.clickable { nav.goTab(Routes.PROFILE) }) { MemberAvatar(ui.name.ifBlank { "You" }, 0, size = 40.dp) }
                }
            }
            if (!notifGranted || !ui.exactAlarms) item {
                Spacer(Modifier.height(Space.m))
                InfoBanner(
                    if (!notifGranted) "Notifications are off, so reminders can't appear." else "Exact alarms are off, so reminders may arrive a few minutes late.",
                    tone = BannerTone.WARNING, action = "Fix", onAction = { if (!notifGranted) requestNotif() else nav.navigate(Routes.DIAGNOSTICS) },
                )
            }

            item { SectionHeader("Today's overview") }
            item {
                val c = LocalStatusColors.current
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    StatTile("Scheduled", ui.overview.total.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    StatTile("Taken", ui.overview.taken.toString(), c.success, Modifier.weight(1f))
                    StatTile("Upcoming", ui.overview.upcoming.toString(), c.warning, Modifier.weight(1f))
                    StatTile("Missed", ui.overview.missed.toString(), c.danger, Modifier.weight(1f))
                }
            }
            if (ui.streak.best > 0) item {
                Spacer(Modifier.height(Space.s))
                StreakRow(ui.streak)
            }

            item { SectionHeader("Next medicine") }
            item {
                val next = ui.next
                if (next != null) NextDoseCard(next, ui.now, ui.settings, onTaken = { vm.taken(next) }, onSnooze = { vm.snooze(next, ui.settings.snoozeMinutes) },
                    onOpen = { nav.navigate(Routes.dose(next.dose.id)) })
                else MedCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = LocalStatusColors.current.success, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(Space.m))
                        Column {
                            Text(if (ui.hasMedicines) "All done for today" else "No medicines yet", style = MaterialTheme.typography.titleMedium)
                            Text(if (ui.hasMedicines) "No more doses scheduled today." else "Add your first medicine to start getting reminders.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                com.gopinath.medreminder.ui.medicines.AsNeededList(prn, onOpen = { nav.navigate(Routes.medicine(it)) }) { SectionHeader("As needed") }
            }

            if (ui.hasMealSchedules) {
                item { SectionHeader("Meals today") }
                item { MealsCard(ui.mealsLogged, ui.settings, vm::logMeal) }
            }

            item { SectionHeader("Today's schedule", action = "Full schedule", onAction = { nav.goTab(Routes.SCHEDULE) }) }
            if (ui.today.isEmpty()) item {
                Text("Nothing scheduled today.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else items(ui.today, key = { it.dose.id }) { item ->
                TimelineRow(item, ui.settings.use24h, isLast = item == ui.today.last()) { nav.navigate(Routes.dose(item.dose.id)) }
            }

            item { SectionHeader("Medicine stock", action = "Inventory", onAction = { nav.navigate(Routes.INVENTORY) }) }
            item {
                val c = LocalStatusColors.current
                MedCard(onClick = { nav.navigate(Routes.INVENTORY) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        StockStat("Active", ui.stock.total, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        StockStat("Low stock", ui.stock.low, c.warning, Modifier.weight(1f))
                        StockStat("Refill", ui.stock.refill, c.warning, Modifier.weight(1f))
                        StockStat("Expired", ui.stock.expired, c.danger, Modifier.weight(1f))
                    }
                }
            }

            if (ui.family.isNotEmpty()) {
                item { SectionHeader("Family", action = "Manage", onAction = { nav.goTab(Routes.FAMILY) }) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.s + Space.xs)) {
                        items(ui.family, key = { it.member.id }) { mt -> FamilyCard(mt) { nav.navigate(Routes.familyMember(mt.member.id)) } }
                    }
                }
            }

            item { SectionHeader("Quick actions") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        QuickAction("Add medicine", Icons.Outlined.MedicalServices, Modifier.weight(1f)) { nav.navigate(Routes.addMedicine()) }
                        QuickAction("Add reminder", Icons.Outlined.AddAlarm, Modifier.weight(1f)) { nav.goTab(Routes.MEDICINES) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        QuickAction("Add family member", Icons.Outlined.PersonAdd, Modifier.weight(1f)) { nav.navigate(Routes.FAMILY_ADD) }
                        QuickAction("Full schedule", Icons.Outlined.CalendarMonth, Modifier.weight(1f)) { nav.goTab(Routes.SCHEDULE) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        QuickAction("Health logs", Icons.Outlined.MonitorHeart, Modifier.weight(1f)) { nav.navigate(Routes.HEALTH_LOGS) }
                        QuickAction("Mood and symptoms", Icons.Outlined.EditNote, Modifier.weight(1f)) { nav.navigate(Routes.DIARY) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        QuickAction("Appointments", Icons.Outlined.Event, Modifier.weight(1f)) { nav.navigate(Routes.APPOINTMENTS) }
                        QuickAction("Doctor report", Icons.Outlined.PictureAsPdf, Modifier.weight(1f)) { nav.navigate(Routes.history()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreakRow(streak: com.gopinath.medreminder.domain.Streak) {
    MedCard(contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.s + 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.EmojiEvents, null, tint = LocalStatusColors.current.success, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(
                    if (streak.current == 0) "Start a new streak today" else "${streak.current}-day streak",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text("Days in a row with every dose taken · Best ${streak.best} day${if (streak.best == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NextDoseCard(item: DoseItem, now: Long, s: AppSettings, onTaken: () -> Unit, onSnooze: () -> Unit, onOpen: () -> Unit) {
    val d = item.dose
    val effective = d.snoozedUntil ?: d.scheduledAt
    MedCard(onClick = onOpen, container = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(Space.l - 4.dp)) {
        val on = MaterialTheme.colorScheme.onPrimary
        Row(verticalAlignment = Alignment.CenterVertically) {
            MedicineAvatar(item.medicineType, item.photoPath, size = 56.dp, tint = on)
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text(item.medicineName, style = MaterialTheme.typography.headlineSmall, color = on, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(item.strength, Fmt.dose(d.dosageQuantity, item.dosageUnit)).joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = on.copy(alpha = 0.9f))
            }
        }
        Spacer(Modifier.height(Space.m))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(if (d.status == DoseStatus.SNOOZED) "Snoozed until" else "Scheduled", style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.8f))
                Text(Fmt.time(effective, s.use24h), style = MaterialTheme.typography.titleLarge, color = on)
            }
            Text(Fmt.relative(effective, now).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium, color = on,
                modifier = Modifier.semantics { contentDescription = "Due ${Fmt.relative(effective, now)}" })
        }
        val instr = listOfNotNull(item.foodInstruction?.takeIf { it != FoodInstruction.NONE }?.label, item.customInstruction?.takeIf { it.isNotBlank() }, item.instructions?.takeIf { it.isNotBlank() })
        if (instr.isNotEmpty() || item.memberName.isNotBlank()) {
            Spacer(Modifier.height(Space.s))
            Text((listOf("For ${item.memberName}") + instr).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = on.copy(alpha = 0.85f))
        }
        Spacer(Modifier.height(Space.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Button(onClick = onTaken, modifier = Modifier.weight(1f).height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = on, contentColor = MaterialTheme.colorScheme.primary)) {
                Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Mark as Taken", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(onClick = onSnooze, modifier = Modifier.height(48.dp), border = androidx.compose.foundation.BorderStroke(1.dp, on.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = on)) {
                Icon(Icons.Filled.Snooze, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Snooze ${s.snoozeMinutes}m")
            }
        }
    }
}

@Composable
fun TimelineRow(item: DoseItem, use24h: Boolean, isLast: Boolean, showMember: Boolean = true, onClick: () -> Unit) {
    val c = LocalStatusColors.current
    val dot = when (item.dose.status) {
        DoseStatus.TAKEN -> c.success; DoseStatus.MISSED -> c.danger; DoseStatus.SNOOZED -> c.warning
        DoseStatus.SKIPPED, DoseStatus.CANCELLED -> c.muted; DoseStatus.PENDING -> MaterialTheme.colorScheme.primary
    }
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).clickable(onClick = onClick)) {
        Text(Fmt.time(item.dose.scheduledAt, use24h), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(72.dp).padding(top = 14.dp))
        Column(Modifier.width(20.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(18.dp))
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            if (!isLast) Box(Modifier.width(2.dp).weight(1f).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Spacer(Modifier.width(Space.s))
        Surface(Modifier.weight(1f).padding(vertical = 4.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, shadowElevation = 0.5.dp) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.medicineName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(Fmt.dose(item.dose.dosageQuantity, item.dosageUnit), item.memberName.takeIf { showMember }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DoseStatusPill(item.dose.status)
            }
        }
    }
}

@Composable
private fun StockStat(label: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, color = if (value > 0 || label == "Active") color else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FamilyCard(mt: MemberToday, onClick: () -> Unit) {
    val c = LocalStatusColors.current
    MedCard(Modifier.width(200.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(mt.member.name, mt.member.colorIndex, mt.member.profileImage, size = 40.dp)
            Spacer(Modifier.width(Space.s + 2.dp))
            Column {
                Text(mt.member.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(mt.member.relationship.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(Space.m))
        val frac = if (mt.total == 0) 0f else mt.taken.toFloat() / mt.total
        ProgressBar(frac, color = if (mt.total > 0 && mt.taken == mt.total) c.success else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text(if (mt.total == 0) "Nothing scheduled today" else "${mt.taken} of ${mt.total} doses taken", style = MaterialTheme.typography.bodySmall)
        Text(mt.nextLabel ?: "No upcoming doses", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier.height(64.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, shadowElevation = 0.5.dp) {
        Row(Modifier.padding(horizontal = Space.m), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(Space.s + 2.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2)
        }
    }
}


/** One tap per meal. Logging a meal moves that meal's "with" and "after" doses to follow it. */
@Composable
private fun MealsCard(logged: Map<Meal, Long>, settings: AppSettings, onLog: (Meal) -> Unit) {
    MedCard {
        Text(
            "Tap when you eat. Doses set for \"with\" or \"after\" a meal move to follow it.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Meal.entries.forEach { meal ->
                val at = logged[meal]
                if (at != null) OutlinedButton(onClick = { onLog(meal) }, modifier = Modifier.weight(1f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(meal.label, maxLines = 1)
                        Text(Fmt.time(at, settings.use24h), style = MaterialTheme.typography.labelSmall)
                    }
                } else Button(onClick = { onLog(meal) }, modifier = Modifier.weight(1f)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(meal.label, maxLines = 1)
                        Text("Ate now", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
