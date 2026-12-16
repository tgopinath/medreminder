package com.gopinath.medreminder

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.data.repo.SampleData
import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.reminder.AndroidDoseNotifier
import com.gopinath.medreminder.reminder.ReminderEngine
import com.gopinath.medreminder.reminder.Workers
import com.gopinath.medreminder.sync.Analytics
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MedReminderApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var engine: ReminderEngine
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifier: AndroidDoseNotifier
    @Inject lateinit var session: UserSession
    @Inject lateinit var sampleData: SampleData
    @Inject lateinit var analytics: Analytics
    @Inject lateinit var wear: com.gopinath.medreminder.wear.WearBridge

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            val s = settings.current()
            notifier.ensureChannels(s)
            session.current()
            if (BuildConfig.DEBUG && !s.sampleDataSeeded) {
                runCatching { sampleData.seed() }
                settings.setSampleSeeded(true)
                settings.setPremiumDebugOverride(true)
            }
            engine.reconcile("app-start")
            Workers.ensurePeriodic(this@MedReminderApp)
        }
        // Today's doses on a paired Wear OS watch.
        wear.start(appScope)
        appScope.launch {
            settings.settings.map { Triple(it.notificationSound, it.vibration, it) }.distinctUntilChanged { a, b -> a.first == b.first && a.second == b.second }
                .collect { notifier.ensureChannels(it.third) }
        }
        appScope.launch {
            settings.settings.map { it.analyticsEnabled to it.crashReportsEnabled }.distinctUntilChanged().collect { (a, c) -> analytics.configure(a, c) }
        }
        appScope.launch {
            // Settings that change reminder timing take effect immediately.
            settings.settings.map { it.missedDelayMinutes to it.upcomingLeadMinutes }.distinctUntilChanged().drop(1).collect { engine.reconcile("settings") }
        }
    }
}
