package com.gopinath.medreminder.domain

import com.gopinath.medreminder.data.db.HealthLogType

/**
 * Checks that a reading looks like it was typed correctly. These are typing checks, not health
 * ranges: the app never says whether a reading is good or bad.
 */
object HealthInput {
    fun validate(type: HealthLogType, v1: Double?, v2: Double?, v3: Double?): String? = when (type) {
        HealthLogType.BLOOD_PRESSURE -> when {
            v1 == null || v1 !in 40.0..300.0 -> "Enter the top number (systolic) between 40 and 300."
            v2 == null || v2 !in 20.0..200.0 -> "Enter the bottom number (diastolic) between 20 and 200."
            v2 >= v1 -> "The top number is usually higher than the bottom one. Check the reading."
            v3 != null && v3 !in 20.0..250.0 -> "Enter a pulse between 20 and 250, or leave it blank."
            else -> null
        }
        HealthLogType.BLOOD_SUGAR -> if (v1 == null || v1 !in 10.0..1000.0) "Enter blood sugar in mg/dL, between 10 and 1000." else null
        HealthLogType.WEIGHT -> if (v1 == null || v1 !in 1.0..400.0) "Enter weight in kg, between 1 and 400." else null
    }
}

object Moods {
    val labels = listOf("Very low", "Low", "Okay", "Good", "Very good")
    fun label(mood: Int?): String? = mood?.let { labels.getOrNull(it - 1) }
    val commonSymptoms = listOf("Headache", "Dizziness", "Nausea", "Tiredness", "Pain", "Poor sleep", "Cough", "Fever", "Breathless", "Stomach upset")
}
