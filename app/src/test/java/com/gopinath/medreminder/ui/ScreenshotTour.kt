package com.gopinath.medreminder.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gopinath.medreminder.FakeAlarms
import com.gopinath.medreminder.FakeNotifier
import com.gopinath.medreminder.FakeTime
import com.gopinath.medreminder.core.designsystem.MedTheme
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.prefs.ThemeMode
import com.gopinath.medreminder.data.repo.DataExporter
import com.gopinath.medreminder.data.repo.DoseRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.InventoryRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.data.repo.NotificationRepository
import com.gopinath.medreminder.data.repo.SampleData
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.reminder.DoseActions
import com.gopinath.medreminder.reminder.ReminderEngine
import com.gopinath.medreminder.sync.Analytics
import com.gopinath.medreminder.sync.AuthRepository
import com.gopinath.medreminder.sync.FirebaseGateway
import com.gopinath.medreminder.sync.SyncManager
import com.gopinath.medreminder.ui.auth.AuthScreen
import com.gopinath.medreminder.ui.auth.AuthViewModel
import com.gopinath.medreminder.ui.family.FamilyMemberScreen
import com.gopinath.medreminder.ui.family.FamilyMemberViewModel
import com.gopinath.medreminder.ui.family.FamilyScreen
import com.gopinath.medreminder.ui.family.FamilyViewModel
import com.gopinath.medreminder.ui.family.InviteScreen
import com.gopinath.medreminder.ui.family.InviteViewModel
import com.gopinath.medreminder.ui.history.DoseDetailScreen
import com.gopinath.medreminder.ui.history.DoseDetailViewModel
import com.gopinath.medreminder.ui.history.HistoryScreen
import com.gopinath.medreminder.ui.history.HistoryViewModel
import com.gopinath.medreminder.ui.home.HomeScreen
import com.gopinath.medreminder.ui.home.HomeViewModel
import com.gopinath.medreminder.ui.inventory.InventoryScreen
import com.gopinath.medreminder.ui.inventory.InventoryViewModel
import com.gopinath.medreminder.ui.inventory.RefillScreen
import com.gopinath.medreminder.ui.inventory.RefillViewModel
import com.gopinath.medreminder.ui.medicines.AddEditMedicineScreen
import com.gopinath.medreminder.ui.medicines.AddEditMedicineViewModel
import com.gopinath.medreminder.ui.medicines.MedicineDetailScreen
import com.gopinath.medreminder.ui.medicines.MedicineDetailViewModel
import com.gopinath.medreminder.ui.medicines.MedicinesScreen
import com.gopinath.medreminder.ui.medicines.MedicinesViewModel
import com.gopinath.medreminder.ui.notifications.NotificationsScreen
import com.gopinath.medreminder.ui.notifications.NotificationsViewModel
import com.gopinath.medreminder.ui.onboarding.OnboardingScreen
import com.gopinath.medreminder.ui.onboarding.OnboardingViewModel
import com.gopinath.medreminder.ui.profile.DiagnosticsScreen
import com.gopinath.medreminder.ui.profile.DiagnosticsViewModel
import com.gopinath.medreminder.ui.profile.ProfileScreen
import com.gopinath.medreminder.ui.profile.ProfileViewModel
import com.gopinath.medreminder.ui.schedule.CalView
import com.gopinath.medreminder.ui.schedule.ScheduleScreen
import com.gopinath.medreminder.ui.schedule.ScheduleViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Renders every screen with the debug sample data and saves PNGs to app/build/screenshots, so the
 * UI can be reviewed without a device. Run: ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTour*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTour {
    @get:Rule val compose = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }

    private fun idle(times: Int = 25) = repeat(times) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(100)
        Thread.sleep(15)
    }

    @Test fun tour() {
        val db = Room.inMemoryDatabaseBuilder(ctx, MedDatabase::class.java).allowMainThreadQueries().build()
        val time = FakeTime.at(LocalDate.now().atTime(10, 30), java.time.ZoneId.systemDefault())
        val settings = SettingsRepository(ctx)
        val alarms = FakeAlarms(); val notifier = FakeNotifier()
        val engine = ReminderEngine(db, time, settings, alarms, notifier)
        val session = UserSession(db, time)
        val firebase = FirebaseGateway(ctx)
        runBlocking {
            settings.setPremiumDebugOverride(true)
            session.createLocal("Asha Kumar", null, "u1")
            SampleData(db, time, session).seed()
            engine.reconcile("tour")
        }
        val meds = MedicineRepository(db, time, settings, engine)
        val family = FamilyRepository(db, time, session, settings, engine)
        val doses = DoseRepository(db, time)
        val inventory = InventoryRepository(db, time)
        val notifications = NotificationRepository(db, time, session)
        val actions = DoseActions(db, time, engine, alarms)
        val sync = SyncManager(firebase, db, settings, session, time, engine)
        val exporter = DataExporter(ctx, db, time)
        val auth = AuthRepository(firebase, session, settings)
        val doseId = runBlocking { db.doseDao().between(0, Long.MAX_VALUE).first { it.medicineId == "demo-med-0" && it.status.name == "TAKEN" }.id }
        val nextDose = runBlocking { db.doseDao().allOpen().minBy { it.scheduledAt } }
        runBlocking {
            notifications.log(com.gopinath.medreminder.data.db.NotificationType.REFILL_ALERT, "Time to refill Amlodipine", "About 6 left — roughly 6 days at your current schedule (estimate).", "demo-mother", "demo-med-3")
            notifications.log(com.gopinath.medreminder.data.db.NotificationType.MEDICINE_REMINDER, "Medicine time: Vitamin D3", "1 tablet for Asha Kumar at 9:00 AM")
        }

        var current by androidx.compose.runtime.mutableStateOf<@Composable (NavHostController) -> Unit>({})
        var dark by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            MedTheme(if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "s") { composable("s") { current(nav) } }
            }
        }

        fun shot(name: String, isDark: Boolean = false, content: @Composable (NavHostController) -> Unit) {
            dark = isDark
            current = {}
            compose.waitForIdle()
            current = content
            compose.waitForIdle()
            idle()
            val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        shot("01-onboarding") { OnboardingScreen({}, OnboardingViewModel(settings)) }
        shot("02-auth") { AuthScreen({}, {}, AuthViewModel(auth)) }
        shot("03-home") { HomeScreen(it, HomeViewModel(doses, meds, family, notifications, settings, session, time, actions, alarms, session)) }
        shot("03b-home-dark", isDark = true) { HomeScreen(it, HomeViewModel(doses, meds, family, notifications, settings, session, time, actions, alarms, session)) }
        shot("04-schedule-day") { ScheduleScreen(it, ScheduleViewModel(doses, meds, family, settings, time)) }
        shot("05-schedule-month") { ScheduleScreen(it, ScheduleViewModel(doses, meds, family, settings, time).also { vm -> vm.set { copy(view = CalView.MONTH) } }) }
        shot("06-medicines") { MedicinesScreen(it, MedicinesViewModel(meds, family, settings, time)) }
        shot("07-add-medicine") { AddEditMedicineScreen(it, AddEditMedicineViewModel(SavedStateHandle(mapOf("id" to "", "memberId" to "")), meds, family, settings, time, Analytics(ctx, firebase))) }
        shot("08-medicine-detail") { MedicineDetailScreen(it, MedicineDetailViewModel(SavedStateHandle(mapOf("id" to "demo-med-0")), meds, settings, time)) }
        shot("09-dose-detail") { DoseDetailScreen(it, DoseDetailViewModel(SavedStateHandle(mapOf("id" to android.net.Uri.encode(nextDose.id))), doses, settings, actions, session, time, db)) }
        shot("10-history") { HistoryScreen(it, HistoryViewModel(SavedStateHandle(mapOf("memberId" to "")), doses, meds, family, settings, time, exporter)) }
        shot("11-inventory") { InventoryScreen(it, InventoryViewModel(meds, settings, time)) }
        shot("12-refill") { RefillScreen(it, RefillViewModel(SavedStateHandle(mapOf("medicineId" to "demo-med-0")), meds, inventory, settings, time)) }
        shot("13-family") { FamilyScreen(it, FamilyViewModel(family, doses, meds, settings, time)) }
        shot("14-family-member") { FamilyMemberScreen(it, FamilyMemberViewModel(SavedStateHandle(mapOf("id" to "demo-mother")), family, doses, meds, settings, time, actions, session)) }
        shot("15-invite") { InviteScreen(it, InviteViewModel(SavedStateHandle(mapOf("memberId" to "demo-mother")), family, sync, firebase, settings)) }
        shot("16-notifications") { NotificationsScreen(it, NotificationsViewModel(notifications, settings)) }
        shot("17-profile") { ProfileScreen(it, ProfileViewModel(ctx, settings, session, auth, sync, exporter, db, firebase, engine, alarms)) }
        shot("18-diagnostics") { DiagnosticsScreen(it, DiagnosticsViewModel(settings, alarms, notifier, engine)) }
        shot("19-dose-taken-detail") { DoseDetailScreen(it, DoseDetailViewModel(SavedStateHandle(mapOf("id" to android.net.Uri.encode(doseId))), doses, settings, actions, session, time, db)) }
        db.close()
    }
}
