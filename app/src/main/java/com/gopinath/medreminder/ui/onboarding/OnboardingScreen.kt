package com.gopinath.medreminder.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gopinath.medreminder.core.designsystem.Brand
import com.gopinath.medreminder.core.designsystem.LocalStatusColors
import com.gopinath.medreminder.core.designsystem.MemberAvatar
import com.gopinath.medreminder.core.designsystem.PrimaryButton
import com.gopinath.medreminder.core.designsystem.ProgressBar
import com.gopinath.medreminder.core.designsystem.Space
import com.gopinath.medreminder.data.prefs.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    fun finish(then: () -> Unit) = viewModelScope.launch { settings.setOnboardingDone(true); then() }
}

private data class Slide(val title: String, val body: String, val art: @Composable () -> Unit)

@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    val slides = listOf(
        Slide("Never miss your medicine.", "Clear reminders at the right time, with one-tap Taken and Snooze — right from the notification.") { ReminderArt() },
        Slide("Manage your family's medicines.", "Keep separate schedules for parents, partners and children, and see who's on track today.") { FamilyArt() },
        Slide("Know when to refill.", "MedReminder estimates how many days your stock will last and reminds you before it runs out.") { StockArt() },
    )
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == slides.lastIndex

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(horizontal = Space.screen)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (!last) TextButton(onClick = { vm.finish(onDone) }) { Text("Skip") }
        }
        HorizontalPager(pager, modifier = Modifier.weight(1f)) { page ->
            val s = slides[page]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) { s.art() }
                Spacer(Modifier.height(Space.xl))
                Text(s.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Space.s + Space.xs))
                Text(s.body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = Space.l).semantics { contentDescription = "Page ${pager.currentPage + 1} of ${slides.size}" }, horizontalArrangement = Arrangement.Center) {
            repeat(slides.size) { i ->
                val w by animateDpAsState(if (i == pager.currentPage) 24.dp else 8.dp, label = "w")
                val c by animateColorAsState(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "c")
                Box(Modifier.padding(horizontal = 4.dp).height(8.dp).width(w).clip(CircleShape).background(c))
            }
        }
        PrimaryButton(
            text = if (last) "Get Started" else "Next",
            onClick = { if (last) vm.finish(onDone) else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth().padding(bottom = Space.l),
        )
    }
}

@Composable
private fun ReminderArt() {
    Box(Modifier.size(240.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, modifier = Modifier.width(260.dp)) {
            Column(Modifier.padding(Space.m)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Brand.Primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Medication, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(Space.s))
                    Text("MEDICINE TIME", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.weight(1f))
                    Text("8:00 AM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(Space.s))
                Text("Paracetamol", style = MaterialTheme.typography.titleMedium)
                Text("1 tablet · after food", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.s))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    listOf("Taken", "Snooze 10", "Snooze 15").forEach {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyArt() {
    val c = LocalStatusColors.current
    Box(Modifier.size(240.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Triple("Amma", 1, 1f), Triple("Appa", 2, 0.66f), Triple("You", 0, 0.5f)).forEach { (n, ci, p) ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp, modifier = Modifier.width(230.dp)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(n, ci, size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                            ProgressBar(p, color = if (p == 1f) c.success else MaterialTheme.colorScheme.primary)
                        }
                        if (p == 1f) { Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.Check, null, tint = c.success, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StockArt() {
    val c = LocalStatusColors.current
    Box(Modifier.size(240.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp, modifier = Modifier.width(240.dp)) {
            Column(Modifier.padding(Space.m)) {
                Text("Vitamin D3", style = MaterialTheme.typography.titleMedium)
                Text("8 tablets left · 1 a day", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.s + 4.dp))
                ProgressBar(0.27f, color = c.warning)
                Spacer(Modifier.height(Space.s))
                Text("About 8 days remaining", style = MaterialTheme.typography.labelLarge, color = c.warning)
                Text("Refill by Friday", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
