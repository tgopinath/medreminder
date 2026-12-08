package com.gopinath.medreminder.sync

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.gopinath.medreminder.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Firebase is optional: without google-services.json every cloud call reports "not configured". */
@Singleton
class FirebaseGateway @Inject constructor(@ApplicationContext private val context: Context) {
    val isConfigured: Boolean
        get() = BuildConfig.FIREBASE_CONFIGURED && runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    fun auth(): FirebaseAuth? = if (isConfigured) FirebaseAuth.getInstance() else null
    fun firestore(): FirebaseFirestore? = if (isConfigured) FirebaseFirestore.getInstance() else null
    val uid: String? get() = auth()?.currentUser?.uid
    val email: String? get() = auth()?.currentUser?.email

    companion object {
        const val NOT_CONFIGURED = "Cloud features aren't set up in this build yet. You can keep using MedReminder on this device."
    }
}
