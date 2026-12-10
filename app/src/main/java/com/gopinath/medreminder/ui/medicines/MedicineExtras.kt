package com.gopinath.medreminder.ui.medicines

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.VoiceNotes
import com.gopinath.medreminder.domain.Meal
import com.gopinath.medreminder.domain.MealAnchor
import com.gopinath.medreminder.domain.MealTimes
import kotlinx.coroutines.delay

/** Picks "before / with / after" for each meal; shows the clock time each one works out to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MealAnchorPicker(tokens: List<String>, meals: MealTimes, use24h: Boolean, onChange: (List<String>) -> Unit) {
    val chosen = tokens.mapNotNull(MealAnchor::parse).toSet()
    Text("Pick when to take it", style = MaterialTheme.typography.labelLarge)
    Meal.entries.forEach { meal ->
        Spacer(Modifier.height(Space.xs))
        Text("${meal.label} (usually ${Fmt.time(meals.mealTime(meal), use24h)})", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MealAnchor.all.filter { it.meal == meal }.forEach { a ->
                val on = a in chosen
                FilterChip(
                    on,
                    { onChange(MealAnchor.all.filter { if (it == a) !on else it in chosen }.map { it.token }) },
                    label = { Text("${a.relation.label} · ${Fmt.time(meals.timeFor(a), use24h)}") },
                )
            }
        }
    }
    Spacer(Modifier.height(Space.xs))
    Text(
        "Meal times are in Settings. Tap a meal on the Home screen when you eat, and \"with\" or \"after\" doses move to follow it.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Record, play back or remove a family voice message for this medicine. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceReminderCard(vm: AddEditMedicineViewModel, medicineId: String) {
    val context = LocalContext.current
    val state by vm.voice.collectAsStateWithLifecycle()
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var seconds by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    fun stopRecording() {
        recorder?.let { vm.voiceRecorded(VoiceNotes.stop(it) && seconds >= 1) }
        if (seconds < 1) error = "That was too short. Hold on a little longer and try again."
        recorder = null
    }
    fun startRecording() {
        error = null
        player?.release(); player = null
        recorder = runCatching { VoiceNotes.startRecording(context, medicineId) }
            .onFailure { error = "Couldn't start recording. Check that no other app is using the microphone." }
            .getOrNull()
        seconds = 0
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else error = "MedReminder needs the microphone only to record this message. You can allow it in Settings."
    }

    LaunchedEffect(recorder) {
        while (recorder != null) {
            delay(1000)
            seconds++
            if (seconds >= VoiceNotes.MAX_SECONDS) stopRecording()
        }
    }
    DisposableEffect(Unit) { onDispose { recorder?.let { VoiceNotes.stop(it) }; player?.release() } }

    MedCard {
        Text(
            "Record someone in the family saying, for example, \"Amma, BP mathirai saapidunga\". It plays when this medicine is due, " +
                "in place of the usual sound. It stays on this phone and isn't uploaded.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.s))
        error?.let { InfoBanner(it, tone = BannerTone.WARNING); Spacer(Modifier.height(Space.s)) }
        val hasClip = state == VoiceState.SAVED || state == VoiceState.DRAFT
        when {
            recorder != null -> PrimaryButton("Stop recording (0:%02d / 0:%02d)".format(seconds, VoiceNotes.MAX_SECONDS), { stopRecording() }, icon = Icons.Filled.Stop)
            hasClip -> {
                Text(if (state == VoiceState.DRAFT) "New message recorded. Save the medicine to keep it." else "A voice message is set for this medicine.",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(Space.s))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    SecondaryButton(if (player != null) "Stop" else "Play", {
                        if (player != null) { player?.release(); player = null }
                        else player = vm.voicePlaybackFile()?.let { f -> VoiceNotes.preview(f) { player = null } }
                    }, icon = if (player != null) Icons.Filled.Stop else Icons.Filled.PlayArrow)
                    SecondaryButton("Record again", {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }, icon = Icons.Filled.Mic)
                    SecondaryButton("Remove", { player?.release(); player = null; vm.removeVoice() }, icon = Icons.Outlined.Delete)
                }
            }
            else -> PrimaryButton("Record a voice message", {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }, icon = Icons.Filled.Mic)
        }
    }
}
