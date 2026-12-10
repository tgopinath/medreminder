package com.gopinath.medreminder.reminder

import androidx.room.withTransaction
import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.core.util.Ids
import com.gopinath.medreminder.core.util.TimeProvider
import com.gopinath.medreminder.data.db.DoseAuditEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.MedDatabase
import com.gopinath.medreminder.data.db.ScheduleType
import com.gopinath.medreminder.data.prefs.SettingsRepository
import com.gopinath.medreminder.domain.MealAnchor
import com.gopinath.medreminder.domain.Meal
import com.gopinath.medreminder.domain.MealRelation
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Logging a meal moves today's "with" and "after" doses for that meal so they follow the real meal
 * ("after breakfast" stays 30 minutes after breakfast, even when breakfast is late). Like a snooze,
 * only the reminder moves: the dose keeps its scheduled time and the schedule is unchanged.
 */
@Singleton
class MealLogger @Inject constructor(
    private val db: MedDatabase,
    private val time: TimeProvider,
    private val settings: SettingsRepository,
    private val engine: ReminderEngine,
) {
    /** Records [meal] at [at] and returns how many doses were moved. */
    suspend fun logMeal(meal: Meal, actor: String, at: Long = time.now()): Int {
        val now = time.now()
        val today = time.today()
        settings.logMeal(today.toEpochDay(), meal, at)
        val meals = settings.current().meals
        val schedules = db.scheduleDao().getAll().filter { it.isActive && it.scheduleType == ScheduleType.AROUND_MEALS }.associateBy { it.id }
        if (schedules.isEmpty()) return 0
        val doses = db.doseDao().between(time.startOfDay(today), time.startOfDay(today.plusDays(1)))
            .filter { it.status.isOpen && it.scheduleId in schedules }
        val moved = mutableListOf<Pair<String, Long>>()
        db.withTransaction {
            for (d in doses) {
                val anchors = MealAnchor.parseAll(schedules.getValue(d.scheduleId).reminderTimes)
                val local = runCatching { LocalDateTime.parse(d.localDateTime).toLocalTime() }.getOrNull() ?: continue
                val anchor = meals.anchorAt(anchors, local) ?: continue
                if (anchor.meal != meal || anchor.relation == MealRelation.BEFORE) continue
                // "With" the meal rings straight away; never schedule into the past.
                val due = maxOf(at + meals.offsetMinutes(anchor.relation) * 60_000L, now + 30_000L)
                if (due == (d.snoozedUntil ?: d.scheduledAt)) continue
                db.doseDao().upsert(d.copy(status = DoseStatus.SNOOZED, snoozedUntil = due, updatedAt = now))
                db.doseDao().insertAudit(
                    DoseAuditEntity(Ids.new(), d.id, d.status, DoseStatus.SNOOZED, actor, now,
                        "${meal.label} logged at ${Fmt.time(at, false)}: reminder moved to ${Fmt.time(due, false)}"),
                )
                moved += d.id to due
            }
        }
        moved.forEach { (id, due) -> engine.cancelAll(id); engine.armSnooze(id, due) }
        return moved.size
    }
}
