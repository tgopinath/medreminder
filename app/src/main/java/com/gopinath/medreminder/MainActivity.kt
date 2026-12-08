package com.gopinath.medreminder

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.gopinath.medreminder.ads.Ads
import com.gopinath.medreminder.billing.BillingManager
import com.gopinath.medreminder.core.designsystem.MedTheme
import com.gopinath.medreminder.data.prefs.AppSettings
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.navigation.AppRoot
import com.gopinath.medreminder.navigation.DeepLink
import com.gopinath.medreminder.reminder.ReminderEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var billing: BillingManager
    @Inject lateinit var engine: ReminderEngine

    private val deepLink = mutableStateOf<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        billing.refreshEntitlement()
        Ads.initWithConsent(this)
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings(onboardingDone = true))
            MedTheme(themeMode = s.themeMode) {
                AppRoot(deepLink = deepLink.value, onDeepLinkHandled = { deepLink.value = null })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in system settings while we were away.
        lifecycleScope.launch { engine.reconcile("resume") }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_DOSE_ID)?.let { deepLink.value = DeepLink.Dose(it); return }
        intent.getStringExtra(EXTRA_ROUTE)?.let { deepLink.value = DeepLink.Route(it) }
    }

    companion object {
        const val EXTRA_DOSE_ID = "open_dose_id"
        const val EXTRA_ROUTE = "open_route"
    }
}
