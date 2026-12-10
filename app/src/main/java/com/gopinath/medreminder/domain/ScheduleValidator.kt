package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.ScheduleType

data class ScheduleDraft(
    val type: ScheduleType,
    val times: List<String>,
    val days: Set<Int>,
    val intervalHours: Int?,
    val intervalDays: Int?,
    val dosage: Double?,
    val startDate: Long,
    val endDate: Long?,
)

object ScheduleValidator {
    /** Returns a user-facing error, or null when the schedule is valid. */
    fun validate(d: ScheduleDraft): String? {
        if (d.type == ScheduleType.AROUND_MEALS) {
            if (d.dosage == null || d.dosage <= 0.0) return "Enter a dose amount greater than zero."
            if (d.endDate != null && d.endDate < d.startDate) return "End date can't be before the start date."
            val anchors = MealAnchor.parseAll(d.times.joinToString(","))
            if (anchors.isEmpty()) return "Pick at least one meal."
            if (anchors.size != d.times.size) return "Each meal can be picked only once."
            return null
        }
        val parsed = ScheduleGenerator.parseTimes(d.times.joinToString(","))
        if (parsed.isEmpty()) return "Add at least one reminder time."
        if (parsed.size != d.times.size) return "Each reminder time must be unique."
        if (d.dosage == null || d.dosage <= 0.0) return "Enter a dose amount greater than zero."
        if (d.endDate != null && d.endDate < d.startDate) return "End date can't be before the start date."
        return when (d.type) {
            ScheduleType.SPECIFIC_DAYS -> if (d.days.isEmpty()) "Pick at least one day of the week." else null
            ScheduleType.EVERY_X_HOURS -> if (d.intervalHours == null || d.intervalHours !in 1..72) "Interval must be between 1 and 72 hours." else null
            ScheduleType.EVERY_X_DAYS -> if (d.intervalDays == null || d.intervalDays !in 1..365) "Interval must be between 1 and 365 days." else null
            ScheduleType.TWICE_DAILY -> if (parsed.size != 2) "Twice daily needs exactly 2 times." else null
            ScheduleType.THREE_TIMES_DAILY -> if (parsed.size != 3) "Three times daily needs exactly 3 times." else null
            ScheduleType.FOUR_TIMES_DAILY -> if (parsed.size != 4) "Four times daily needs exactly 4 times." else null
            ScheduleType.ONCE_DAILY, ScheduleType.ONE_TIME -> if (parsed.size != 1) "${d.type.label} needs exactly 1 time." else null
            ScheduleType.AROUND_MEALS -> null
            ScheduleType.CUSTOM_TIMES -> if (parsed.size > 12) "Up to 12 reminder times per schedule." else null
        }
    }
}
