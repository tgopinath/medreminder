package com.gopinath.medreminder.domain

import com.gopinath.medreminder.Samples
import com.gopinath.medreminder.data.db.ScheduleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ScheduleGeneratorTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val d0 = LocalDate.of(2026, 3, 2) // a Monday
    private val med = Samples.medicine(start = d0)

    @Test fun `twice daily creates one dose per time per day`() {
        val out = ScheduleGenerator.generate(med, Samples.schedule(start = d0), d0, d0.plusDays(6), zone)
        assertEquals(14, out.size)
        assertEquals(LocalTime.of(8, 0), out[0].local.toLocalTime())
        assertEquals(LocalTime.of(20, 0), out[1].local.toLocalTime())
        assertEquals("dose ids are unique", out.size, out.map { it.doseId }.toSet().size)
    }

    @Test fun `custom times support many reminders a day, sorted and deduplicated`() {
        val s = Samples.schedule(type = ScheduleType.CUSTOM_TIMES, times = "22:00,06:30,13:15,06:30", start = d0)
        val out = ScheduleGenerator.generate(med, s, d0, d0, zone)
        assertEquals(listOf("06:30", "13:15", "22:00"), out.map { it.local.toLocalTime().toString() })
    }

    @Test fun `specific days only lands on the chosen weekdays`() {
        val s = Samples.schedule(type = ScheduleType.SPECIFIC_DAYS, times = "09:00", days = "1,3,5", start = d0)
        val out = ScheduleGenerator.generate(med, s, d0, d0.plusDays(13), zone)
        assertEquals(6, out.size)
        assertTrue(out.all { it.local.dayOfWeek in setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY) })
    }

    @Test fun `every x days counts from the schedule start, not the window start`() {
        val s = Samples.schedule(type = ScheduleType.EVERY_X_DAYS, times = "09:00", everyDays = 3, start = d0)
        val out = ScheduleGenerator.generate(med, s, d0.plusDays(1), d0.plusDays(9), zone)
        assertEquals(listOf(3L, 6L, 9L), out.map { it.local.toLocalDate().toEpochDay() - d0.toEpochDay() })
    }

    @Test fun `every x hours continues across midnight`() {
        val s = Samples.schedule(type = ScheduleType.EVERY_X_HOURS, times = "06:00", hours = 8, start = d0)
        val out = ScheduleGenerator.generate(med, s, d0, d0.plusDays(1), zone)
        assertEquals(listOf("06:00", "14:00", "22:00", "06:00", "14:00", "22:00"), out.map { it.local.toLocalTime().toString() })
        val later = ScheduleGenerator.generate(med, s, d0.plusDays(10), d0.plusDays(10), zone)
        assertEquals("phase is kept far from the anchor", listOf("06:00", "14:00", "22:00"), later.map { it.local.toLocalTime().toString() })
    }

    @Test fun `one-time dose occurs exactly once`() {
        val s = Samples.schedule(type = ScheduleType.ONE_TIME, times = "10:30", start = d0.plusDays(2))
        assertEquals(1, ScheduleGenerator.generate(med, s, d0, d0.plusDays(10), zone).size)
        assertEquals(0, ScheduleGenerator.generate(med, s, d0.plusDays(3), d0.plusDays(10), zone).size)
    }

    @Test fun `end dates of medicine and schedule both clip occurrences, and no end date is ongoing`() {
        val limited = Samples.medicine(start = d0, end = d0.plusDays(2))
        assertEquals(6, ScheduleGenerator.generate(limited, Samples.schedule(start = d0), d0, d0.plusDays(30), zone).size)
        assertEquals(4, ScheduleGenerator.generate(med, Samples.schedule(start = d0, end = d0.plusDays(1)), d0, d0.plusDays(30), zone).size)
        assertEquals(62, ScheduleGenerator.generate(med, Samples.schedule(start = d0), d0, d0.plusDays(30), zone).size)
    }

    @Test fun `time zone change keeps local wall time and dose id, but moves the instant`() {
        val s = Samples.schedule(start = d0)
        val india = ScheduleGenerator.generate(med, s, d0, d0, zone)
        val london = ScheduleGenerator.generate(med, s, d0, d0, ZoneId.of("Europe/London"))
        assertEquals(india.map { it.doseId }, london.map { it.doseId })
        assertEquals(india.map { it.local }, london.map { it.local })
        assertNotEquals(india[0].instantMillis, london[0].instantMillis)
    }

    @Test fun `average daily consumption reflects dose quantity and frequency`() {
        val s = Samples.schedule(start = d0, qty = 2.0)
        assertEquals(4.0, ScheduleGenerator.averageDailyConsumption(med, listOf(s), d0, zone), 0.0001)
        val alt = Samples.schedule(type = ScheduleType.EVERY_X_DAYS, times = "09:00", everyDays = 2, start = d0)
        assertEquals(0.5, ScheduleGenerator.averageDailyConsumption(med, listOf(alt), d0, zone), 0.0001)
    }
}
