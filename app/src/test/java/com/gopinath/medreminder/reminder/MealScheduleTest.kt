package com.gopinath.medreminder.reminder

import com.gopinath.medreminder.Samples
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.ScheduleType
import com.gopinath.medreminder.domain.Meal
import com.gopinath.medreminder.domain.MealAnchor
import com.gopinath.medreminder.domain.MealRelation
import com.gopinath.medreminder.domain.MealTimes
import com.gopinath.medreminder.domain.ScheduleDraft
import com.gopinath.medreminder.domain.ScheduleGenerator
import com.gopinath.medreminder.domain.ScheduleValidator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class MealScheduleTest : EngineTestBase() {

    private val meals = MealTimes()
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun `meal anchors resolve to clock times around each meal`() {
        assertEquals(LocalTime.of(8, 30), meals.timeFor(MealAnchor(MealRelation.AFTER, Meal.BREAKFAST)))
        assertEquals(LocalTime.of(19, 30), meals.timeFor(MealAnchor(MealRelation.BEFORE, Meal.DINNER)))
        assertEquals(LocalTime.of(13, 0), meals.timeFor(MealAnchor(MealRelation.WITH, Meal.LUNCH)))
        assertEquals(MealAnchor(MealRelation.AFTER, Meal.BREAKFAST), MealAnchor.parse("AFTER_BREAKFAST"))
        assertNull(MealAnchor.parse("08:00"))
    }

    @Test fun `generator expands around-meals schedules using the household's meal times`() {
        val med = Samples.medicine(start = d0)
        val sch = Samples.schedule(type = ScheduleType.AROUND_MEALS, times = "AFTER_BREAKFAST,BEFORE_DINNER", start = d0)
        val late = meals.copy(breakfast = LocalTime.of(9, 0))
        val times = ScheduleGenerator.generate(med, sch, d0, d0, zone, late).map { it.local.toLocalTime() }
        assertEquals(listOf(LocalTime.of(9, 30), LocalTime.of(19, 30)), times)
    }

    @Test fun `validator accepts meal anchors and rejects an empty pick`() {
        fun draft(times: List<String>) = ScheduleDraft(ScheduleType.AROUND_MEALS, times, emptySet(), null, null, 1.0, d0.toEpochDay(), null)
        assertNull(ScheduleValidator.validate(draft(listOf("AFTER_BREAKFAST", "AFTER_DINNER"))))
        assertNotNull(ScheduleValidator.validate(draft(emptyList())))
    }

    @Test fun `logging a late breakfast moves only that meal's after-dose`() = runBlocking {
        db.scheduleDao().upsert(Samples.schedule(type = ScheduleType.AROUND_MEALS, times = "AFTER_BREAKFAST,BEFORE_DINNER", start = d0))
        engine.reconcile("test")
        val afterBreakfast = doseId(d0.atTime(8, 30))
        val beforeDinner = doseId(d0.atTime(19, 30))
        assertNotNull(db.doseDao().get(afterBreakfast))

        // Breakfast actually happens at 09:10.
        time.set(d0.atTime(9, 10))
        val logger = MealLogger(db, time, settings, engine)
        val moved = logger.logMeal(Meal.BREAKFAST, "Asha")

        assertEquals(1, moved)
        val d = db.doseDao().get(afterBreakfast)!!
        assertEquals(DoseStatus.SNOOZED, d.status)
        val due = d0.atTime(9, 40).atZone(zone).toInstant().toEpochMilli()
        assertEquals(due, d.snoozedUntil)
        assertEquals("the scheduled time is unchanged", d0.atTime(8, 30).atZone(zone).toInstant().toEpochMilli(), d.scheduledAt)
        assertEquals(due, alarms.doseAlarms()[afterBreakfast to AlarmKind.DOSE])
        assertEquals(DoseStatus.PENDING, db.doseDao().get(beforeDinner)!!.status)
        assertEquals(time.now(), settings.current().mealsLoggedOn(d0.toEpochDay())[Meal.BREAKFAST])
    }

    @Test fun `logging a meal with no meal schedules changes nothing`() = runBlocking {
        engine.reconcile("test")
        val before = db.doseDao().allOpen()
        assertEquals(0, MealLogger(db, time, settings, engine).logMeal(Meal.LUNCH, "Asha"))
        assertEquals(before, db.doseDao().allOpen())
    }
}
