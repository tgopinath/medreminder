package com.gopinath.medreminder.watch

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.gopinath.medreminder.wearprotocol.WatchAction
import com.gopinath.medreminder.wearprotocol.WatchActionType
import com.gopinath.medreminder.wearprotocol.WatchDose
import com.gopinath.medreminder.wearprotocol.WatchStatus
import com.gopinath.medreminder.wearprotocol.WatchToday
import com.gopinath.medreminder.wearprotocol.WearProtocol
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Today's doses from the phone, and Taken / Snooze / Skip sent back to it. */
class WatchViewModel(app: Application) : AndroidViewModel(app) {
    val today = MutableStateFlow<WatchToday?>(null)
    val loading = MutableStateFlow(true)
    val message = MutableStateFlow<String?>(null)
    /** Doses tapped here and not yet confirmed by the phone, shown as done straight away. */
    val sent = MutableStateFlow<Map<String, WatchActionType>>(emptyMap())

    private val data = Wearable.getDataClient(app)
    private val listener = DataClient.OnDataChangedListener { events ->
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WearProtocol.TODAY_PATH }
            .lastOrNull()?.let { read(DataMapItem.fromDataItem(it.dataItem).dataMap.getString(WearProtocol.TODAY_KEY)) }
    }

    init {
        data.addListener(listener)
        viewModelScope.launch {
            runCatching { data.dataItems.await().use { buf -> buf.filter { it.uri.path == WearProtocol.TODAY_PATH }.lastOrNull()?.let { DataMapItem.fromDataItem(it).dataMap.getString(WearProtocol.TODAY_KEY) } } }
                .onSuccess { read(it) }
                .onFailure { message.value = "Can't reach the phone" }
            loading.value = false
        }
    }

    private fun read(json: String?) {
        val t = json?.let(WearProtocol::decodeToday) ?: return
        today.value = t
        // The phone's copy is the truth: forget local marks the phone has now recorded.
        sent.value = sent.value.filterKeys { id -> t.doses.firstOrNull { it.id == id }?.status?.isOpen == true }
        loading.value = false
    }

    fun act(dose: WatchDose, type: WatchActionType) = viewModelScope.launch {
        val app = getApplication<Application>()
        val nodes = runCatching { Wearable.getNodeClient(app).connectedNodes.await() }.getOrDefault(emptyList())
        if (nodes.isEmpty()) { message.value = "Phone not connected. Mark it on your phone."; return@launch }
        val bytes = WearProtocol.encode(WatchAction(dose.id, type))
        val ok = nodes.map { n -> runCatching { Wearable.getMessageClient(app).sendMessage(n.id, WearProtocol.ACTION_PATH, bytes).await() }.isSuccess }.any { it }
        if (ok) { sent.value = sent.value + (dose.id to type); message.value = null } else message.value = "Couldn't send to the phone. Try again."
    }

    override fun onCleared() { data.removeListener(listener) }
}

private val WatchColors = Colors(primary = Color(0xFF72B6A5), primaryVariant = Color(0xFF237C70), secondary = Color(0xFFE9A23B), error = Color(0xFFD9534F))

class WatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colors = WatchColors) { WatchApp() } }
    }
}

/** Label for a dose's state, taking a just-sent action into account. */
internal fun stateLabel(dose: WatchDose, pending: WatchActionType?): String = when (pending) {
    WatchActionType.TAKEN -> "Taken ✓"
    WatchActionType.SKIP -> "Skipped"
    WatchActionType.SNOOZE -> "Snoozed ${WearProtocol.SNOOZE_MINUTES} min"
    null -> when (dose.status) {
        WatchStatus.PENDING -> "Due ${dose.time}"
        WatchStatus.SNOOZED -> "Snoozed"
        WatchStatus.TAKEN -> "Taken ✓"
        WatchStatus.SKIPPED -> "Skipped"
        WatchStatus.MISSED -> "Missed"
    }
}

@Composable
fun WatchApp(vm: WatchViewModel = viewModel()) {
    val today by vm.today.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val sent by vm.sent.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val list = rememberScalingLazyListState()

    val selected = open?.let { id -> today?.doses?.firstOrNull { it.id == id } }
    if (selected != null) {
        BackHandler { open = null }
        DoseScreen(selected, sent[selected.id], onAct = { vm.act(selected, it); open = null })
        return
    }

    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = list) }) {
        ScalingLazyColumn(state = list, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 28.dp)) {
            val t = today
            item {
                ListHeader { Text(if (t == null) "MedReminder" else "Today · ${t.takenCount}/${t.doses.size} taken", textAlign = TextAlign.Center) }
            }
            message?.let { m -> item { Text(m, style = MaterialTheme.typography.caption2, color = MaterialTheme.colors.error, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 6.dp)) } }
            when {
                t == null && loading -> item { Text("Loading…", textAlign = TextAlign.Center) }
                t == null -> item { Text("Open MedReminder on your phone to see today's doses here.", textAlign = TextAlign.Center, style = MaterialTheme.typography.body2) }
                t.doses.isEmpty() -> item { Text("No doses today.", textAlign = TextAlign.Center) }
                else -> items(t.doses, key = { it.id }) { d ->
                    val pending = sent[d.id]
                    val due = d.status.isOpen && pending == null
                    Chip(
                        onClick = { open = d.id },
                        label = { Text(d.medicine, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text(listOfNotNull(stateLabel(d, pending), d.member).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = if (due) ChipDefaults.primaryChipColors() else ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DoseScreen(d: WatchDose, pending: WatchActionType?, onAct: (WatchActionType) -> Unit) {
    val list = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = list) }) {
        ScalingLazyColumn(state = list, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 28.dp)) {
            item { Text(d.medicine, style = MaterialTheme.typography.title3, textAlign = TextAlign.Center) }
            item { Text(d.detail, style = MaterialTheme.typography.body2, textAlign = TextAlign.Center) }
            item { Text(listOfNotNull(d.time, d.member, stateLabel(d, pending)).joinToString(" · "), style = MaterialTheme.typography.caption2, textAlign = TextAlign.Center) }
            if (d.status.isOpen && pending == null) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { onAct(WatchActionType.SKIP) }, colors = ButtonDefaults.secondaryButtonColors(), modifier = Modifier.size(ButtonDefaults.SmallButtonSize)) { Icon(Icons.Filled.Close, "Skip") }
                        Button(onClick = { onAct(WatchActionType.TAKEN) }, modifier = Modifier.size(ButtonDefaults.LargeButtonSize)) { Icon(Icons.Filled.Check, "Taken") }
                        Button(onClick = { onAct(WatchActionType.SNOOZE) }, colors = ButtonDefaults.secondaryButtonColors(), modifier = Modifier.size(ButtonDefaults.SmallButtonSize)) { Icon(Icons.Filled.Snooze, "Snooze ${WearProtocol.SNOOZE_MINUTES} minutes") }
                    }
                }
                item { Text("Taken is recorded on your phone, with stock and history.", style = MaterialTheme.typography.caption3, textAlign = TextAlign.Center) }
            }
        }
    }
}
