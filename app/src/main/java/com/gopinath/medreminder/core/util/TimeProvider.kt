package com.gopinath.medreminder.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

/** Injectable clock so scheduling logic can be tested with fixed times and zones. */
interface TimeProvider {
    fun now(): Long
    fun zone(): ZoneId
    fun today(): LocalDate = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate()
    fun startOfDay(date: LocalDate): Long = date.atStartOfDay(zone()).toInstant().toEpochMilli()
    fun zoned(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(zone())
}

@Singleton
class SystemTimeProvider @Inject constructor() : TimeProvider {
    override fun now(): Long = System.currentTimeMillis()
    override fun zone(): ZoneId = ZoneId.systemDefault()
}

object Ids {
    fun new(): String = java.util.UUID.randomUUID().toString()
}
