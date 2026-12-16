package com.gopinath.medreminder.wearprotocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Phone -> watch: today's doses, published as one Data Layer item at [TODAY_PATH].
 * Watch -> phone: a message at [ACTION_PATH] asking the phone to record Taken, Skip or Snooze.
 * The phone stays the only place doses are changed, so stock, history and alarms stay correct.
 */
object WearProtocol {
    const val TODAY_PATH = "/medreminder/today"
    const val TODAY_KEY = "json"
    const val ACTION_PATH = "/medreminder/action"
    const val SNOOZE_MINUTES = 10

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(today: WatchToday): String = json.encodeToString(WatchToday.serializer(), today)
    fun decodeToday(text: String): WatchToday? = runCatching { json.decodeFromString(WatchToday.serializer(), text) }.getOrNull()

    fun encode(action: WatchAction): ByteArray = json.encodeToString(WatchAction.serializer(), action).toByteArray(Charsets.UTF_8)
    fun decodeAction(bytes: ByteArray): WatchAction? = runCatching { json.decodeFromString(WatchAction.serializer(), String(bytes, Charsets.UTF_8)) }
        .getOrNull()?.takeIf { it.doseId.isNotBlank() && it.doseId.length <= 200 }
}

@Serializable
enum class WatchStatus { PENDING, SNOOZED, TAKEN, SKIPPED, MISSED;
    val isOpen get() = this == PENDING || this == SNOOZED
}

@Serializable
data class WatchDose(
    val id: String,
    /** Scheduled time as shown on the phone, e.g. "08:00" or "8:00 AM". */
    val time: String,
    val scheduledAt: Long,
    val medicine: String,
    /** Dose and instructions, e.g. "1 tablet · after food". */
    val detail: String,
    /** Whose dose, when the phone has more than one family profile. */
    val member: String? = null,
    val status: WatchStatus,
)

@Serializable
data class WatchToday(val date: String, val doses: List<WatchDose>, val generatedAt: Long) {
    val next get() = doses.firstOrNull { it.status.isOpen }
    val takenCount get() = doses.count { it.status == WatchStatus.TAKEN }
}

@Serializable
enum class WatchActionType { TAKEN, SKIP, SNOOZE }

@Serializable
data class WatchAction(val doseId: String, val type: WatchActionType)
