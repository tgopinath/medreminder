package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Streak(val current: Int, val best: Int)

/**
 * Days in a row on which every scheduled dose was taken. Days with nothing scheduled don't break a
 * streak and don't add to it. A missed or skipped dose ends it. Today counts once all of today's
 * doses are taken, and doesn't break the streak while doses are still to come. As-needed and
 * cancelled doses are ignored.
 */
object StreakCalculator {
    private enum class Day { KEPT, BROKEN, OPEN }

    fun calculate(doses: List<DoseRecordEntity>, today: LocalDate, zone: ZoneId): Streak {
        val byDay = doses.asSequence()
            .filter { it.status != DoseStatus.CANCELLED && !PrnRules.isPrn(it) }
            .groupBy { Instant.ofEpochMilli(it.scheduledAt).atZone(zone).toLocalDate() }
            .filterKeys { !it.isAfter(today) }
        val days = byDay.mapValues { (day, list) ->
            when {
                list.all { it.status == DoseStatus.TAKEN } -> Day.KEPT
                list.any { it.status == DoseStatus.MISSED || it.status == DoseStatus.SKIPPED } -> Day.BROKEN
                // Doses still open on an earlier day will be marked missed; only today can still be in progress.
                day == today -> Day.OPEN
                else -> Day.BROKEN
            }
        }.toSortedMap()

        var best = 0
        var run = 0
        for ((_, d) in days) {
            when (d) {
                Day.KEPT -> { run++; best = maxOf(best, run) }
                Day.BROKEN -> run = 0
                Day.OPEN -> Unit
            }
        }
        return Streak(current = run, best = best)
    }
}
