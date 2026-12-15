package com.gopinath.medreminder.domain

import com.gopinath.medreminder.Samples
import com.gopinath.medreminder.data.db.AppointmentEntity
import com.gopinath.medreminder.data.db.DiaryEntryEntity
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.HealthLogEntity
import com.gopinath.medreminder.data.db.HealthLogType
import com.gopinath.medreminder.data.db.Relationship
import com.gopinath.medreminder.data.db.SugarContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class NewFeaturesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val h = 3_600_000L
    private fun at(d: LocalDate, hour: Int, min: Int = 0) = d.atTime(hour, min).atZone(zone).toInstant().toEpochMilli()
    private fun dose(day: LocalDate, hour: Int, status: DoseStatus, scheduleId: String = "s1") = DoseRecordEntity(
        id = "$scheduleId@${day.atTime(hour, 0)}", medicineId = "m1", scheduleId = scheduleId, familyMemberId = "self", scheduledAt = at(day, hour),
        localDateTime = LocalDateTime.of(day, java.time.LocalTime.of(hour, 0)).toString(), dosageQuantity = 1.0, status = status, updatedAt = 0,
    )

    // As-needed limits

    @Test fun prn_noLimits_alwaysWithin() {
        val c = PrnRules.check(listOf(1_000L, 2_000L), now = 3_000L, minGapMinutes = null, maxPer24h = null)
        assertTrue(c.withinLimits); assertNull(c.nextAllowedAt); assertEquals(2, c.takenLast24h)
    }

    @Test fun prn_minGap_blocksUntilGapPasses() {
        val now = 10 * h
        val c = PrnRules.check(listOf(now - 2 * h), now, minGapMinutes = 4 * 60, maxPer24h = null)
        assertFalse(c.gapOk)
        assertEquals(now + 2 * h, c.nextAllowedAt)
        assertTrue(PrnRules.check(listOf(now - 4 * h), now, 4 * 60, null).withinLimits)
    }

    @Test fun prn_maxPer24h_isARollingWindow() {
        val now = 30 * h
        val taken = listOf(now - 23 * h, now - 12 * h, now - 6 * h, now - 30 * h) // the last one is outside the window
        val c = PrnRules.check(taken, now, minGapMinutes = null, maxPer24h = 3)
        assertEquals(3, c.takenLast24h)
        assertFalse(c.maxOk)
        // Within the limit again when the oldest dose in the window is 24 h old.
        assertEquals(now - 23 * h + PrnRules.DAY_MS, c.nextAllowedAt)
        assertTrue(PrnRules.check(taken, now, null, 4).maxOk)
    }

    @Test fun prn_nextAllowed_isTheLaterOfBothLimits() {
        val now = 50 * h
        val c = PrnRules.check(listOf(now - 20 * h, now - 1 * h), now, minGapMinutes = 6 * 60, maxPer24h = 2)
        assertEquals(maxOf(now + 5 * h, now - 20 * h + PrnRules.DAY_MS), c.nextAllowedAt)
    }

    @Test fun adherenceAndOverview_ignoreAsNeededDoses() {
        val d = LocalDate.of(2026, 3, 2)
        val doses = listOf(dose(d, 8, DoseStatus.TAKEN), dose(d, 20, DoseStatus.MISSED), dose(d, 12, DoseStatus.TAKEN, scheduleId = PrnRules.SCHEDULE_ID))
        val a = AdherenceCalculator.calculate(doses, now = at(d, 23))
        assertEquals(1, a.taken); assertEquals(1, a.missed); assertEquals(50, a.percent)
        assertEquals(2, OverviewCalculator.forDay(doses).total)
    }

    // Streaks

    @Test fun streak_countsDaysWithEveryDoseTaken_andMissedBreaksIt() {
        val today = LocalDate.of(2026, 3, 10)
        val doses = listOf(
            dose(today.minusDays(6), 8, DoseStatus.TAKEN),
            dose(today.minusDays(5), 8, DoseStatus.MISSED),
            dose(today.minusDays(4), 8, DoseStatus.TAKEN), dose(today.minusDays(4), 20, DoseStatus.TAKEN),
            dose(today.minusDays(3), 8, DoseStatus.TAKEN),
            // two days with nothing scheduled don't break the streak
            dose(today, 8, DoseStatus.TAKEN), dose(today, 20, DoseStatus.PENDING),
        )
        val s = StreakCalculator.calculate(doses, today, zone)
        assertEquals("today is still in progress, so it doesn't count yet", 2, s.current)
        assertEquals(2, s.best)
        val done = doses.map { if (it.status == DoseStatus.PENDING) it.copy(status = DoseStatus.TAKEN) else it }
        assertEquals(3, StreakCalculator.calculate(done, today, zone).current)
    }

    @Test fun streak_skippedEndsIt_prnAndCancelledIgnored() {
        val today = LocalDate.of(2026, 3, 10)
        val doses = listOf(
            dose(today.minusDays(3), 8, DoseStatus.TAKEN),
            dose(today.minusDays(2), 8, DoseStatus.SKIPPED),
            dose(today.minusDays(1), 8, DoseStatus.TAKEN), dose(today.minusDays(1), 9, DoseStatus.CANCELLED),
            dose(today.minusDays(1), 10, DoseStatus.TAKEN, scheduleId = PrnRules.SCHEDULE_ID),
        )
        assertEquals(Streak(current = 1, best = 1), StreakCalculator.calculate(doses, today, zone))
        assertEquals(Streak(0, 0), StreakCalculator.calculate(emptyList(), today, zone))
    }

    @Test fun streak_missedTodayResetsCurrent() {
        val today = LocalDate.of(2026, 3, 10)
        val doses = listOf(dose(today.minusDays(1), 8, DoseStatus.TAKEN), dose(today, 8, DoseStatus.MISSED), dose(today, 20, DoseStatus.PENDING))
        assertEquals(Streak(0, 1), StreakCalculator.calculate(doses, today, zone))
    }

    // Health input

    @Test fun healthInput_catchesTypos_withoutJudgingReadings() {
        assertNull(HealthInput.validate(HealthLogType.BLOOD_PRESSURE, 182.0, 110.0, null))
        assertNotNull(HealthInput.validate(HealthLogType.BLOOD_PRESSURE, 80.0, 120.0, null)) // swapped
        assertNotNull(HealthInput.validate(HealthLogType.BLOOD_PRESSURE, 1300.0, 80.0, null))
        assertNotNull(HealthInput.validate(HealthLogType.BLOOD_PRESSURE, 130.0, 80.0, 400.0))
        assertNull(HealthInput.validate(HealthLogType.BLOOD_SUGAR, 320.0, null, null))
        assertNotNull(HealthInput.validate(HealthLogType.BLOOD_SUGAR, null, null, null))
        assertNull(HealthInput.validate(HealthLogType.WEIGHT, 72.5, null, null))
        assertNotNull(HealthInput.validate(HealthLogType.WEIGHT, 0.0, null, null))
    }

    @Test fun scheduleText_describesAsNeeded() {
        val m = Samples.medicine(start = LocalDate.of(2026, 3, 1)).copy(asNeeded = true, prnMinGapMinutes = 270, prnMaxPer24h = 3)
        assertEquals("As needed · at least 4 h 30 min apart · up to 3 in 24 h", ScheduleText.describe(m, emptyList(), use24h = true))
        assertEquals("As needed", ScheduleText.describe(m.copy(prnMinGapMinutes = null, prnMaxPer24h = null), emptyList(), true))
    }

    // Doctor report content

    @Test fun doctorReport_coversAdherenceMedicinesLogsDiaryAndAppointments() {
        val from = LocalDate.of(2026, 3, 1)
        val to = LocalDate.of(2026, 3, 7)
        val now = at(to, 22)
        val self = FamilyMemberEntity("self", "u1", "Asha", Relationship.SELF, createdAt = 0, updatedAt = 0)
        val med = Samples.medicine(start = from)
        val prnMed = Samples.medicine(id = "m2", start = from).copy(medicineName = "Ibuprofen", asNeeded = true, prnMaxPer24h = 3)
        val sch = Samples.schedule(start = from)
        val doses = listOf(
            dose(from.plusDays(1), 8, DoseStatus.TAKEN), dose(from.plusDays(1), 20, DoseStatus.MISSED),
            dose(from.plusDays(2), 8, DoseStatus.TAKEN), dose(from.plusDays(2), 20, DoseStatus.TAKEN),
            dose(from.plusDays(3), 13, DoseStatus.TAKEN, scheduleId = PrnRules.SCHEDULE_ID).copy(medicineId = "m2"),
        )
        val logs = listOf(
            HealthLogEntity("b1", "self", HealthLogType.BLOOD_PRESSURE, at(from.plusDays(1), 8), 130.0, 80.0, 70.0, createdAt = 0, updatedAt = 0),
            HealthLogEntity("b2", "self", HealthLogType.BLOOD_PRESSURE, at(from.plusDays(2), 8), 140.0, 90.0, null, createdAt = 0, updatedAt = 0),
            HealthLogEntity("g1", "self", HealthLogType.BLOOD_SUGAR, at(from.plusDays(2), 7), 110.0, context = SugarContext.FASTING.name, createdAt = 0, updatedAt = 0),
            HealthLogEntity("old", "self", HealthLogType.WEIGHT, at(from.minusDays(10), 7), 70.0, createdAt = 0, updatedAt = 0),
        )
        val diary = listOf(DiaryEntryEntity("d1", "self", at(from.plusDays(2), 21), 2, "Headache,Tiredness", createdAt = 0, updatedAt = 0))
        val appts = listOf(AppointmentEntity("a1", "self", "Dr. Anand", "Review", "City Clinic", at(to.plusDays(3), 10), 60, createdAt = 0, updatedAt = 0))

        val r = DoctorReportBuilder.build(
            listOf(ReportMember(self, listOf(med to listOf(sch), prnMed to emptyList()))), from, to, doses, logs, diary, appts, now, zone,
        ) { m, s -> ScheduleText.describe(m, s, true) }

        val headings = r.sections.map { it.heading }
        assertEquals(listOf("Adherence", "Current medicines", "As-needed use", "Blood pressure", "Blood sugar", "Mood and symptoms", "Upcoming appointments"), headings)
        val adherence = r.sections.first()
        assertTrue(adherence.lines.first(), adherence.lines.first().startsWith("Overall: 75% (3 taken, 1 missed, 0 skipped)"))
        assertEquals(listOf("Paracetamol", "75%", "3", "1", "0"), adherence.table!!.rows.single())
        val meds = r.sections[1].table!!.rows
        assertTrue(meds.any { it[0].startsWith("Paracetamol") && it[2].startsWith("Twice daily") })
        assertTrue(meds.any { it[0] == "Ibuprofen 500 mg" && it[2] == "As needed · up to 3 in 24 h" })
        assertEquals("1", r.sections[2].table!!.rows.single()[1])
        assertEquals("2 readings. Average 135/85 mmHg.", r.sections[3].lines.single())
        assertTrue(r.sections[5].lines.single().contains("Headache (1)"))
        assertTrue(r.sections[6].lines.single().contains("Dr. Anand"))
        assertTrue("weight outside the period is left out", "Weight" !in headings)
        assertTrue(r.footer.contains("Not medical advice"))
    }
}
