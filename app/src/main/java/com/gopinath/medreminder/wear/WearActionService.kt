package com.gopinath.medreminder.wear

import com.gopinath.medreminder.data.repo.UserSession
import com.gopinath.medreminder.wearprotocol.WearProtocol
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Receives Taken / Skip / Snooze from the watch app. Only paired devices signed like this app can send these. */
@AndroidEntryPoint
class WearActionService : WearableListenerService() {
    @Inject lateinit var bridge: WearBridge
    @Inject lateinit var session: UserSession

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearProtocol.ACTION_PATH) return
        val action = WearProtocol.decodeAction(event.data) ?: return
        // Called on a background thread; the change is a quick database transaction.
        runBlocking { withTimeoutOrNull(10_000) { bridge.handle(action, session.actorName()) } }
    }
}
