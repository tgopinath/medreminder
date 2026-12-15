package com.gopinath.medreminder.ui.profile

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AlarmOn
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.BuildConfig
import com.gopinath.medreminder.MedReminderApp
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.ListRow
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MemberAvatar
import com.gopinath.medreminder.core.designsystem.PhotoStore
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.TimePickerDialog
import com.gopinath.medreminder.domain.Meal
import com.gopinath.medreminder.core.util.Fmt
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Restaurant
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.UserEntity
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.AuthMode
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.prefs.ThemeMode
import com.gopinath.medreminder.data.repo.DataExporter
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.reminder.AlarmScheduler
import com.gopinath.medreminder.reminder.ReminderEngine
import com.gopinath.medreminder.reminder.Workers
import com.gopinath.medreminder.sync.AuthRepository
import com.gopinath.medreminder.sync.FirebaseGateway
import com.gopinath.medreminder.sync.SyncManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val context: android.content.Context,
    val settingsRepo: SettingsRepository, private val session: UserSession, private val auth: AuthRepository, private val sync: SyncManager,
    private val exporter: DataExporter, private val db: MedDatabase, private val firebase: FirebaseGateway, private val engine: ReminderEngine, private val alarms: AlarmScheduler,
) : ViewModel() {
    val state = combine(settingsRepo.settings, session.user) { s, u -> s to u }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings() to null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    val signedIn get() = auth.isSignedIn
    val cloud get() = firebase.isConfigured
    val exact get() = alarms.canScheduleExact()

    fun set(block: suspend SettingsRepository.() -> Unit) = viewModelScope.launch { settingsRepo.block() }
    /** Meal-time changes move every "around meals" dose, so re-plan reminders straight away. */
    fun setAndReplan(block: suspend SettingsRepository.() -> Unit) = viewModelScope.launch { settingsRepo.block(); engine.reconcile("meal-times") }
    fun deleteVoiceNotes() = com.gopinath.medreminder.core.util.VoiceNotes.deleteAll(context)
    fun updateProfile(name: String, photo: String?) = viewModelScope.launch { session.updateProfile(name, null, photo); _messages.send("Profile updated") }
    fun syncNow() = viewModelScope.launch {
        _messages.send(when (val r = sync.syncNow()) {
            is SyncManager.Outcome.Success -> "Synced: ${r.pushed} sent, ${r.pulled} received"
            is SyncManager.Outcome.Skipped -> r.reason
            is SyncManager.Outcome.Failed -> "Sync failed: ${r.message}. Your data is safe on this device; we'll retry."
        })
    }
    fun signOut() = viewModelScope.launch { auth.signOut(); _messages.send("Signed out. Your data stays on this device.") }
    fun exportAll(uri: Uri) = viewModelScope.launch { runCatching { exporter.exportAllJson(uri) }.onSuccess { _messages.send("Your data was exported") }.onFailure { _messages.send("Export failed: ${it.message}") } }

    /** Deletes cloud data + account (if any), cancels every alarm, then wipes all local data. */
    fun deleteAccount(onDone: () -> Unit) = viewModelScope.launch {
        try {
            if (auth.isSignedIn) { sync.deleteCloudData(); auth.deleteCloudAccount() }
        } catch (e: Exception) { _messages.send(e.message ?: "Couldn't delete the cloud account. Nothing was deleted."); return@launch }
        withContext(Dispatchers.IO) {
            db.doseDao().allOpen().forEach { engine.cancelAll(it.id) }
            androidx.work.WorkManager.getInstance(context).cancelAllWork()
            db.clearAllTables()
            PhotoStore.deleteAll(context)
            com.gopinath.medreminder.core.util.VoiceNotes.deleteAll(context)
            settingsRepo.clearAll()
            settingsRepo.setSampleSeeded(true)
        }
        onDone()
    }
}

@Composable
fun ProfileScreen(nav: NavHostController, vm: ProfileViewModel = hiltViewModel()) {
    val (s, user) = vm.state.collectAsStateWithLifecycle().value
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    var dialog by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportAll) }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).statusBarsPadding(), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xl)) {
            item {
                Text("Profile", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = Space.m, bottom = Space.m))
                MedCard(onClick = { dialog = "profile" }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(user?.name ?: "You", 0, user?.profileImage, size = 60.dp)
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text(user?.name ?: "You", style = MaterialTheme.typography.titleLarge)
                            Text(user?.email ?: if (s.authMode == AuthMode.GUEST) "Guest · data stays on this device" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Outlined.Edit, "Edit profile", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item {
                Spacer(Modifier.height(Space.m))
                MedCard(onClick = { nav.navigate(Routes.PREMIUM) }, container = if (s.isPremium) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WorkspacePremium, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text(if (s.isPremium) "Premium is active" else "Upgrade to Premium", style = MaterialTheme.typography.titleSmall)
                            Text(if (s.isPremium) "Thanks for supporting MedReminder." else "Family profiles, unlimited medicines, cloud backup and reports.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            section("Account") {
                if (vm.signedIn) {
                    ListRow("Sync now", subtitle = when { s.lastSyncError != null -> "Last attempt failed: ${s.lastSyncError}"; s.lastSyncAt > 0 -> "Last synced ${com.gopinath.medreminder.core.util.Fmt.dateOfMillis(s.lastSyncAt)}"; else -> "Back up and sync with your family" },
                        leading = Icons.Outlined.CloudSync, onClick = vm::syncNow)
                    Divider()
                    ListRow("Sign out", leading = Icons.AutoMirrored.Outlined.Logout, onClick = { dialog = "signout" })
                } else {
                    ListRow("Sign in or create account", subtitle = if (vm.cloud) "Back up your data and share with family" else "Not available in this build", leading = Icons.Outlined.ManageAccounts,
                        onClick = if (vm.cloud) ({ vm.set { setAuthMode(AuthMode.NONE) }; nav.navigate(Routes.AUTH) }) else null)
                }
            }

            section("Preferences") {
                ToggleRow("Notification sound", Icons.Outlined.NotificationsActive, s.notificationSound) { v -> vm.set { setNotificationSound(v) } }
                Divider()
                ToggleRow("Vibration", Icons.Outlined.Vibration, s.vibration) { v -> vm.set { setVibration(v) } }
                Divider()
                ListRow("Dark mode", subtitle = s.themeMode.label, leading = Icons.Outlined.DarkMode, onClick = { dialog = "theme" })
                Divider()
                ListRow("Language", subtitle = "English (more languages coming soon)", leading = Icons.Outlined.Language)
                Divider()
                ToggleRow("24-hour time", Icons.Outlined.Schedule, s.use24h) { v -> vm.set { setUse24h(v) } }
                Divider()
                ListRow("Default snooze", subtitle = "${s.snoozeMinutes} minutes", leading = Icons.Outlined.Snooze, onClick = { dialog = "snooze" })
            }

            section("Health records") {
                ListRow("Health logs", subtitle = "Blood pressure, blood sugar and weight", leading = Icons.Outlined.MonitorHeart, onClick = { nav.navigate(Routes.HEALTH_LOGS) })
                Divider()
                ListRow("Mood and symptoms", subtitle = "A diary to share with your doctor", leading = Icons.Outlined.EditNote, onClick = { nav.navigate(Routes.DIARY) })
                Divider()
                ListRow("Doctor appointments", subtitle = "With a reminder before each visit", leading = Icons.Outlined.Event, onClick = { nav.navigate(Routes.APPOINTMENTS) })
                Divider()
                ListRow("Doctor report (PDF)", subtitle = "Adherence, medicines and health logs. Make it from Dose history", leading = Icons.Outlined.PictureAsPdf, onClick = { nav.navigate(Routes.history()) })
            }

            section("Reminders") {
                ListRow("Default reminder behaviour", subtitle = if (s.upcomingLeadMinutes == 0) "Notify at dose time" else "Heads-up ${s.upcomingLeadMinutes} min before, then at dose time",
                    leading = Icons.Outlined.AlarmOn, onClick = { dialog = "lead" })
                Divider()
                ListRow("Missed-dose notification delay", subtitle = "Mark as missed ${s.missedDelayMinutes} min after the scheduled time", leading = Icons.Outlined.Timer, onClick = { dialog = "missed" })
                Divider()
                ListRow("Refill alert threshold", subtitle = "Alert when about ${s.refillAlertDays} days of stock remain", leading = Icons.Outlined.Inventory2, onClick = { dialog = "refill" })
                Divider()
                ToggleRow("Ring like an alarm", Icons.Outlined.Alarm, s.alarmStyle, "Full screen over the lock screen, ringing until you tap Taken, Snooze or Stop (up to 2 minutes)") { v ->
                    vm.set { setAlarmStyle(v) }
                    if (v && android.os.Build.VERSION.SDK_INT >= 34 &&
                        !context.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()
                    ) runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))) }
                }
                Divider()
                ListRow("Meal times", subtitle = "Breakfast ${Fmt.time(s.meals.breakfast, s.use24h)} · Lunch ${Fmt.time(s.meals.lunch, s.use24h)} · Dinner ${Fmt.time(s.meals.dinner, s.use24h)}",
                    leading = Icons.Outlined.Restaurant, onClick = { dialog = "meal_BREAKFAST" })
                Divider()
                ListRow("Before and after meals", subtitle = "Before: ${s.meals.beforeMinutes} min earlier · After: ${s.meals.afterMinutes} min later",
                    leading = Icons.Outlined.Timer, onClick = { dialog = "mealOffset" })
                Divider()
                ToggleRow("Hide medicine names on lock screen", Icons.Outlined.VisibilityOff, s.hideNamesOnLockScreen) { v -> vm.set { setHideNames(v) } }
                Divider()
                ListRow("Reminder diagnostics", subtitle = if (vm.exact) "Check what could delay reminders" else "Exact alarms are off — tap to fix", leading = Icons.Outlined.BugReport, onClick = { nav.navigate(Routes.DIAGNOSTICS) })
                Divider()
                ListRow("System notification settings", leading = Icons.Outlined.NotificationsActive, onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                })
            }

            section("Privacy") {
                ListRow("Export my data", subtitle = "Download everything as a JSON file", leading = Icons.Outlined.Download, onClick = { exportLauncher.launch("medreminder-export.json") })
                Divider()
                ListRow("Manage family access", leading = Icons.Outlined.Lock, onClick = { nav.navigate(Routes.invite()) })
                Divider()
                ToggleRow("Crash reports", Icons.Outlined.BugReport, s.crashReportsEnabled, "Anonymous, no health data") { v -> vm.set { setCrashReports(v) } }
                Divider()
                ToggleRow("Usage analytics", Icons.Outlined.Analytics, s.analyticsEnabled, "Feature usage only, never medicine details") { v -> vm.set { setAnalytics(v) } }
                Divider()
                ListRow("Privacy policy", leading = Icons.Outlined.Policy, onClick = { nav.navigate(Routes.legal("privacy")) })
                Divider()
                ListRow("Terms and conditions", leading = Icons.Outlined.Description, onClick = { nav.navigate(Routes.legal("terms")) })
                Divider()
                ListRow("Delete account and data", leading = Icons.Outlined.DeleteForever, onClick = { dialog = "delete" })
            }

            section("Support") {
                ListRow("Help center", leading = Icons.AutoMirrored.Outlined.HelpOutline, onClick = { nav.navigate(Routes.legal("help")) })
                Divider()
                ListRow("Contact support", subtitle = BuildConfig.SUPPORT_EMAIL, leading = Icons.Outlined.Email, onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${BuildConfig.SUPPORT_EMAIL}")).putExtra(Intent.EXTRA_SUBJECT, "MedReminder ${BuildConfig.VERSION_NAME}")) }
                })
                Divider()
                ListRow("App version", subtitle = BuildConfig.VERSION_NAME, leading = Icons.Outlined.Info)
                if (BuildConfig.DEBUG) {
                    Divider()
                    ToggleRow("Premium (debug override)", Icons.Outlined.WorkspacePremium, s.premiumDebugOverride, "Development builds only") { v -> vm.set { setPremiumDebugOverride(v) } }
                }
            }
        }
    }

    when (dialog) {
        "profile" -> {
            var name by remember { mutableStateOf(user?.name ?: "") }
            var photo by remember { mutableStateOf(user?.profileImage) }
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { PhotoStore.importPhoto(context, it)?.let { p -> photo = p } } }
            AlertDialog(onDismissRequest = { dialog = null }, title = { Text("Your profile") }, text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(name.ifBlank { "?" }, 0, photo, size = 56.dp)
                        TextButton(onClick = { picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Change photo") }
                    }
                    Spacer(Modifier.height(Space.s))
                    MedTextField(name, { name = it }, "Name")
                    user?.email?.let { Spacer(Modifier.height(Space.s)); Text("Email: $it", style = MaterialTheme.typography.bodySmall) }
                }
            }, confirmButton = { TextButton(onClick = { vm.updateProfile(name, photo); dialog = null }) { Text("Save") } }, dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } })
        }
        "theme" -> Choice("Dark mode", ThemeMode.entries, s.themeMode, { it.label }, { v -> vm.set { setThemeMode(v) } }) { dialog = null }
        "meal_BREAKFAST", "meal_LUNCH", "meal_DINNER" -> {
            val meal = Meal.valueOf(dialog!!.removePrefix("meal_"))
            TimePickerDialog(s.meals.mealTime(meal), s.use24h, onDismiss = { dialog = null }) { t ->
                vm.setAndReplan { setMealTime(meal, "%02d:%02d".format(t.hour, t.minute)) }
                // Walk through all three meals in one go.
                dialog = Meal.entries.getOrNull(meal.ordinal + 1)?.let { "meal_${it.name}" }
            }
        }
        "mealOffset" -> Choice("Before and after meals", listOf(15, 30, 45, 60), s.meals.afterMinutes, { "$it minutes before or after" },
            { v -> vm.setAndReplan { setMealOffsets(v, v) } }) { dialog = null }
        "snooze" -> Choice("Default snooze", listOf(5, 10, 15, 20, 30), s.snoozeMinutes, { "$it minutes" }, { v -> vm.set { setSnoozeMinutes(v) } }) { dialog = null }
        "lead" -> Choice("Reminder behaviour", listOf(0, 5, 10, 15, 30), s.upcomingLeadMinutes, { if (it == 0) "At dose time only" else "Heads-up $it min before" }, { v -> vm.set { setUpcomingLeadMinutes(v) } }) { dialog = null }
        "missed" -> Choice("Missed-dose delay", listOf(30, 60, 90, 120, 240), s.missedDelayMinutes, { if (it < 60) "$it minutes" else "${it / 60.0} hours".replace(".0 ", " ") }, { v -> vm.set { setMissedDelayMinutes(v) } }) { dialog = null }
        "refill" -> Choice("Refill alert", listOf(3, 5, 7, 10, 14), s.refillAlertDays, { "$it days of stock left" }, { v -> vm.set { setRefillAlertDays(v); Workers.refillCheckNow(context) } }) { dialog = null }
        "signout" -> ConfirmDialog("Sign out?", "Your medicines and history stay on this device. Cloud sync pauses until you sign in again.", "Sign out", { vm.signOut(); dialog = null }, { dialog = null })
        "delete" -> ConfirmDialog(
            "Delete account and all data?",
            "This permanently deletes your medicines, schedules, dose history, stock and family profiles from this device" + (if (vm.signedIn) " and from the cloud, and deletes your account" else "") + ". It can't be undone. Consider exporting your data first.",
            "Delete everything", {
                dialog = null
                vm.deleteAccount { nav.navigate(Routes.SPLASH) { popUpTo(0) { inclusive = true } } }
            }, { dialog = null }, destructive = true,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, content: @Composable () -> Unit) {
    item { SectionHeader(title) }
    item { MedCard(contentPadding = PaddingValues(vertical = 4.dp)) { content() } }
}

@Composable private fun Divider() = HorizontalDivider(Modifier.padding(start = 54.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun ToggleRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    ListRow(title, subtitle = subtitle, leading = icon, onClick = { onChange(!checked) }) { Switch(checked, onChange) }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column {
            options.forEach { o ->
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(o == selected, { onPick(o); onDismiss() })
                    Text(label(o), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
