package com.gopinath.medreminder.ui.common

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.flow.Flow

fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/** Returns (granted, request) for the Android 13+ notification permission. */
@Composable
fun rememberNotificationPermission(onResult: (Boolean) -> Unit = {}): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    fun check() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(check()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; onResult(it) }
    return granted to { if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

/** Shows one-off messages from a ViewModel. */
@Composable
fun CollectMessages(messages: Flow<String>, snackbar: SnackbarHostState) {
    LaunchedEffect(messages) { messages.collect { snackbar.showSnackbar(it) } }
}
