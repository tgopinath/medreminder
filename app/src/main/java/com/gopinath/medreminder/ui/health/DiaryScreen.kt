package com.gopinath.medreminder.ui.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.ConfirmDialog
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DiaryEntryEntity
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.HealthRepository
import com.gopinath.medreminder.domain.Moods
import com.gopinath.medreminder.ui.common.CollectMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiaryUi(val members: List<FamilyMemberEntity> = emptyList(), val memberId: String? = null, val entries: List<DiaryEntryEntity> = emptyList(), val use24h: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DiaryViewModel @Inject constructor(family: FamilyRepository, private val repo: HealthRepository, settings: SettingsRepository, private val time: TimeProvider) : ViewModel() {
    val member = MutableStateFlow<String?>(null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val ui = combine(family.members, member, settings.settings) { members, m, s -> DiaryUi(members, m ?: members.firstOrNull()?.id, use24h = s.use24h) }
        .flatMapLatest { base -> base.memberId?.let { id -> repo.diary(id).map { base.copy(entries = it) } } ?: flowOf(base) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DiaryUi())

    suspend fun add(mood: Int?, symptoms: List<String>, notes: String): String? {
        val id = ui.value.memberId ?: return "Add a profile first."
        return runCatching { repo.addDiary(id, time.now(), mood, symptoms, notes) }.fold({ _messages.send("Diary entry saved"); null }, { it.message ?: "Couldn't save" })
    }

    fun delete(id: String) = viewModelScope.launch { repo.deleteDiary(id); _messages.send("Entry deleted") }
}

@Composable
fun DiaryScreen(nav: NavHostController, vm: DiaryViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CollectMessages(vm.messages, snackbar)
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<DiaryEntryEntity?>(null) }

    Scaffold(
        topBar = { MedTopBar("Mood and symptoms", onBack = { nav.popBackStack() }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("How are you?") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = 96.dp)) {
            item { MemberPicker(ui.members, ui.memberId, { vm.member.value = it }, Modifier.padding(bottom = Space.s)) }
            item {
                Text("Note how you feel and any symptoms, so you can tell your doctor what happened and when.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ui.entries.isEmpty()) item { EmptyState(Icons.Outlined.EditNote, "No entries yet", "Tap \"How are you?\" to add your first entry.") }
            items(ui.entries, key = { it.id }) { e ->
                Spacer(Modifier.height(Space.s))
                MedCard(contentPadding = PaddingValues(start = Space.m, top = Space.s, bottom = Space.s, end = Space.xs)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Moods.label(e.mood)?.let { "Mood: $it" } ?: "No mood noted", style = MaterialTheme.typography.titleMedium)
                            if (e.symptomList.isNotEmpty()) Text(e.symptomList.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                            e.notes?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            Text("${Fmt.dateOfMillis(e.entryAt)}, ${Fmt.time(e.entryAt, ui.use24h)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { deleting = e }) { Icon(Icons.Outlined.Delete, "Delete entry") }
                    }
                }
            }
        }
    }
    if (adding) AddDiaryDialog(onDismiss = { adding = false }, onSave = vm::add)
    deleting?.let { e ->
        ConfirmDialog("Delete this entry?", "The entry from ${Fmt.dateOfMillis(e.entryAt)} will be removed.", "Delete", { vm.delete(e.id); deleting = null }, { deleting = null }, destructive = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDiaryDialog(onDismiss: () -> Unit, onSave: suspend (Int?, List<String>, String) -> String?) {
    var mood by remember { mutableStateOf<Int?>(null) }
    var symptoms by remember { mutableStateOf(setOf<String>()) }
    var other by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How are you?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { InfoBanner(it, tone = BannerTone.DANGER); Spacer(Modifier.height(Space.s)) }
                Text("Mood", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Moods.labels.forEachIndexed { i, l -> FilterChip(mood == i + 1, { mood = if (mood == i + 1) null else i + 1 }, label = { Text(l) }) }
                }
                Spacer(Modifier.height(Space.s))
                Text("Symptoms", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Moods.commonSymptoms.forEach { s -> val on = s in symptoms; FilterChip(on, { symptoms = if (on) symptoms - s else symptoms + s }, label = { Text(s) }) }
                }
                MedTextField(other, { other = it }, "Other symptom (optional)")
                Spacer(Modifier.height(Space.s))
                MedTextField(notes, { notes = it }, "Notes (optional)", singleLine = false)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    error = onSave(mood, symptoms.toList() + listOf(other).filter { it.isNotBlank() }, notes)
                    if (error == null) onDismiss()
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
