package com.gopinath.medreminder.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.gopinath.medreminder.MainActivity
import com.gopinath.medreminder.R
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.VoiceNotes
import com.gopinath.medreminder.ui.alarm.AlarmActivity
import com.gopinath.medreminder.data.db.DoseItem
import com.gopinath.medreminder.data.prefs.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface DoseNotifier {
    fun showDose(item: DoseItem, settings: AppSettings, late: Boolean)
    fun showUpcoming(item: DoseItem, settings: AppSettings)
    fun showMissed(items: List<DoseItem>, settings: AppSettings)
    fun showAlert(key: String, channel: String, title: String, body: String, settings: AppSettings)
    fun cancelDose(doseId: String)
    fun notificationsAllowed(): Boolean
}

@Singleton
class AndroidDoseNotifier @Inject constructor(@ApplicationContext private val context: Context) : DoseNotifier {
    private val nm = NotificationManagerCompat.from(context)

    override fun notificationsAllowed(): Boolean {
        val granted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && nm.areNotificationsEnabled()
    }

    /** Creates channels. Sound/vibration can't change on an existing channel, so each combination gets its own id. */
    fun ensureChannels(settings: AppSettings) {
        val sys = context.getSystemService(NotificationManager::class.java)
        sys.createNotificationChannelGroup(NotificationChannelGroup(GROUP, "MedReminder"))
        val doseId = doseChannelId(settings)
        sys.notificationChannels.filter { it.id.startsWith("dose_reminders") && it.id != doseId }.forEach { sys.deleteNotificationChannel(it.id) }
        val dose = NotificationChannel(doseId, "Medicine reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Dose-time reminders with Taken and Snooze actions"
            group = GROUP
            enableVibration(settings.vibration)
            if (settings.vibration) vibrationPattern = longArrayOf(0, 400, 200, 400)
            if (settings.notificationSound) {
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            } else setSound(null, null)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }
        val channels = listOf(
            dose,
            NotificationChannel(CH_ALARM, "Alarm-style reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                group = GROUP
                description = "Full-screen dose alarms and family voice reminders. The app plays the sound itself."
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            },
            NotificationChannel(CH_UPCOMING, "Upcoming doses", NotificationManager.IMPORTANCE_DEFAULT).apply { group = GROUP; description = "Heads-up before a dose is due" },
            NotificationChannel(CH_MISSED, "Missed doses", NotificationManager.IMPORTANCE_DEFAULT).apply { group = GROUP },
            NotificationChannel(CH_STOCK, "Stock, refill & expiry", NotificationManager.IMPORTANCE_DEFAULT).apply { group = GROUP },
            NotificationChannel(CH_FAMILY, "Family activity", NotificationManager.IMPORTANCE_LOW).apply { group = GROUP },
            NotificationChannel(CH_APPOINTMENTS, "Doctor appointments", NotificationManager.IMPORTANCE_HIGH).apply { group = GROUP; description = "Reminders before a doctor appointment" },
        )
        sys.createNotificationChannels(channels)
    }

    /** Ring (alarm style or a family voice clip) only for on-time doses, never for a backlog shown late. */
    fun shouldRing(item: DoseItem, settings: AppSettings, late: Boolean): Boolean =
        !late && (settings.alarmStyle || (settings.notificationSound && VoiceNotes.exists(context, item.dose.medicineId)))

    @SuppressLint("MissingPermission")
    override fun showDose(item: DoseItem, settings: AppSettings, late: Boolean) {
        if (!notificationsAllowed()) return
        ensureChannels(settings)
        if (shouldRing(item, settings, late) && AlarmRingService.start(context, item.dose.id)) return
        nm.notify(notificationId(item.dose.id), buildDose(item, settings, late, doseChannelId(settings), fullScreen = false))
    }

    /** The dose notification, shared by the plain reminder and the ringing alarm service. */
    fun buildDose(item: DoseItem, settings: AppSettings, late: Boolean, channelId: String, fullScreen: Boolean): Notification {
        val d = item.dose
        val doseText = Fmt.dose(d.dosageQuantity, item.dosageUnit)
        val timeText = Fmt.time(d.scheduledAt, settings.use24h)
        val title = item.medicineName + (item.strength?.let { " $it" } ?: "")
        val lines = buildList {
            add("$doseText · Scheduled $timeText")
            if (item.memberName.isNotBlank()) add("For ${item.memberName}")
            item.foodInstruction?.takeIf { it.name != "NONE" }?.let { add(it.label) }
            item.customInstruction?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF237C70.toInt())
            .setContentTitle(if (late) "MEDICINE TIME (late) · $title" else "MEDICINE TIME · $title")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(if (fullScreen) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (fullScreen) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOngoing(false)
            .setOnlyAlertOnce(false)
            .setWhen(d.scheduledAt)
            .setShowWhen(true)
            .setContentIntent(if (fullScreen) alarmScreenIntent(d.id) else openDoseIntent(d.id))
        val taken = action("Taken", d.id, DoseActionReceiver.ACTION_TAKEN)
        val snooze10 = action("Snooze 10 min", d.id, DoseActionReceiver.ACTION_SNOOZE_10)
        builder.addAction(taken).addAction(snooze10)
        if (fullScreen) builder.setFullScreenIntent(alarmScreenIntent(d.id), true)
            .addAction(action("Stop ringing", d.id, DoseActionReceiver.ACTION_SILENCE))
        else builder.addAction(action("Snooze 15 min", d.id, DoseActionReceiver.ACTION_SNOOZE_15))
        // Wear OS: the bridged copy gets Taken and Snooze as watch actions that work without opening the phone,
        // and dismissing it on one device dismisses it on the other.
        builder.extend(
            NotificationCompat.WearableExtender()
                .addAction(taken)
                .addAction(snooze10)
                .setHintContentIntentLaunchesActivity(true)
                .setDismissalId("dose-${d.id}"),
        )
        if (settings.hideNamesOnLockScreen) {
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            builder.setPublicVersion(
                NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Medicine time")
                    .setContentText("Unlock to see which medicine is due")
                    .build(),
            )
        } else builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        return builder.build()
    }

    @SuppressLint("MissingPermission")
    override fun showUpcoming(item: DoseItem, settings: AppSettings) {
        if (!notificationsAllowed()) return
        ensureChannels(settings)
        val title = if (settings.hideNamesOnLockScreen) "Upcoming dose" else "Upcoming: ${item.medicineName}"
        val n = NotificationCompat.Builder(context, CH_UPCOMING)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF237C70.toInt())
            .setContentTitle(title)
            .setContentText("${Fmt.dose(item.dose.dosageQuantity, item.dosageUnit)} due at ${Fmt.time(item.dose.scheduledAt, settings.use24h)}")
            .setVisibility(if (settings.hideNamesOnLockScreen) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openDoseIntent(item.dose.id))
            .setAutoCancel(true)
            .setTimeoutAfter(30 * 60_000L)
            .build()
        nm.notify(notificationId("upcoming-" + item.dose.id), n)
    }

    @SuppressLint("MissingPermission")
    override fun showMissed(items: List<DoseItem>, settings: AppSettings) {
        if (items.isEmpty() || !notificationsAllowed()) return
        ensureChannels(settings)
        val body = if (settings.hideNamesOnLockScreen && items.size > 1) "${items.size} doses were not marked as taken"
        else items.joinToString("\n") { "${it.medicineName} · ${Fmt.time(it.dose.scheduledAt, settings.use24h)} (${it.memberName})" }
        val n = NotificationCompat.Builder(context, CH_MISSED)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFD9534F.toInt())
            .setContentTitle(if (items.size == 1) "Missed dose" else "${items.size} missed doses")
            .setContentText(body.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openRouteIntent("history"))
            .setAutoCancel(true)
            .build()
        nm.notify(ID_MISSED, n)
    }

    @SuppressLint("MissingPermission")
    override fun showAlert(key: String, channel: String, title: String, body: String, settings: AppSettings) {
        if (!notificationsAllowed()) return
        ensureChannels(settings)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFE9A23B.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openRouteIntent(when (channel) { CH_FAMILY -> "family"; CH_APPOINTMENTS -> "appointments"; else -> "inventory" }))
            .setAutoCancel(true)
            .build()
        nm.notify(notificationId(key), n)
    }

    override fun cancelDose(doseId: String) {
        AlarmRingService.stopIfRinging(context, doseId)
        nm.cancel(notificationId(doseId))
        nm.cancel(notificationId("upcoming-$doseId"))
    }

    /** A notification button handled in the background (no screen opens), so it also works from a watch. */
    private fun action(title: String, doseId: String, action: String): NotificationCompat.Action =
        NotificationCompat.Action.Builder(R.drawable.ic_notification, title, actionIntent(doseId, action))
            .setShowsUserInterface(false)
            .build()

    private fun actionIntent(doseId: String, action: String): PendingIntent {
        val i = Intent(context, DoseActionReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("medreminder://action/${Uri.encode(doseId)}/$action")
            putExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID, doseId)
        }
        return PendingIntent.getBroadcast(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun alarmScreenIntent(doseId: String): PendingIntent {
        val i = Intent(context, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            data = Uri.parse("medreminder://alarm/${Uri.encode(doseId)}")
            putExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID, doseId)
        }
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun openDoseIntent(doseId: String): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("medreminder://open/dose/${Uri.encode(doseId)}")
            putExtra(MainActivity.EXTRA_DOSE_ID, doseId)
        }
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun openRouteIntent(route: String): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("medreminder://open/$route")
            putExtra(MainActivity.EXTRA_ROUTE, route)
        }
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val GROUP = "medreminder"
        const val CH_ALARM = "dose_alarm"
        const val CH_UPCOMING = "upcoming_doses"
        const val CH_MISSED = "missed_doses"
        const val CH_STOCK = "stock_alerts"
        const val CH_FAMILY = "family_activity"
        const val CH_APPOINTMENTS = "appointments"
        const val ID_MISSED = 2
        fun doseChannelId(s: AppSettings) = "dose_reminders_${if (s.notificationSound) "s" else "q"}${if (s.vibration) "v" else "n"}"
        fun notificationId(key: String) = key.hashCode().let { if (it == ID_MISSED) it + 1 else it }
    }
}
