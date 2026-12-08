package com.gopinath.medreminder.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }
enum class AuthMode { NONE, GUEST, ACCOUNT }

data class AppSettings(
    val onboardingDone: Boolean = false,
    val authMode: AuthMode = AuthMode.NONE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val use24h: Boolean = false,
    val snoozeMinutes: Int = 10,
    val missedDelayMinutes: Int = 60,
    val refillAlertDays: Int = 7,
    val upcomingLeadMinutes: Int = 0,
    val notificationSound: Boolean = true,
    val vibration: Boolean = true,
    val hideNamesOnLockScreen: Boolean = true,
    val analyticsEnabled: Boolean = false,
    val crashReportsEnabled: Boolean = true,
    val premiumEntitled: Boolean = false,
    val premiumDebugOverride: Boolean = false,
    val familySharingEnabled: Boolean = false,
    val lastSyncAt: Long = 0,
    val lastSyncError: String? = null,
    val sampleDataSeeded: Boolean = false,
) {
    val isPremium: Boolean get() = premiumEntitled || premiumDebugOverride
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val onboarding = booleanPreferencesKey("onboarding_done")
        val auth = stringPreferencesKey("auth_mode")
        val theme = stringPreferencesKey("theme_mode")
        val use24h = booleanPreferencesKey("use_24h")
        val snooze = intPreferencesKey("snooze_minutes")
        val missedDelay = intPreferencesKey("missed_delay_minutes")
        val refillDays = intPreferencesKey("refill_alert_days")
        val upcomingLead = intPreferencesKey("upcoming_lead_minutes")
        val sound = booleanPreferencesKey("notification_sound")
        val vibration = booleanPreferencesKey("vibration")
        val hideNames = booleanPreferencesKey("hide_names_lockscreen")
        val analytics = booleanPreferencesKey("analytics_enabled")
        val crash = booleanPreferencesKey("crash_reports_enabled")
        val premium = booleanPreferencesKey("premium_entitled")
        val premiumDebug = booleanPreferencesKey("premium_debug_override")
        val familySharing = booleanPreferencesKey("family_sharing_enabled")
        val lastSync = longPreferencesKey("last_sync_at")
        val lastSyncError = stringPreferencesKey("last_sync_error")
        val seeded = booleanPreferencesKey("sample_seeded")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            onboardingDone = p[K.onboarding] ?: false,
            authMode = p[K.auth]?.let { runCatching { AuthMode.valueOf(it) }.getOrNull() } ?: AuthMode.NONE,
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            use24h = p[K.use24h] ?: false,
            snoozeMinutes = p[K.snooze] ?: 10,
            missedDelayMinutes = p[K.missedDelay] ?: 60,
            refillAlertDays = p[K.refillDays] ?: 7,
            upcomingLeadMinutes = p[K.upcomingLead] ?: 0,
            notificationSound = p[K.sound] ?: true,
            vibration = p[K.vibration] ?: true,
            hideNamesOnLockScreen = p[K.hideNames] ?: true,
            analyticsEnabled = p[K.analytics] ?: false,
            crashReportsEnabled = p[K.crash] ?: true,
            premiumEntitled = p[K.premium] ?: false,
            premiumDebugOverride = p[K.premiumDebug] ?: false,
            familySharingEnabled = p[K.familySharing] ?: false,
            lastSyncAt = p[K.lastSync] ?: 0,
            lastSyncError = p[K.lastSyncError],
            sampleDataSeeded = p[K.seeded] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setOnboardingDone(v: Boolean) = context.dataStore.edit { it[K.onboarding] = v }
    suspend fun setAuthMode(v: AuthMode) = context.dataStore.edit { it[K.auth] = v.name }
    suspend fun setThemeMode(v: ThemeMode) = context.dataStore.edit { it[K.theme] = v.name }
    suspend fun setUse24h(v: Boolean) = context.dataStore.edit { it[K.use24h] = v }
    suspend fun setSnoozeMinutes(v: Int) = context.dataStore.edit { it[K.snooze] = v }
    suspend fun setMissedDelayMinutes(v: Int) = context.dataStore.edit { it[K.missedDelay] = v }
    suspend fun setRefillAlertDays(v: Int) = context.dataStore.edit { it[K.refillDays] = v }
    suspend fun setUpcomingLeadMinutes(v: Int) = context.dataStore.edit { it[K.upcomingLead] = v }
    suspend fun setNotificationSound(v: Boolean) = context.dataStore.edit { it[K.sound] = v }
    suspend fun setVibration(v: Boolean) = context.dataStore.edit { it[K.vibration] = v }
    suspend fun setHideNames(v: Boolean) = context.dataStore.edit { it[K.hideNames] = v }
    suspend fun setAnalytics(v: Boolean) = context.dataStore.edit { it[K.analytics] = v }
    suspend fun setCrashReports(v: Boolean) = context.dataStore.edit { it[K.crash] = v }
    suspend fun setPremiumEntitled(v: Boolean) = context.dataStore.edit { it[K.premium] = v }
    suspend fun setPremiumDebugOverride(v: Boolean) = context.dataStore.edit { it[K.premiumDebug] = v }
    suspend fun setFamilySharing(v: Boolean) = context.dataStore.edit { it[K.familySharing] = v }
    suspend fun setSampleSeeded(v: Boolean) = context.dataStore.edit { it[K.seeded] = v }
    suspend fun setSyncResult(at: Long, error: String?) = context.dataStore.edit {
        if (error == null) { it[K.lastSync] = at; it.remove(K.lastSyncError) } else it[K.lastSyncError] = error
    }
    suspend fun clearAll() = context.dataStore.edit { it.clear() }
}
