package com.gopinath.medreminder.data.db

import androidx.room.TypeConverter

class Converters {
    @TypeConverter fun relationship(v: Relationship): String = v.name
    @TypeConverter fun relationship(v: String): Relationship = enumValueOf(v)
    @TypeConverter fun medicineType(v: MedicineType): String = v.name
    @TypeConverter fun medicineType(v: String): MedicineType = enumValueOf(v)
    @TypeConverter fun dosageUnit(v: DosageUnit): String = v.name
    @TypeConverter fun dosageUnit(v: String): DosageUnit = enumValueOf(v)
    @TypeConverter fun category(v: MedicineCategory): String = v.name
    @TypeConverter fun category(v: String): MedicineCategory = enumValueOf(v)
    @TypeConverter fun medicineStatus(v: MedicineStatus): String = v.name
    @TypeConverter fun medicineStatus(v: String): MedicineStatus = enumValueOf(v)
    @TypeConverter fun scheduleType(v: ScheduleType): String = v.name
    @TypeConverter fun scheduleType(v: String): ScheduleType = enumValueOf(v)
    @TypeConverter fun food(v: FoodInstruction): String = v.name
    @TypeConverter fun food(v: String): FoodInstruction = enumValueOf(v)
    @TypeConverter fun doseStatus(v: DoseStatus): String = v.name
    @TypeConverter fun doseStatus(v: String): DoseStatus = enumValueOf(v)
    @TypeConverter fun stockType(v: StockTransactionType): String = v.name
    @TypeConverter fun stockType(v: String): StockTransactionType = enumValueOf(v)
    @TypeConverter fun notificationType(v: NotificationType): String = v.name
    @TypeConverter fun notificationType(v: String): NotificationType = enumValueOf(v)
    @TypeConverter fun role(v: FamilyRole): String = v.name
    @TypeConverter fun role(v: String): FamilyRole = enumValueOf(v)
    @TypeConverter fun invitationStatus(v: InvitationStatus): String = v.name
    @TypeConverter fun invitationStatus(v: String): InvitationStatus = enumValueOf(v)
    @TypeConverter fun healthLogType(v: HealthLogType): String = v.name
    @TypeConverter fun healthLogType(v: String): HealthLogType = enumValueOf(v)
    @TypeConverter fun appointmentStatus(v: AppointmentStatus): String = v.name
    @TypeConverter fun appointmentStatus(v: String): AppointmentStatus = enumValueOf(v)
}
