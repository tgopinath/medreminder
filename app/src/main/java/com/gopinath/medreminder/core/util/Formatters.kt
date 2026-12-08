package com.gopinath.medreminder.core.util

import com.gopinath.medreminder.data.db.DosageUnit
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object Fmt {
    private val t12 = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    private val t24 = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    private val dateShort = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val dateMed = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val dayHeader = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())

    fun time(millis: Long, use24h: Boolean, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(if (use24h) t24 else t12)

    fun time(t: LocalTime, use24h: Boolean): String = t.format(if (use24h) t24 else t12)
    fun time(hhmm: String, use24h: Boolean): String = runCatching { time(LocalTime.parse(hhmm), use24h) }.getOrDefault(hhmm)
    fun dateShort(d: LocalDate): String = d.format(dateShort)
    fun date(d: LocalDate): String = d.format(dateMed)
    fun date(epochDay: Long?): String = epochDay?.let { date(LocalDate.ofEpochDay(it)) } ?: "—"
    fun dateOfMillis(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().format(dateMed)
    fun dayHeader(d: LocalDate): String = d.format(dayHeader)

    fun quantity(q: Double): String = if (q == q.toLong().toDouble()) q.toLong().toString() else String.format(Locale.getDefault(), "%.1f", q)

    fun dose(q: Double, unit: DosageUnit): String {
        val n = quantity(q)
        val label = when (unit) {
            DosageUnit.TABLET -> if (q == 1.0) "tablet" else "tablets"
            DosageUnit.CAPSULE -> if (q == 1.0) "capsule" else "capsules"
            DosageUnit.ML -> "ml"
            DosageUnit.DROPS -> if (q == 1.0) "drop" else "drops"
            DosageUnit.PUFF -> if (q == 1.0) "puff" else "puffs"
            DosageUnit.UNITS -> "units"
            DosageUnit.OTHER -> if (q == 1.0) "dose" else "doses"
        }
        return "$n $label"
    }

    /** "in 2 h 15 min", "in 4 min", "5 min ago". */
    fun relative(target: Long, now: Long): String {
        val diffMin = (target - now) / 60_000
        val a = abs(diffMin)
        val body = when {
            a < 1 -> return "now"
            a < 60 -> "$a min"
            a < 60 * 24 -> "${a / 60} h ${a % 60} min"
            else -> "${a / (60 * 24)} d ${(a % (60 * 24)) / 60} h"
        }
        return if (diffMin >= 0) "in $body" else "$body ago"
    }
}
