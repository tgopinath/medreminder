package com.gopinath.medreminder.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gopinath.medreminder.FakeAlarms
import com.gopinath.medreminder.FakeNotifier
import com.gopinath.medreminder.FakeTime
import com.gopinath.medreminder.core.designsystem.MedTheme
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.FamilyRepository
import com.gopinath.medreminder.data.repo.MedicineRepository
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.reminder.ReminderEngine
import com.gopinath.medreminder.sync.Analytics
import com.gopinath.medreminder.sync.FirebaseGateway
import com.gopinath.medreminder.ui.medicines.AddEditMedicineScreen
import com.gopinath.medreminder.ui.medicines.AddEditMedicineViewModel
import com.gopinath.medreminder.ui.onboarding.OnboardingScreen
import com.gopinath.medreminder.ui.onboarding.OnboardingViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(qualifiers = "w411dp-h891dp-xxhdpi")
class UiFlowTest {
    @get:Rule val compose = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** Waits for work that hops between background threads and the main looper (DataStore, Room transactions). */
    private fun waitFor(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!cond()) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            compose.waitForIdle()
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(20)
        }
    }

    @Test fun `onboarding walks through three slides to Get Started`() {
        var done = false
        compose.setContent { MedTheme { OnboardingScreen(onDone = { done = true }, vm = OnboardingViewModel(SettingsRepository(ctx))) } }
        compose.onNodeWithText("Never miss your medicine.").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Manage your family's medicines.").assertIsDisplayed()
        compose.onNodeWithText("Next").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Know when to refill.").assertIsDisplayed()
        compose.onNodeWithText("Get Started").performClick()
        waitFor("onboarding to finish") { done }
    }

    @Test fun `add medicine validates input, then saves medicine, schedule and doses`() {
        val db = Room.inMemoryDatabaseBuilder(ctx, MedDatabase::class.java).allowMainThreadQueries().build()
        val time = FakeTime.at(LocalDate.now().atTime(6, 0), java.time.ZoneId.systemDefault())
        val settings = SettingsRepository(ctx)
        val engine = ReminderEngine(db, time, settings, FakeAlarms(), FakeNotifier())
        val session = UserSession(db, time)
        runBlocking { db.familyDao().upsert(FamilyMemberEntity("self", "u1", "Asha", Relationship.SELF, createdAt = 0, updatedAt = 0)) }
        val vm = AddEditMedicineViewModel(
            SavedStateHandle(mapOf("id" to "", "memberId" to "")), MedicineRepository(db, time, settings, engine),
            FamilyRepository(db, time, session, settings, engine), settings, time, Analytics(ctx, FirebaseGateway(ctx)), ctx,
        )
        compose.setContent {
            MedTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "form") { composable("form") { AddEditMedicineScreen(nav, vm) } }
            }
        }
        waitFor("form to load") { vm.form.value.loaded }
        compose.onNodeWithText("Save Medicine").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Enter the medicine name.").assertIsDisplayed()
        assertTrue(runBlocking { db.medicineDao().getAllIncludingDeleted().isEmpty() })

        compose.onNodeWithText("Medicine name *").performTextInput("Amoxicillin")
        compose.onNodeWithText("Save Medicine").performClick()
        waitFor("medicine to save (banner=${vm.form.value.banner})") { vm.form.value.saved }
        val saved = runBlocking { db.medicineDao().getAllIncludingDeleted() }
        assertEquals(listOf("Amoxicillin"), saved.map { it.medicineName })
        val doses = runBlocking { db.doseDao().allOpen() }
        assertEquals("once daily at 08:00 for today + 14 days", 15, doses.size)
        db.close()
    }
}
