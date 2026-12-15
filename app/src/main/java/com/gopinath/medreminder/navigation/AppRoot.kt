package com.gopinath.medreminder.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gopinath.medreminder.ui.auth.AuthScreen
import com.gopinath.medreminder.ui.family.AddFamilyMemberScreen
import com.gopinath.medreminder.ui.family.FamilyMemberScreen
import com.gopinath.medreminder.ui.family.FamilyScreen
import com.gopinath.medreminder.ui.family.InviteScreen
import com.gopinath.medreminder.ui.history.DoseDetailScreen
import com.gopinath.medreminder.ui.history.HistoryScreen
import com.gopinath.medreminder.ui.health.AppointmentEditScreen
import com.gopinath.medreminder.ui.health.AppointmentsScreen
import com.gopinath.medreminder.ui.health.DiaryScreen
import com.gopinath.medreminder.ui.health.HealthLogsScreen
import com.gopinath.medreminder.ui.home.HomeScreen
import com.gopinath.medreminder.ui.inventory.InventoryScreen
import com.gopinath.medreminder.ui.inventory.RefillScreen
import com.gopinath.medreminder.ui.medicines.AddEditMedicineScreen
import com.gopinath.medreminder.ui.medicines.MedicineDetailScreen
import com.gopinath.medreminder.ui.medicines.MedicinesScreen
import com.gopinath.medreminder.ui.notifications.NotificationsScreen
import com.gopinath.medreminder.ui.onboarding.OnboardingScreen
import com.gopinath.medreminder.ui.profile.DiagnosticsScreen
import com.gopinath.medreminder.ui.profile.LegalScreen
import com.gopinath.medreminder.ui.profile.PremiumScreen
import com.gopinath.medreminder.ui.profile.ProfileScreen
import com.gopinath.medreminder.ui.schedule.ScheduleScreen
import com.gopinath.medreminder.ui.splash.SplashScreen

sealed interface DeepLink { data class Dose(val id: String) : DeepLink; data class Route(val route: String) : DeepLink }

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val AUTH = "auth"
    const val HOME = "home"
    const val SCHEDULE = "schedule"
    const val MEDICINES = "medicines"
    const val FAMILY = "family"
    const val PROFILE = "profile"
    const val HISTORY = "history"
    const val INVENTORY = "inventory"
    const val NOTIFICATIONS = "notifications"
    const val DIAGNOSTICS = "diagnostics"
    const val PREMIUM = "premium"
    const val FAMILY_ADD = "family/add"
    const val HEALTH_LOGS = "health"
    const val DIARY = "diary"
    const val APPOINTMENTS = "appointments"

    fun addMedicine(memberId: String? = null) = "medicine/edit?id=&memberId=${memberId.orEmpty()}"
    fun editMedicine(id: String) = "medicine/edit?id=$id&memberId="
    fun medicine(id: String) = "medicine/$id"
    fun dose(id: String) = "dose/${android.net.Uri.encode(id)}"
    fun refill(medicineId: String) = "refill/$medicineId"
    fun familyMember(id: String) = "family/member/$id"
    fun editFamilyMember(id: String) = "family/edit/$id"
    fun invite(memberId: String? = null) = "family/invite?memberId=${memberId.orEmpty()}"
    fun history(memberId: String? = null) = "history?memberId=${memberId.orEmpty()}"
    fun legal(doc: String) = "legal/$doc"
    fun editAppointment(id: String? = null) = "appointment/edit?id=${id.orEmpty()}"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Routes.SCHEDULE, "Schedule", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    Tab(Routes.MEDICINES, "Medicines", Icons.Outlined.Medication, Icons.Filled.Medication),
    Tab(Routes.FAMILY, "Family", Icons.Outlined.FamilyRestroom, Icons.Filled.FamilyRestroom),
    Tab(Routes.PROFILE, "Profile", Icons.Outlined.Person, Icons.Filled.Person),
)

fun NavHostController.goTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

fun NavHostController.enterMain() = navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }

@Composable
fun AppRoot(deepLink: DeepLink?, onDeepLinkHandled: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val showBar = tabs.any { it.route == current }

    LaunchedEffect(deepLink, current) {
        if (deepLink == null || current == null || current == Routes.SPLASH || current == Routes.ONBOARDING || current == Routes.AUTH) return@LaunchedEffect
        when (deepLink) {
            is DeepLink.Dose -> nav.navigate(Routes.dose(deepLink.id))
            is DeepLink.Route -> when (deepLink.route) {
                "history" -> nav.navigate(Routes.history())
                "inventory" -> nav.navigate(Routes.INVENTORY)
                "family" -> nav.goTab(Routes.FAMILY)
                "appointments" -> nav.navigate(Routes.APPOINTMENTS)
                else -> nav.goTab(Routes.HOME)
            }
        }
        onDeepLinkHandled()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = dp_()) {
                tabs.forEach { t ->
                    val selected = current == t.route
                    NavigationBarItem(
                        selected = selected, onClick = { nav.goTab(t.route) },
                        icon = { Icon(if (selected) t.selectedIcon else t.icon, contentDescription = null) },
                        label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav, startDestination = Routes.SPLASH, modifier = Modifier.padding(bottom = if (showBar) padding.calculateBottomPadding() else androidx.compose.ui.unit.Dp(0f)),
            enterTransition = { fadeIn(tween(220)) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(220), initialOffset = { it / 12 }) },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(220), targetOffset = { it / 12 }) },
        ) {
            composable(Routes.SPLASH) {
                SplashScreen(onResult = { dest ->
                    nav.navigate(dest) { popUpTo(Routes.SPLASH) { inclusive = true } }
                })
            }
            composable(Routes.ONBOARDING) { OnboardingScreen(onDone = { nav.navigate(Routes.AUTH) { popUpTo(0) { inclusive = true } } }) }
            composable(Routes.AUTH) { AuthScreen(onDone = { nav.enterMain() }, onLegal = { nav.navigate(Routes.legal(it)) }) }

            composable(Routes.HOME) { HomeScreen(nav) }
            composable(Routes.SCHEDULE) { ScheduleScreen(nav) }
            composable(Routes.MEDICINES) { MedicinesScreen(nav) }
            composable(Routes.FAMILY) { FamilyScreen(nav) }
            composable(Routes.PROFILE) { ProfileScreen(nav) }

            composable(
                "medicine/edit?id={id}&memberId={memberId}",
                arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" }, navArgument("memberId") { type = NavType.StringType; defaultValue = "" }),
            ) { AddEditMedicineScreen(nav) }
            composable("medicine/{id}") { MedicineDetailScreen(nav) }
            composable("dose/{id}") { DoseDetailScreen(nav) }
            composable("history?memberId={memberId}", arguments = listOf(navArgument("memberId") { type = NavType.StringType; defaultValue = "" })) { HistoryScreen(nav) }
            composable(Routes.INVENTORY) { InventoryScreen(nav) }
            composable("refill/{medicineId}") { RefillScreen(nav) }
            composable(Routes.FAMILY_ADD) { AddFamilyMemberScreen(nav) }
            composable("family/edit/{id}") { AddFamilyMemberScreen(nav) }
            composable("family/member/{id}") { FamilyMemberScreen(nav) }
            composable("family/invite?memberId={memberId}", arguments = listOf(navArgument("memberId") { type = NavType.StringType; defaultValue = "" })) { InviteScreen(nav) }
            composable(Routes.NOTIFICATIONS) { NotificationsScreen(nav) }
            composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(nav) }
            composable(Routes.PREMIUM) { PremiumScreen(nav) }
            composable("legal/{doc}") { LegalScreen(nav) }
            composable(Routes.HEALTH_LOGS) { HealthLogsScreen(nav) }
            composable(Routes.DIARY) { DiaryScreen(nav) }
            composable(Routes.APPOINTMENTS) { AppointmentsScreen(nav) }
            composable("appointment/edit?id={id}", arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" })) { AppointmentEditScreen(nav) }
        }
    }
}

private fun dp_() = androidx.compose.ui.unit.Dp(0f)
