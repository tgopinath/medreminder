package com.gopinath.medreminder.domain

import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.ScheduleType

/** Short, plain description of when a medicine is taken. Shared by the app and the doctor report. */
object ScheduleText {
    fun describe(medicine: MedicineEntity, schedules: List<MedicineScheduleEntity>, use24h: Boolean): String {
        if (medicine.asNeeded) return asNeeded(medicine)
        val active = schedules.filter { it.isActive }
        if (active.isEmpty()) return "No schedule"
        return active.joinToString(" + ") { s ->
            val times = ScheduleGenerator.parseTimes(s.reminderTimes).joinToString(", ") { Fmt.time(it, use24h) }
            when (s.scheduleType) {
                ScheduleType.EVERY_X_HOURS -> "Every ${s.intervalHours}h from $times"
                ScheduleType.EVERY_X_DAYS -> "Every ${s.intervalDays} days · $times"
                ScheduleType.SPECIFIC_DAYS -> ScheduleGenerator.parseDays(s.selectedDays).sorted().joinToString("/") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) } + " · $times"
                ScheduleType.AROUND_MEALS -> MealAnchor.parseAll(s.reminderTimes).joinToString(", ") { it.label }.replaceFirstChar(Char::uppercase)
                ScheduleType.ONE_TIME -> "Once on ${Fmt.date(s.startDate)} · $times"
                else -> "${s.scheduleType.label} · $times"
            }
        }
    }

    /** "As needed · at least 4 h apart · up to 3 in 24 h". */
    fun asNeeded(m: MedicineEntity): String = listOfNotNull(
        "As needed",
        m.prnMinGapMinutes?.takeIf { it > 0 }?.let { "at least ${gap(it)} apart" },
        m.prnMaxPer24h?.takeIf { it > 0 }?.let { "up to $it in 24 h" },
    ).joinToString(" · ")

    fun gap(minutes: Int): String = when {
        minutes % 60 == 0 -> "${minutes / 60} h"
        minutes > 60 -> "${minutes / 60} h ${minutes % 60} min"
        else -> "$minutes min"
    }
}
