package com.gopinath.medreminder.reminder

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DosageUnit
import com.gopinath.medreminder.data.db.FoodInstruction
import com.gopinath.medreminder.data.db.MedicineType
import com.gopinath.medreminder.data.prefs.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class DoseNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val nm = app.getSystemService(NotificationManager::class.java)
    private val notifier = AndroidDoseNotifier(app)
    private val at = LocalDate.of(2026, 3, 2).atTime(8, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val item = DoseItem(
        DoseRecordEntity("s1@2026-03-02T08:00", "m1", "s1", "self", at, "2026-03-02T08:00", 1.0, updatedAt = 0),
        "Paracetamol", "500 mg", DosageUnit.TABLET, MedicineType.TABLET, null, null, "Asha", 0, FoodInstruction.AFTER_FOOD, null, true,
    )

    @Before fun grant() { shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS) }

    private fun posted(): Notification = shadowOf(nm).allNotifications.single()

    @Test fun `dose notification is high priority with Taken and two snooze actions`() {
        notifier.showDose(item, AppSettings(hideNamesOnLockScreen = false), late = false)
        val n = posted()
        assertEquals("MEDICINE TIME · Paracetamol 500 mg", n.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("1 tablet · Scheduled"))
        assertEquals(listOf("Taken", "Snooze 10 min", "Snooze 15 min"), n.actions.map { it.title.toString() })
        assertEquals(NotificationManager.IMPORTANCE_HIGH, nm.getNotificationChannel(n.channelId).importance)
        assertEquals(Notification.CATEGORY_REMINDER, n.category)
        assertNull(n.publicVersion)
    }

    @Test fun `medicine name is hidden on the lock screen when the privacy option is on`() {
        notifier.showDose(item, AppSettings(hideNamesOnLockScreen = true), late = false)
        val n = posted()
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        val pub = n.publicVersion
        assertNotNull(pub)
        assertEquals("Medicine time", pub!!.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(!pub.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("Paracetamol"))
    }

    @Test fun `showing the same dose twice replaces rather than duplicates, and cancel removes it`() {
        notifier.showDose(item, AppSettings(), late = false)
        notifier.showDose(item, AppSettings(), late = true)
        assertEquals(1, shadowOf(nm).allNotifications.size)
        notifier.cancelDose(item.dose.id)
        assertEquals(0, shadowOf(nm).allNotifications.size)
    }

    @Test fun `nothing is posted when notification permission is denied`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.showDose(item, AppSettings(), late = false)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }
}
