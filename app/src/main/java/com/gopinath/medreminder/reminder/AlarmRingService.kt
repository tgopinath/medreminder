package com.gopinath.medreminder.reminder

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gopinath.medreminder.R
import com.gopinath.medreminder.core.util.VoiceNotes
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.prefs.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Rings for one dose, either as a full alarm (looping sound, vibration and a full-screen screen
 * over the lock screen, until Taken / Snooze / Stop or two minutes pass) or, when only a family
 * voice clip is set, by playing that clip twice. The dose notification stays behind afterwards so
 * the dose can still be recorded. A short foreground service keeps the sound alive while the
 * phone is locked; Android lets an exact alarm start it from the background.
 */
@AndroidEntryPoint
class AlarmRingService : Service() {
    @Inject lateinit var db: MedDatabase
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifier: AndroidDoseNotifier

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var doseId: String? = null
    private var plays = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SILENCE) { finish(keepNotification = true); return START_NOT_STICKY }
        val id = intent?.getStringExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID)
        if (id == null) { stopSelf(); return START_NOT_STICKY }
        // A new dose replaces whatever was ringing; the old dose keeps its notification.
        stopSound()
        doseId = id
        ringingDoseId = id
        // startForeground must happen promptly, so start with a placeholder and fill it in below.
        goForeground(id, placeholder())
        scope.launch {
            val item = withContext(Dispatchers.IO) { db.doseDao().getItem(id) }
            val s = withContext(Dispatchers.IO) { settings.current() }
            if (item == null || !item.dose.status.isOpen || doseId != id) { finish(keepNotification = false); return@launch }
            notifier.ensureChannels(s)
            val n = notifier.buildDose(item, s, late = false, channelId = AndroidDoseNotifier.CH_ALARM, fullScreen = s.alarmStyle)
            goForeground(id, n)
            val voice = VoiceNotes.file(this@AlarmRingService, item.dose.medicineId).takeIf { it.exists() && it.length() > 0 }
            play(voice?.absolutePath, loop = s.alarmStyle, alarmUsage = s.alarmStyle)
            if (s.vibration) vibrate(loop = s.alarmStyle)
            handler.postDelayed({ finish(keepNotification = true) }, if (s.alarmStyle) RING_MS else VOICE_ONLY_MS)
        }
        return START_NOT_STICKY
    }

    private fun goForeground(id: String, n: Notification) {
        val nid = AndroidDoseNotifier.notificationId(id)
        if (Build.VERSION.SDK_INT >= 34) startForeground(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        else startForeground(nid, n)
    }

    private fun placeholder(): Notification =
        NotificationCompat.Builder(this, AndroidDoseNotifier.CH_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Medicine time")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()

    /** Voice clip (looped with a pause) or the phone's alarm tone. */
    private fun play(voicePath: String?, loop: Boolean, alarmUsage: Boolean) {
        val attrs = AudioAttributes.Builder()
            .setUsage(if (alarmUsage) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(if (voicePath != null) AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = MediaPlayer()
        try {
            p.setAudioAttributes(attrs)
            if (voicePath != null) {
                p.setDataSource(voicePath)
                p.setOnCompletionListener {
                    plays++
                    // Voice clips repeat with a short gap: forever in alarm style, twice otherwise.
                    if (loop || plays < 2) handler.postDelayed({ runCatching { it.start() } }, GAP_MS)
                    else finish(keepNotification = true)
                }
            } else {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                p.setDataSource(this, uri)
                p.isLooping = loop
                if (!loop) p.setOnCompletionListener { finish(keepNotification = true) }
            }
            p.prepare()
            p.start()
            player = p
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't play alarm sound", e)
            p.release()
        }
    }

    private fun vibrate(loop: Boolean) {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        vibrator = v
        v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 1400), if (loop) 0 else -1))
    }

    private fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        vibrator?.cancel()
        vibrator = null
        plays = 0
    }

    private fun finish(keepNotification: Boolean) {
        stopSound()
        if (ringingDoseId == doseId) ringingDoseId = null
        // DETACH leaves the dose notification (with Taken / Snooze) in the shade after ringing stops.
        stopForeground(if (keepNotification) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) { finish(keepNotification = true) }

    override fun onDestroy() {
        stopSound()
        if (ringingDoseId == doseId) ringingDoseId = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AlarmRingService"
        const val RING_MS = 2 * 60_000L
        const val VOICE_ONLY_MS = 60_000L
        const val GAP_MS = 1_500L
        private const val ACTION_SILENCE = "com.gopinath.medreminder.SILENCE"

        /** The dose currently ringing, if any (read by the alarm screen and by Taken / Snooze). */
        @Volatile var ringingDoseId: String? = null
            private set

        /** Starts ringing. Returns false if Android refused, so the caller can fall back to a plain notification. */
        fun start(context: Context, doseId: String): Boolean = try {
            val i = Intent(context, AlarmRingService::class.java).putExtra(AndroidAlarmScheduler.EXTRA_DOSE_ID, doseId)
            ContextCompat.startForegroundService(context, i)
            true
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException when the alarm was inexact, or any other refusal.
            Log.w(TAG, "Couldn't start ringing for $doseId", e)
            false
        }

        /**
         * Stops the sound if [doseId] is the one ringing. With [keepNotification] the dose
         * notification stays so the dose can still be recorded ("Stop ringing", "Dismiss").
         */
        fun stopIfRinging(context: Context, doseId: String, keepNotification: Boolean = false) {
            if (ringingDoseId != doseId) return
            if (keepNotification) {
                runCatching { context.startService(Intent(context, AlarmRingService::class.java).setAction(ACTION_SILENCE)) }
                    .onFailure { context.stopService(Intent(context, AlarmRingService::class.java)) }
            } else {
                ringingDoseId = null
                context.stopService(Intent(context, AlarmRingService::class.java))
            }
        }
    }
}
