package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.DoseRecordEntity

/** Where an as-needed dose stands against the limits the user copied from their prescription or label. */
data class PrnCheck(
    val takenLast24h: Int,
    val lastTakenAt: Long?,
    /** Earliest time both limits are met again, or null when a dose is within limits now. */
    val nextAllowedAt: Long?,
    val gapOk: Boolean,
    val maxOk: Boolean,
) {
    val withinLimits: Boolean get() = gapOk && maxOk
}

/**
 * As-needed (PRN) medicines have no schedule and no reminders. Each dose is a Taken dose row with
 * scheduleId [SCHEDULE_ID], logged when it's taken. The app only compares the log with the
 * user's own limits; it never suggests a dose.
 */
object PrnRules {
    const val SCHEDULE_ID = "prn"
    const val DAY_MS = 24 * 3_600_000L

    fun isPrn(dose: DoseRecordEntity) = dose.scheduleId == SCHEDULE_ID

    /** [takenAts] are the times earlier doses of this medicine were taken (any order). */
    fun check(takenAts: List<Long>, now: Long, minGapMinutes: Int?, maxPer24h: Int?): PrnCheck {
        val recent = takenAts.filter { it in (now - DAY_MS + 1)..now }.sorted()
        val last = takenAts.filter { it <= now }.maxOrNull()
        val gapUntil = if (minGapMinutes != null && minGapMinutes > 0 && last != null) last + minGapMinutes * 60_000L else null
        val gapOk = gapUntil == null || gapUntil <= now
        val maxOk = maxPer24h == null || maxPer24h <= 0 || recent.size < maxPer24h
        // The oldest dose that has to drop out of the 24-hour window before another is within the limit.
        val maxUntil = if (!maxOk) recent[recent.size - maxPer24h!!] + DAY_MS else null
        val next = listOfNotNull(gapUntil?.takeIf { !gapOk }, maxUntil).maxOrNull()
        return PrnCheck(recent.size, last, next, gapOk, maxOk)
    }
}
