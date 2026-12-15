package com.gopinath.medreminder.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.gopinath.medreminder.core.designsystem.EmptyState
import com.gopinath.medreminder.core.designsystem.MedCard
import com.gopinath.medreminder.core.designsystem.MedTopBar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.data.db.NotificationEntity
import com.gopinath.medreminder.data.db.NotificationType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.NotificationRepository
import com.gopinath.medreminder.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationsViewModel @Inject constructor(private val repo: NotificationRepository, settings: SettingsRepository) : ViewModel() {
    val ui = combine(repo.all, settings.settings) { n, s -> n to s.use24h }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<NotificationEntity>() to false)
    fun read(id: String) = viewModelScope.launch { repo.markRead(id) }
    fun readAll() = viewModelScope.launch { repo.markAllRead() }
}

private fun icon(t: NotificationType) = when (t) {
    NotificationType.MEDICINE_REMINDER -> Icons.Outlined.Alarm; NotificationType.UPCOMING_DOSE -> Icons.Outlined.Schedule
    NotificationType.MISSED_DOSE -> Icons.Outlined.EventBusy; NotificationType.LOW_STOCK -> Icons.Outlined.Inventory2
    NotificationType.REFILL_ALERT -> Icons.Outlined.ShoppingCart; NotificationType.EXPIRY_ALERT -> Icons.Outlined.WarningAmber
    NotificationType.FAMILY_ACTIVITY -> Icons.Outlined.FamilyRestroom
    NotificationType.APPOINTMENT -> Icons.Outlined.Event
}

@Composable
fun NotificationsScreen(nav: NavHostController, vm: NotificationsViewModel = hiltViewModel()) {
    val (items, use24h) = vm.ui.collectAsStateWithLifecycle().value
    var filter by rememberSaveable { mutableStateOf<NotificationType?>(null) }
    val shown = items.filter { filter == null || it.notificationType == filter }
    Scaffold(
        topBar = { MedTopBar("Notifications", onBack = { nav.popBackStack() }, actions = { if (items.any { !it.isRead }) TextButton(onClick = vm::readAll) { Text("Mark all read") } }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    FilterChip(filter == null, { filter = null }, label = { Text("All") })
                    NotificationType.entries.forEach { t -> FilterChip(filter == t, { filter = t }, label = { Text(t.label) }) }
                }
            }
            if (shown.isEmpty()) item { EmptyState(Icons.Outlined.NotificationsNone, "You're all caught up", "Reminders, missed doses, stock and family updates will appear here.") }
            items(shown, key = { it.id }) { n ->
                MedCard(onClick = {
                    vm.read(n.id)
                    when (n.notificationType) {
                        NotificationType.LOW_STOCK, NotificationType.REFILL_ALERT, NotificationType.EXPIRY_ALERT -> n.medicineId?.let { nav.navigate(Routes.refill(it)) }
                        NotificationType.FAMILY_ACTIVITY -> n.familyMemberId?.let { nav.navigate(Routes.familyMember(it)) }
                        NotificationType.APPOINTMENT -> nav.navigate(Routes.APPOINTMENTS)
                        else -> n.medicineId?.let { nav.navigate(Routes.medicine(it)) }
                    }
                }) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Icon(icon(n.notificationType), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = if (n.isRead) FontWeight.Normal else FontWeight.SemiBold)
                            Text(n.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${Fmt.dateOfMillis(n.scheduledAt)} · ${Fmt.time(n.scheduledAt, use24h)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!n.isRead) Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
        }
    }
}
