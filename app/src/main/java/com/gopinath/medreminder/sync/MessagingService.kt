package com.gopinath.medreminder.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.gopinath.medreminder.data.db.NotificationType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.NotificationRepository
import com.gopinath.medreminder.reminder.AndroidDoseNotifier
import com.gopinath.medreminder.reminder.DoseNotifier
import com.gopinath.medreminder.reminder.Workers
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Family activity pushes (sent by the Cloud Function in /functions when a caregiver records a dose).
 * Payloads carry no medicine names; the app pulls details through authenticated sync.
 */
@AndroidEntryPoint
class MessagingService : FirebaseMessagingService() {
    @Inject lateinit var sync: SyncManager
    @Inject lateinit var notifications: NotificationRepository
    @Inject lateinit var notifier: DoseNotifier
    @Inject lateinit var settings: SettingsRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        scope.launch { runCatching { sync.registerFcmToken(token) } }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.data["title"] ?: message.notification?.title ?: "Family activity"
        val body = message.data["body"] ?: message.notification?.body ?: "There's an update in your family."
        scope.launch {
            notifications.log(NotificationType.FAMILY_ACTIVITY, title, body, key = message.messageId)
            notifier.showAlert("family-${message.messageId}", AndroidDoseNotifier.CH_FAMILY, title, body, settings.current())
            Workers.syncNow(applicationContext)
        }
    }
}
