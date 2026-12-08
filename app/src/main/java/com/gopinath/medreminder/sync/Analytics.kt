package com.gopinath.medreminder.sync

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Privacy-conscious analytics: opt-in, no advertising id, and events never contain medicine
 * names, doses, notes or family details — only coarse feature usage.
 */
@Singleton
class Analytics @Inject constructor(@ApplicationContext private val context: Context, private val firebase: FirebaseGateway) {
    private var enabled = false

    fun configure(analyticsEnabled: Boolean, crashEnabled: Boolean) {
        enabled = analyticsEnabled
        if (!firebase.isConfigured) return
        FirebaseAnalytics.getInstance(context).apply {
            setAnalyticsCollectionEnabled(analyticsEnabled)
            setConsent(
                mapOf(
                    FirebaseAnalytics.ConsentType.ANALYTICS_STORAGE to if (analyticsEnabled) FirebaseAnalytics.ConsentStatus.GRANTED else FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_STORAGE to FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_USER_DATA to FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_PERSONALIZATION to FirebaseAnalytics.ConsentStatus.DENIED,
                ),
            )
        }
        FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = crashEnabled
    }

    fun event(name: String, vararg params: Pair<String, String>) {
        if (!enabled || !firebase.isConfigured) return
        FirebaseAnalytics.getInstance(context).logEvent(name, Bundle().apply { params.forEach { (k, v) -> putString(k, v) } })
    }
}
