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
import com.gopinath.medreminder.domain.Meal
import com.gopinath.medreminder.domain.MealTimes
import java.time.LocalTime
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
    /** Ring like an alarm clock: full-screen, looping sound, until Taken / Snooze / Dismiss (up to 2 minutes). */
    val alarmStyle: Boolean = false,
    val breakfastTime: String = "08:00",
    val lunchTime: String = "13:00",
    val dinnerTime: String = "20:00",
    val mealBeforeMinutes: Int = 30,
    val mealAfterMinutes: Int = 30,
    /** Today's logged meals: "<epochDay>;BREAKFAST=<millis>;LUNCH=<millis>". Older days are ignored. */
    val mealLog: String = "",
) {
    val isPremium: Boolean get() = premiumEntitled || premiumDebugOverride

    val meals: MealTimes
        get() = MealTimes(
            breakfast = parseTime(breakfastTime, LocalTime.of(8, 0)),
            lunch = parseTime(lunchTime, LocalTime.of(13, 0)),
            dinner = parseTime(dinnerTime, LocalTime.of(20, 0)),
            beforeMinutes = mealBeforeMinutes.coerceIn(0, 120),
            afterMinutes = mealAfterMinutes.coerceIn(0, 120),
        )

    /** When each meal was logged on [epochDay], if it was. */
    fun mealsLoggedOn(epochDay: Long): Map<Meal, Long> {
        val parts = mealLog.split(';')
        if (parts.firstOrNull()?.toLongOrNull() != epochDay) return emptyMap()
        return parts.drop(1).mapNotNull { p ->
            val (k, v) = p.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            val meal = Meal.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
            v.toLongOrNull()?.let { meal to it }
        }.toMap()
    }

    private fun parseTime(s: String, fallback: LocalTime) = runCatching { LocalTime.parse(s) }.getOrDefault(fallback)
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
        val alarmStyle = booleanPreferencesKey("alarm_style")
        val breakfast = stringPreferencesKey("meal_breakfast")
        val lunch = stringPreferencesKey("meal_lunch")
        val dinner = stringPreferencesKey("meal_dinner")
        val mealBefore = intPreferencesKey("meal_before_minutes")
        val mealAfter = intPreferencesKey("meal_after_minutes")
        val mealLog = stringPreferencesKey("meal_log")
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
            alarmStyle = p[K.alarmStyle] ?: false,
            breakfastTime = p[K.breakfast] ?: "08:00",
            lunchTime = p[K.lunch] ?: "13:00",
            dinnerTime = p[K.dinner] ?: "20:00",
            mealBeforeMinutes = p[K.mealBefore] ?: 30,
            mealAfterMinutes = p[K.mealAfter] ?: 30,
            mealLog = p[K.mealLog] ?: "",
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
    suspend fun setAlarmStyle(v: Boolean) = context.dataStore.edit { it[K.alarmStyle] = v }
    suspend fun setMealTime(meal: Meal, hhmm: String) = context.dataStore.edit {
        it[when (meal) { Meal.BREAKFAST -> K.breakfast; Meal.LUNCH -> K.lunch; Meal.DINNER -> K.dinner }] = hhmm
    }
    suspend fun setMealOffsets(before: Int, after: Int) = context.dataStore.edit { it[K.mealBefore] = before; it[K.mealAfter] = after }
    suspend fun logMeal(epochDay: Long, meal: Meal, at: Long) = context.dataStore.edit { p ->
        val current = AppSettings(mealLog = p[K.mealLog] ?: "").mealsLoggedOn(epochDay) + (meal to at)
        p[K.mealLog] = (listOf(epochDay.toString()) + current.map { (m, t) -> "${m.name}=$t" }).joinToString(";")
    }
    suspend fun clearAll() = context.dataStore.edit { it.clear() }
}
