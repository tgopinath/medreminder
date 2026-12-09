package com.gopinath.medreminder.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.billing.BillingManager
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.reminder.AlarmScheduler
import com.gopinath.medreminder.reminder.DiagnosticCheck
import com.gopinath.medreminder.reminder.DoseNotifier
import com.gopinath.medreminder.reminder.ReminderDiagnostics
import com.gopinath.medreminder.reminder.ReminderEngine
import com.gopinath.medreminder.ui.common.findActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ---------------------------------------------------------------- Diagnostics

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(private val settings: SettingsRepository, private val alarms: AlarmScheduler, private val notifier: DoseNotifier, private val engine: ReminderEngine) : ViewModel() {
    suspend fun checks(context: android.content.Context): List<DiagnosticCheck> = ReminderDiagnostics.run(context, settings.current(), alarms, notifier)
    fun reconcile() = viewModelScope.launch { engine.reconcile("diagnostics") }
}

@Composable
fun DiagnosticsScreen(nav: NavHostController, vm: DiagnosticsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var checks by remember { mutableStateOf<List<DiagnosticCheck>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { refresh++; vm.reconcile() } }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(refresh) { checks = vm.checks(context) }
    val c = LocalStatusColors.current
    Scaffold(topBar = { MedTopBar("Reminder diagnostics", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s + 2.dp)) {
            val issues = checks.count { !it.ok }
            InfoBanner(
                if (issues == 0) "Everything MedReminder can check looks good. Some phone makers add their own battery limits, so keep the app installed and avoid force-stopping it."
                else "$issues setting${if (issues > 1) "s" else ""} could stop reminders from arriving on time. MedReminder can't guarantee delivery while these are off.",
                tone = if (issues == 0) com.gopinath.medreminder.core.designsystem.BannerTone.INFO else com.gopinath.medreminder.core.designsystem.BannerTone.WARNING,
            )
            checks.forEach { ch ->
                MedCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(if (ch.ok) Icons.Filled.CheckCircle else Icons.Outlined.ErrorOutline, null, tint = if (ch.ok) c.success else c.warning, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text(ch.title, style = MaterialTheme.typography.titleSmall)
                            Text(ch.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!ch.ok && ch.fixIntent != null && ch.fixLabel != null) TextButton(onClick = { runCatching { context.startActivity(ch.fixIntent) } }) { Text(ch.fixLabel) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Premium

@HiltViewModel
class PremiumViewModel @Inject constructor(val billing: BillingManager, settings: SettingsRepository) : ViewModel() {
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
    init { billing.loadOffers() }
}

@Composable
fun PremiumScreen(nav: NavHostController, vm: PremiumViewModel = hiltViewModel()) {
    val state by vm.billing.state.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val features = listOf(
        "Unlimited medicines" to "Free: up to 5 active", "Up to 10 family profiles" to "With their own schedules, stock and history",
        "Unlimited dose history" to "Free: last 30 days", "Custom refill alerts" to "Per-medicine thresholds and reminder dates",
        "Export medication history" to "CSV for your doctor or records", "Advanced adherence reports" to "Per medicine and per family member",
        "Cloud backup & sync" to "Encrypted in transit, private to you", "Multiple caregivers" to "Invite family with explicit consent",
    )
    Scaffold(topBar = { MedTopBar("", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl)) {
            Text(state.headline, style = MaterialTheme.typography.headlineMedium)
            Text("Everything your family needs to stay on track.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.l))
            MedCard {
                features.forEach { (t, sub) ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(Space.s + 4.dp))
                        Column { Text(t, style = MaterialTheme.typography.titleSmall); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            Spacer(Modifier.height(Space.l))
            when {
                s.premiumEntitled -> InfoBanner("Premium is active on this account. Manage or cancel any time in Google Play → Subscriptions.")
                state.loading -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
                state.offers.isEmpty() -> InfoBanner(state.message ?: "Premium isn't available right now.")
                else -> state.offers.forEach { o ->
                    Surface(onClick = { context.findActivity()?.let { vm.billing.launch(it, o) } }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth().padding(bottom = Space.s)) {
                        Row(Modifier.padding(Space.m), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(o.title, style = MaterialTheme.typography.titleMedium)
                                o.badge?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                            }
                            Text("${o.price} ${o.period}", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            state.message?.takeIf { state.offers.isNotEmpty() }?.let { InfoBanner(it) }
            Spacer(Modifier.height(Space.m))
            Text("Subscriptions renew automatically until cancelled in Google Play. Prices are shown by Google Play in your currency. Your medication data is never sold or used for advertising.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- Legal & help

@HiltViewModel
class LegalViewModel @Inject constructor(handle: SavedStateHandle) : ViewModel() { val doc: String = handle["doc"] ?: "privacy" }

@Composable
fun LegalScreen(nav: NavHostController, vm: LegalViewModel = hiltViewModel()) {
    val (title, sections) = when (vm.doc) {
        "terms" -> "Terms and Conditions" to LegalText.terms
        "help" -> "Help center" to LegalText.help
        else -> "Privacy Policy" to LegalText.privacy
    }
    Scaffold(topBar = { MedTopBar(title, onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl)) {
            sections.forEach { (h, body) -> SectionHeader(h); Text(body, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

object LegalText {
    val privacy = listOf(
        "Summary" to "MedReminder is built to keep your health information private. Your medicines, schedules, dose history and family profiles are stored on your phone in an encrypted database. We don't sell your data and never use it for advertising.",
        "What we store on your device" to "Medicine names and details you enter, schedules, dose records, stock levels, family profiles you create and optional photos. Photos never leave your device.",
        "Cloud backup and family sharing" to "Only if you sign in and turn on Premium cloud sync, your records are stored in Google Firebase under your account and protected by security rules so only you — and people you explicitly invite and who accept — can read them. You can revoke access at any time.",
        "Notifications" to "Reminders are generated on your device. By default medicine names are hidden on the lock screen; you can change this in Settings.",
        "Analytics and crash reports" to "Usage analytics are off unless you turn them on, and never include medicine names, doses, notes or family details. Anonymous crash reports help us fix bugs and can be turned off.",
        "Advertising" to "MedReminder shows no ads, and no health data or advertising ID is ever used for advertising.",
        "Your rights" to "Export all your data from Profile → Export my data. Delete your account and all data from Profile → Delete account and data.",
        "Medical disclaimer" to "MedReminder is a reminder and tracking tool. It doesn't diagnose conditions or recommend changes to your medication. Always follow your doctor's or pharmacist's advice.",
    )
    val terms = listOf(
        "Using MedReminder" to "MedReminder helps you remember and record medicines prescribed or recommended by a healthcare professional. You're responsible for the accuracy of what you enter.",
        "No medical advice" to "The app doesn't provide medical advice, diagnosis or treatment, and never recommends starting, stopping or changing a medicine.",
        "Reminder reliability" to "We work hard to deliver reminders on time, but Android settings, battery restrictions, device restarts or manufacturer software can delay or block notifications. Check Reminder diagnostics and don't rely on the app as your only safeguard for critical medicines.",
        "Subscriptions" to "Premium is billed through Google Play and renews until cancelled in Google Play. Free features remain available if you cancel.",
        "Family sharing" to "Only invite people you trust. You can revoke access at any time. Invitees see only what their access level allows.",
        "Purchases" to "MedReminder never orders or buys medicines on your behalf.",
    )
    val help = listOf(
        "Adding a medicine" to "Tap + on Home, Medicines or Schedule. Enter the name, dose and how often you take it. You can add several reminder schedules to one medicine, for example a morning dose and a different evening dose.",
        "Reminders aren't arriving" to "Open Profile → Reminder diagnostics. Allow notifications and \"Alarms & reminders\", and exempt MedReminder from battery optimisation. Some manufacturers need extra steps in their own battery settings.",
        "Taken, snoozed, skipped, missed" to "Tap Taken in the notification or app. Snooze reminds you again without changing the schedule. A dose not recorded within your missed-dose delay is marked Missed. You can correct any record from Dose history; the change is logged.",
        "Stock and refills" to "Stock goes down only when you mark a dose Taken. Recount any time from Refill & stock. The estimate shows how many days your stock should last on your current schedule.",
        "Family" to "Add profiles for people you care for (Premium). To let someone else help, invite them by email; they must sign in and accept before anything is shared.",
        "Time zones" to "Reminders follow your phone's local time. When you travel, an 8:00 AM dose stays at 8:00 AM local time.",
    )
}
