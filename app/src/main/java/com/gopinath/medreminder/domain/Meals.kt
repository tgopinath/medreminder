package com.gopinath.medreminder.domain

import java.time.LocalTime

enum class Meal(val label: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner") }

enum class MealRelation(val label: String) { BEFORE("Before"), WITH("With"), AFTER("After") }

/**
 * A dose tied to a meal instead of a clock time, the way Indian prescriptions are usually written
 * ("after breakfast", "before dinner"). Stored in a schedule's reminderTimes as tokens such as
 * "AFTER_BREAKFAST", so no schema change is needed.
 */
data class MealAnchor(val relation: MealRelation, val meal: Meal) {
    val token: String get() = "${relation.name}_${meal.name}"
    val label: String get() = "${relation.label} ${meal.label.lowercase()}"

    companion object {
        fun parse(token: String): MealAnchor? {
            val parts = token.trim().split('_')
            if (parts.size != 2) return null
            val r = MealRelation.entries.firstOrNull { it.name == parts[0] } ?: return null
            val m = Meal.entries.firstOrNull { it.name == parts[1] } ?: return null
            return MealAnchor(r, m)
        }

        fun parseAll(csv: String): List<MealAnchor> = csv.split(',').mapNotNull(::parse).distinct()

        /** All nine anchors in day order, for pickers. */
        val all: List<MealAnchor> = Meal.entries.flatMap { m -> MealRelation.entries.map { MealAnchor(it, m) } }
    }
}

/** The household's usual meal times and how far before/after a meal a dose is due. */
data class MealTimes(
    val breakfast: LocalTime = LocalTime.of(8, 0),
    val lunch: LocalTime = LocalTime.of(13, 0),
    val dinner: LocalTime = LocalTime.of(20, 0),
    val beforeMinutes: Int = 30,
    val afterMinutes: Int = 30,
) {
    fun mealTime(meal: Meal): LocalTime = when (meal) {
        Meal.BREAKFAST -> breakfast
        Meal.LUNCH -> lunch
        Meal.DINNER -> dinner
    }

    /** Offset in minutes from the meal itself. */
    fun offsetMinutes(relation: MealRelation): Long = when (relation) {
        MealRelation.BEFORE -> -beforeMinutes.toLong()
        MealRelation.WITH -> 0L
        MealRelation.AFTER -> afterMinutes.toLong()
    }

    fun timeFor(anchor: MealAnchor): LocalTime = mealTime(anchor.meal).plusMinutes(offsetMinutes(anchor.relation))

    /** Which anchor of [anchors] a dose at [local] belongs to, if any. */
    fun anchorAt(anchors: List<MealAnchor>, local: LocalTime): MealAnchor? =
        anchors.firstOrNull { timeFor(it).withSecond(0).withNano(0) == local.withSecond(0).withNano(0) }

    companion object {
        val DEFAULT = MealTimes()
    }
}
