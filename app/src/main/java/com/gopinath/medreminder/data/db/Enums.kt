package com.gopinath.medreminder.data.db

enum class Relationship(val label: String) { SELF("Self"), FATHER("Father"), MOTHER("Mother"), SPOUSE("Spouse"), CHILD("Child"), OTHER("Other") }

enum class MedicineType(val label: String) {
    TABLET("Tablet"), CAPSULE("Capsule"), SYRUP("Syrup"), DROPS("Drops"), INJECTION("Injection"),
    INHALER("Inhaler"), CREAM("Cream"), POWDER("Powder"), OTHER("Other")
}

enum class DosageUnit(val label: String) { TABLET("Tablet"), CAPSULE("Capsule"), ML("ml"), DROPS("Drops"), PUFF("Puff"), UNITS("Units"), OTHER("Other") }

enum class MedicineCategory(val label: String) {
    GENERAL("General"), PAIN_FEVER("Pain & fever"), HEART("Heart & BP"), DIABETES("Diabetes"), VITAMIN("Vitamins & supplements"),
    ANTIBIOTIC("Antibiotic"), RESPIRATORY("Respiratory"), DIGESTIVE("Digestive"), SKIN("Skin"), MENTAL("Mental health"), OTHER("Other")
}

enum class MedicineStatus(val label: String) { ACTIVE("Active"), PAUSED("Paused"), STOPPED("Stopped") }

enum class ScheduleType(val label: String) {
    ONCE_DAILY("Once daily"), TWICE_DAILY("Twice daily"), THREE_TIMES_DAILY("Three times daily"), FOUR_TIMES_DAILY("Four times daily"),
    AROUND_MEALS("Around meals"), CUSTOM_TIMES("Custom times"), EVERY_X_HOURS("Every X hours"), SPECIFIC_DAYS("Specific days of the week"),
    EVERY_X_DAYS("Every X days"), ONE_TIME("One-time dose");

    /** Default times for the fixed-frequency types. */
    val defaultTimes: List<String>
        get() = when (this) {
            ONCE_DAILY -> listOf("08:00")
            TWICE_DAILY -> listOf("08:00", "20:00")
            THREE_TIMES_DAILY -> listOf("08:00", "14:00", "20:00")
            FOUR_TIMES_DAILY -> listOf("08:00", "12:00", "16:00", "20:00")
            AROUND_MEALS -> listOf("AFTER_BREAKFAST")
            else -> listOf("09:00")
        }
}

enum class FoodInstruction(val label: String) { NONE("No food instruction"), BEFORE_FOOD("Before food"), AFTER_FOOD("After food"), WITH_FOOD("With food"), EMPTY_STOMACH("Empty stomach") }

enum class DoseStatus(val label: String) {
    PENDING("Pending"), TAKEN("Taken"), MISSED("Missed"), SKIPPED("Skipped"), SNOOZED("Snoozed"), CANCELLED("Cancelled");

    val isOpen: Boolean get() = this == PENDING || this == SNOOZED
}

enum class StockTransactionType(val label: String) { INITIAL("Initial stock"), DOSE_TAKEN("Dose taken"), REFILL("Refill"), ADJUSTMENT("Manual adjustment"), CORRECTION("Dose correction") }

enum class NotificationType(val label: String) {
    MEDICINE_REMINDER("Medicine reminders"), UPCOMING_DOSE("Upcoming doses"), MISSED_DOSE("Missed doses"), LOW_STOCK("Low stock"),
    REFILL_ALERT("Refill alerts"), EXPIRY_ALERT("Expiry alerts"), FAMILY_ACTIVITY("Family activity"), APPOINTMENT("Appointments")
}

enum class FamilyRole(val label: String, val description: String) {
    OWNER("Owner", "Full control"),
    CAREGIVER("Caregiver", "Sees medicines and can record doses"),
    VIEWER("Viewer", "Sees today's completion only, not medicine details")
}

enum class InvitationStatus { PENDING, ACCEPTED, DECLINED, REVOKED }

enum class HealthLogType(val label: String, val unit: String) {
    BLOOD_PRESSURE("Blood pressure", "mmHg"), BLOOD_SUGAR("Blood sugar", "mg/dL"), WEIGHT("Weight", "kg")
}

enum class SugarContext(val label: String) { FASTING("Fasting"), AFTER_FOOD("After food"), RANDOM("Random") }

enum class AppointmentStatus(val label: String) { UPCOMING("Upcoming"), DONE("Done"), CANCELLED("Cancelled") }
