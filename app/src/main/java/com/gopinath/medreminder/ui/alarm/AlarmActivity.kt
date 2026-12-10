package com.gopinath.medreminder.ui.alarm

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.gopinath.medreminder.core.designsystem.MedTheme
import com.gopinath.medreminder.core.designsystem.MedicineAvatar
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.VoiceNotes
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.reminder.AlarmRingService
import com.gopinath.medreminder.reminder.AndroidAlarmScheduler
import com.gopinath.medreminder.reminder.DoseActions
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The full-screen alarm shown over the lock screen when a dose is due in alarm style. Big Taken,
 * Snooze and Dismiss buttons, the pill photo, and (when names are hidden on the lock screen) no
 * medicine details until the phone is unlocked.
 */
@AndroidEntryPoint
class AlarmActivity : ComponentActivity() {
    @Inject lateinit var db: MedDatabase
    @Inject lateinit var actions: DoseActions
    @Inject lateinit var session: UserSession
    @Inject lateinit var settings: SettingsRepository

    private val revealed = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val doseId = intent.getStringExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID) ?: return finish()
        val keyguard = getSystemService(KeyguardManager::class.java)
        revealed.value = !keyguard.isKeyguardLocked

        // Close as soon as the dose is recorded anywhere (notification button, another device).
        lifecycleScope.launch {
            db.doseDao().observeItem(doseId).collect { item -> if (item == null || !item.dose.status.isOpen) finish() }
        }
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings(onboardingDone = true))
            val item by remember { db.doseDao().observeItem(doseId).filterNotNull() }.collectAsStateWithLifecycle(initialValue = null)
            MedTheme(themeMode = s.themeMode) {
                item?.let { d ->
                    AlarmScreen(
                        item = d,
                        settings = s,
                        showDetails = revealed.value || !s.hideNamesOnLockScreen,
                        hasVoice = VoiceNotes.exists(this, d.dose.medicineId),
                        onReveal = {
                            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                                override fun onDismissSucceeded() { revealed.value = true }
                            })
                        },
                        onTaken = { act { actions.markTaken(doseId, session.actorName()) } },
                        onSnooze = { act { actions.snooze(doseId, s.snoozeMinutes, session.actorName()) } },
                        onDismiss = {
                            AlarmRingService.stopIfRinging(this, doseId, keepNotification = true)
                            finish()
                        },
                    )
                }
            }
        }
    }

    private fun act(block: suspend () -> Unit) {
        lifecycleScope.launch { block(); finish() }
    }
}

@Composable
private fun AlarmScreen(
    item: DoseItem,
    settings: AppSettings,
    showDetails: Boolean,
    hasVoice: Boolean,
    onReveal: () -> Unit,
    onTaken: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    val d = item.dose
    val due = d.snoozedUntil ?: d.scheduledAt
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer).safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Medicine time", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(
            Fmt.time(due, settings.use24h),
            fontSize = 64.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Spacer(Modifier.height(24.dp))
        if (showDetails) {
            MedicineAvatar(item.medicineType, item.photoPath, size = 140.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                item.medicineName + (item.strength?.let { " $it" } ?: ""),
                style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(Fmt.dose(d.dosageQuantity, item.dosageUnit), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (item.memberName.isNotBlank()) Text("For ${item.memberName}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            item.foodInstruction?.takeIf { it.name != "NONE" }?.let { Text(it.label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer) }
            item.customInstruction?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer) }
            if (hasVoice) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.RecordVoiceOver, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(6.dp))
                    Text("Playing a family voice message", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        } else {
            Text("Unlock to see which medicine is due.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onReveal, modifier = Modifier.heightIn(min = 48.dp)) { Text("Unlock and show") }
        }
        Spacer(Modifier.weight(1f))
        if (showDetails) {
            Button(
                onClick = onTaken,
                modifier = Modifier.fillMaxWidth().height(72.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Icon(Icons.Filled.Check, null)
                Spacer(Modifier.width(8.dp))
                Text("Taken", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onSnooze, modifier = Modifier.weight(1f).height(56.dp)) {
                Icon(Icons.Filled.Snooze, null)
                Spacer(Modifier.width(6.dp))
                Text("Snooze ${settings.snoozeMinutes} min")
            }
            TextButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(56.dp)) { Text("Stop ringing") }
        }
        Text(
            "The reminder stays in your notifications until you record the dose.",
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
