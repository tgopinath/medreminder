package com.gopinath.medreminder.ui.inventory

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.ads.BannerAd
import com.gopinath.medreminder.core.designsystem.BannerTone
import com.gopinath.medreminder.core.designsystem.DateField
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.InfoBanner
import com.gopinath.medreminder.core.designsystem.KeyValue
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTextField
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.ProgressBar
import com.gopinath.medreminder.core.designsystem.SecondaryButton
import com.gopinath.medreminder.core.designsystem.SectionHeader
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.designsystem.StockStatusPill
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.MedicineWithDetails
import com.gopinath.medreminder.data.db.StockTransactionEntity
import com.gopinath.medreminder.data.db.StockTransactionType
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.InventoryRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.domain.StockStatus
import com.gopinath.medreminder.navigation.Routes
import com.gopinath.medreminder.ui.common.StockInfo
import com.gopinath.medreminder.ui.common.stockInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class InvRow(val m: MedicineWithDetails, val info: StockInfo)

@HiltViewModel
class InventoryViewModel @Inject constructor(meds: MedicineRepository, settings: SettingsRepository, time: TimeProvider) : ViewModel() {
    val ui = combine(meds.medicines, settings.settings) { list, s ->
        list.filter { it.inventory != null }.mapNotNull { m -> m.stockInfo(s.refillAlertDays, time.today(), time.zone())?.let { InvRow(m, it) } }
            .sortedBy { it.info.status.let { st -> when (st) { StockStatus.EXPIRED -> 0; StockStatus.OUT_OF_STOCK -> 1; StockStatus.LOW_STOCK -> 2; StockStatus.EXPIRING_SOON -> 3; StockStatus.IN_STOCK -> 4 } } } to s
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<InvRow>() to AppSettings())
}

@Composable
fun InventoryScreen(nav: NavHostController, vm: InventoryViewModel = hiltViewModel()) {
    val (rows, s) = vm.ui.collectAsStateWithLifecycle().value
    var filter by rememberSaveable { mutableStateOf<StockStatus?>(null) }
    val shown = rows.filter { filter == null || it.info.status == filter || (filter == StockStatus.LOW_STOCK && it.info.estimate.needsRefill) }
    Scaffold(topBar = { MedTopBar("Medicine inventory", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s + 2.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    FilterChip(filter == null, { filter = null }, label = { Text("All (${rows.size})") })
                    StockStatus.entries.forEach { st ->
                        val n = rows.count { it.info.status == st }
                        FilterChip(filter == st, { filter = st }, label = { Text("${st.label} ($n)") })
                    }
                }
            }
            if (shown.isEmpty()) item { EmptyState(Icons.Outlined.Inventory2, "No stock to show", "Turn on stock tracking when adding or editing a medicine.") }
            items(shown, key = { it.m.medicine.id }) { r ->
                val inv = r.m.inventory!!
                MedCard(onClick = { nav.navigate(Routes.refill(r.m.medicine.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.m.medicine.medicineName + (r.m.medicine.strength?.let { " $it" } ?: ""), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(r.m.member?.name ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StockStatusPill(r.info.status)
                    }
                    Spacer(Modifier.height(Space.s + 2.dp))
                    val c = LocalStatusColors.current
                    val color = when (r.info.status) { StockStatus.IN_STOCK -> c.success; StockStatus.LOW_STOCK, StockStatus.EXPIRING_SOON -> c.warning; else -> c.danger }
                    val days = r.info.estimate.daysRemaining
                    ProgressBar(if (days == null) 1f else (days / 30f), color = color)
                    Spacer(Modifier.height(Space.s))
                    Row {
                        Text("${Fmt.quantity(inv.currentQuantity)} ${inv.unit.label.lowercase()} (est.)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(days?.let { "~$it days left" } ?: "As needed", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    inv.expiryDate?.let { Text("Expires ${Fmt.date(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            item { BannerAd(s.isPremium, Modifier.padding(top = Space.m)) }
        }
    }
}

@HiltViewModel
class RefillViewModel @Inject constructor(
    handle: SavedStateHandle, meds: MedicineRepository, private val inventory: InventoryRepository, settings: SettingsRepository, val time: TimeProvider,
) : ViewModel() {
    val medicineId: String = handle["medicineId"]!!
    val state = combine(meds.medicine(medicineId), inventory.transactions(medicineId), settings.settings) { m, tx, s -> Triple(m, tx, s) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private fun run(ok: String, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { _messages.send(ok) }.onFailure { _messages.send(it.message ?: "Something went wrong") }
    }
    fun refill(qty: Double?, expiry: LocalDate?, batch: String, notes: String) = run("Refill recorded") {
        require(qty != null && qty > 0) { "Enter how many units you bought." }
        inventory.refill(medicineId, qty, expiry?.toEpochDay(), batch, notes)
    }
    fun recount(qty: Double?) = run("Stock count confirmed") { require(qty != null && qty >= 0) { "Enter the number you counted." }; inventory.confirmCount(medicineId, qty, null) }
    fun saveSettings(threshold: Double?, daily: Double?, expiry: LocalDate?, purchase: LocalDate?, batch: String, reminder: LocalDate?) = run("Saved") {
        require(threshold != null && threshold >= 0) { "Enter a valid low-stock threshold." }
        require(daily == null || daily > 0) { "Daily use must be more than zero, or leave it empty to calculate from the schedule." }
        inventory.updateSettings(medicineId, threshold, daily, expiry?.toEpochDay(), purchase?.toEpochDay(), batch, reminder?.toEpochDay())
    }
}

@Composable
fun RefillScreen(nav: NavHostController, vm: RefillViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var dialog by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    val (m, tx, s) = st ?: return
    if (m?.inventory == null) return
    val inv = m.inventory
    val info = m.stockInfo(s.refillAlertDays, vm.time.today(), vm.time.zone()) ?: return
    val c = LocalStatusColors.current

    Scaffold(topBar = { MedTopBar("Refill & stock", onBack = { nav.popBackStack() }) }, snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl)) {
            Text(m.medicine.medicineName + (m.medicine.strength?.let { " $it" } ?: ""), style = MaterialTheme.typography.headlineSmall)
            Text(m.member?.name ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.m))
            if (info.estimate.needsRefill) { InfoBanner("Stock has reached your refill threshold. Time to reorder from your pharmacy.", tone = BannerTone.WARNING); Spacer(Modifier.height(Space.s)) }
            if (info.status == StockStatus.EXPIRED) { InfoBanner("This stock has expired. Check with your pharmacist before taking it.", tone = BannerTone.DANGER); Spacer(Modifier.height(Space.s)) }
            MedCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Estimated stock", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${Fmt.quantity(inv.currentQuantity)} ${inv.unit.label.lowercase()}", style = MaterialTheme.typography.headlineMedium)
                    }
                    StockStatusPill(info.status)
                }
                Spacer(Modifier.height(Space.s))
                KeyValue("Daily usage", if (info.estimate.dailyUsage > 0) "${Fmt.quantity(info.estimate.dailyUsage)} ${inv.unit.label.lowercase()}" + if (inv.dailyConsumptionOverride != null) " (set by you)" else " (from schedule)" else "Not on a schedule")
                KeyValue("Estimated stock remaining", info.estimate.daysRemaining?.let { "$it days" } ?: "—")
                KeyValue("Expected refill date", info.estimate.refillByDate?.let { Fmt.date(it) } ?: "—")
                KeyValue("Low-stock alert at", "${Fmt.quantity(inv.lowStockThreshold)} ${inv.unit.label.lowercase()}")
                HorizontalDivider(Modifier.padding(vertical = Space.s))
                Text(
                    inv.lastConfirmedAt?.let { "Last confirmed: ${Fmt.quantity(inv.lastConfirmedQuantity ?: 0.0)} on ${Fmt.dateOfMillis(it)}. The estimate since then subtracts doses marked Taken." }
                        ?: "Not counted yet. The estimate subtracts doses marked Taken from the starting amount.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(Space.m))
            PrimaryButton("Mark as refilled", { dialog = "refill" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.AddShoppingCart)
            Spacer(Modifier.height(Space.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                SecondaryButton("Recount stock", { dialog = "count" }, Modifier.weight(1f), icon = Icons.Outlined.Checklist)
                SecondaryButton("Alert settings", { if (s.isPremium) dialog = "settings" else nav.navigate(Routes.PREMIUM) }, Modifier.weight(1f), icon = Icons.Outlined.Tune)
            }
            if (!s.isPremium) Text("Custom refill alerts are part of Premium. Default alerts are always on.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.xs))
            Spacer(Modifier.height(Space.xs))
            Text("MedReminder never orders medicines for you.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionHeader("Details")
            MedCard {
                KeyValue("Expiry date", Fmt.date(inv.expiryDate))
                KeyValue("Purchase date", Fmt.date(inv.purchaseDate))
                KeyValue("Batch number", inv.batchNumber ?: "—")
                KeyValue("Refill reminder", Fmt.date(inv.refillReminderDate))
            }
            SectionHeader("Purchase & stock history")
            if (tx.isEmpty()) Text("No stock changes yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else MedCard {
                tx.take(50).forEachIndexed { i, t -> if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp)); TxRow(t, s.use24h) }
            }
        }
    }

    when (dialog) {
        "refill" -> {
            var qty by remember { mutableStateOf("") }; var batch by remember { mutableStateOf("") }; var exp by remember { mutableStateOf<LocalDate?>(null) }; var notes by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest = { dialog = null }, title = { Text("Add purchased stock") }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    MedTextField(qty, { qty = it }, "Quantity bought (${inv.unit.label.lowercase()})", keyboardType = KeyboardType.Decimal)
                    DateField("New expiry date", exp, { exp = it }, clearable = true, placeholder = "Keep current")
                    MedTextField(batch, { batch = it }, "Batch number (optional)")
                    MedTextField(notes, { notes = it }, "Note (optional)", placeholder = "e.g. City Pharmacy")
                }
            }, confirmButton = { TextButton(onClick = { vm.refill(qty.toDoubleOrNull(), exp, batch, notes); dialog = null }) { Text("Add stock") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } })
        }
        "count" -> {
            var qty by remember { mutableStateOf(Fmt.quantity(inv.currentQuantity)) }
            AlertDialog(onDismissRequest = { dialog = null }, title = { Text("Recount stock") }, text = {
                Column { Text("Enter what you actually have now. This becomes your confirmed stock.", style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(Space.s))
                    MedTextField(qty, { qty = it }, "Counted (${inv.unit.label.lowercase()})", keyboardType = KeyboardType.Decimal) }
            }, confirmButton = { TextButton(onClick = { vm.recount(qty.toDoubleOrNull()); dialog = null }) { Text("Confirm") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } })
        }
        "settings" -> {
            var threshold by remember { mutableStateOf(Fmt.quantity(inv.lowStockThreshold)) }
            var daily by remember { mutableStateOf(inv.dailyConsumptionOverride?.let { Fmt.quantity(it) } ?: "") }
            var exp by remember { mutableStateOf(inv.expiryDate?.let(LocalDate::ofEpochDay)) }
            var purchase by remember { mutableStateOf(inv.purchaseDate?.let(LocalDate::ofEpochDay)) }
            var batch by remember { mutableStateOf(inv.batchNumber ?: "") }
            var reminder by remember { mutableStateOf(inv.refillReminderDate?.let(LocalDate::ofEpochDay)) }
            AlertDialog(onDismissRequest = { dialog = null }, title = { Text("Stock & alert settings") }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    MedTextField(threshold, { threshold = it }, "Low-stock threshold", keyboardType = KeyboardType.Decimal)
                    MedTextField(daily, { daily = it }, "Daily usage (optional)", keyboardType = KeyboardType.Decimal, supporting = "Leave empty to calculate from the schedule")
                    DateField("Refill reminder date", reminder, { reminder = it }, clearable = true)
                    DateField("Expiry date", exp, { exp = it }, clearable = true)
                    DateField("Purchase date", purchase, { purchase = it }, clearable = true)
                    MedTextField(batch, { batch = it }, "Batch number")
                }
            }, confirmButton = { TextButton(onClick = { vm.saveSettings(threshold.toDoubleOrNull(), daily.toDoubleOrNull(), exp, purchase, batch, reminder); dialog = null }) { Text("Save") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun TxRow(t: StockTransactionEntity, use24h: Boolean) {
    val c = LocalStatusColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t.transactionType.label, style = MaterialTheme.typography.bodyMedium)
            Text("${Fmt.dateOfMillis(t.transactionDate)} ${Fmt.time(t.transactionDate, use24h)}" + (t.notes?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(Space.s))
        Text((if (t.quantity > 0) "+" else "") + Fmt.quantity(t.quantity), style = MaterialTheme.typography.titleSmall,
            color = if (t.transactionType == StockTransactionType.REFILL || t.quantity > 0) c.success else MaterialTheme.colorScheme.onSurface)
    }
}
