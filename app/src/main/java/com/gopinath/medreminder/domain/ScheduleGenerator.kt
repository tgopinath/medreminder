package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.ScheduleType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** One concrete scheduled occurrence of a dose. */
data class Occurrence(val doseId: String, val scheduleId: String, val local: LocalDateTime, val instantMillis: Long, val quantity: Double)

/**
 * Expands a schedule into individual dose occurrences. Times are local wall-clock values, so an
 * 08:00 dose stays at 08:00 after a time-zone change; the dose id is derived from the local
 * date-time, which makes regeneration idempotent and prevents duplicate dose rows.
 */
object ScheduleGenerator {

    fun doseId(scheduleId: String, local: LocalDateTime): String = "$scheduleId@$local"

    fun parseTimes(csv: String): List<LocalTime> =
        csv.split(',').mapNotNull { s -> s.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() } }
            .distinct().sorted()

    /** Clock times for a meal-anchored schedule, using the household's meal times. */
    fun mealTimes(csv: String, meals: MealTimes): List<LocalTime> =
        MealAnchor.parseAll(csv).map(meals::timeFor).distinct().sorted()

    fun parseDays(csv: String): Set<DayOfWeek> =
        csv.split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf { d -> d in 1..7 }?.let(DayOfWeek::of) }.toSet()

    /**
     * Occurrences whose local date-time falls in [fromDate, toDateInclusive], also clipped to the
     * medicine's and the schedule's own start/end dates.
     */
    fun generate(
        medicine: MedicineEntity,
        schedule: MedicineScheduleEntity,
        fromDate: LocalDate,
        toDateInclusive: LocalDate,
        zone: ZoneId,
        meals: MealTimes = MealTimes.DEFAULT,
    ): List<Occurrence> {
        val start = maxOf(LocalDate.ofEpochDay(schedule.startDate), LocalDate.ofEpochDay(medicine.startDate))
        val endCandidates = listOfNotNull(schedule.endDate, medicine.endDate).map(LocalDate::ofEpochDay)
        val end = (endCandidates + toDateInclusive).min()
        val from = maxOf(start, fromDate)
        if (from.isAfter(end)) return emptyList()
        val times = (if (schedule.scheduleType == ScheduleType.AROUND_MEALS) mealTimes(schedule.reminderTimes, meals) else parseTimes(schedule.reminderTimes))
            .ifEmpty { listOf(LocalTime.of(9, 0)) }

        val locals: List<LocalDateTime> = when (schedule.scheduleType) {
            ScheduleType.ONCE_DAILY, ScheduleType.TWICE_DAILY, ScheduleType.THREE_TIMES_DAILY,
            ScheduleType.FOUR_TIMES_DAILY, ScheduleType.CUSTOM_TIMES, ScheduleType.AROUND_MEALS ->
                days(from, end).flatMap { d -> times.map { d.atTime(it) } }

            ScheduleType.SPECIFIC_DAYS -> {
                val allowed = parseDays(schedule.selectedDays)
                days(from, end).filter { it.dayOfWeek in allowed }.flatMap { d -> times.map { d.atTime(it) } }
            }

            ScheduleType.EVERY_X_DAYS -> {
                val every = (schedule.intervalDays ?: 1).coerceAtLeast(1)
                days(from, end).filter { Math.floorMod(it.toEpochDay() - start.toEpochDay(), every.toLong()) == 0L }
                    .flatMap { d -> times.map { d.atTime(it) } }
            }

            ScheduleType.EVERY_X_HOURS -> {
                val hours = (schedule.intervalHours ?: 8).coerceIn(1, 72)
                val anchor = start.atTime(times.first())
                val windowStart = from.atStartOfDay()
                val windowEnd = end.plusDays(1).atStartOfDay()
                // Jump close to the window instead of iterating from the anchor.
                val elapsedHours = java.time.Duration.between(anchor, windowStart).toHours()
                var k = if (elapsedHours > 0) elapsedHours / hours else 0
                val out = mutableListOf<LocalDateTime>()
                while (true) {
                    val t = anchor.plusHours(k * hours)
                    if (!t.isBefore(windowEnd)) break
                    if (!t.isBefore(windowStart) && !t.isBefore(anchor)) out += t
                    k++
                    if (out.size > 2000) break
                }
                out
            }

            ScheduleType.ONE_TIME -> {
                val t = start.atTime(times.first())
                if (!t.toLocalDate().isBefore(from) && !t.toLocalDate().isAfter(end)) listOf(t) else emptyList()
            }
        }

        return locals.map { l ->
            Occurrence(
                doseId = doseId(schedule.id, l),
                scheduleId = schedule.id,
                local = l,
                instantMillis = l.atZone(zone).toInstant().toEpochMilli(),
                quantity = schedule.dosageQuantity,
            )
        }
    }

    /** Average units consumed per day over the next [days] days. */
    fun averageDailyConsumption(medicine: MedicineEntity, schedules: List<MedicineScheduleEntity>, today: LocalDate, zone: ZoneId, days: Int = 28): Double {
        val active = schedules.filter { it.isActive }
        if (active.isEmpty()) return 0.0
        val total = active.sumOf { s -> generate(medicine, s, today, today.plusDays(days.toLong() - 1), zone).sumOf { it.quantity } }
        return total / days
    }

    private fun days(from: LocalDate, toInclusive: LocalDate): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        var d = from
        while (!d.isAfter(toInclusive)) { out += d; d = d.plusDays(1) }
        return out
    }
}
