package com.gopinath.medreminder.domain

import com.gopinath.medreminder.core.util.Fmt
import com.gopinath.medreminder.data.db.AppointmentEntity
import com.gopinath.medreminder.data.db.AppointmentStatus
import com.gopinath.medreminder.data.db.DiaryEntryEntity
import com.gopinath.medreminder.data.db.DoseRecordEntity
import com.gopinath.medreminder.data.db.DoseStatus
import com.gopinath.medreminder.data.db.FamilyMemberEntity
import com.gopinath.medreminder.data.db.HealthLogEntity
import com.gopinath.medreminder.data.db.HealthLogType
import com.gopinath.medreminder.data.db.MedicineEntity
import com.gopinath.medreminder.data.db.MedicineScheduleEntity
import com.gopinath.medreminder.data.db.MedicineStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A table in the report: a header row and body rows of the same width. */
data class ReportTable(val columns: List<String>, val rows: List<List<String>>, val weights: List<Float> = columns.map { 1f })

data class ReportSection(val heading: String, val lines: List<String> = emptyList(), val table: ReportTable? = null)

data class DoctorReportModel(val title: String, val subtitle: List<String>, val sections: List<ReportSection>, val footer: String)

data class ReportMember(val member: FamilyMemberEntity, val medicines: List<Pair<MedicineEntity, List<MedicineScheduleEntity>>>)

/**
 * Builds the content of the doctor report (adherence, medicine list, health logs, diary) as plain
 * data, so it can be tested without drawing a PDF. It reports what was recorded and never
 * interprets it.
 */
object DoctorReportBuilder {
    private val dateTime = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.UK)

    fun build(
        members: List<ReportMember>,
        from: LocalDate,
        to: LocalDate,
        doses: List<DoseRecordEntity>,
        logs: List<HealthLogEntity>,
        diary: List<DiaryEntryEntity>,
        appointments: List<AppointmentEntity>,
        now: Long,
        zone: ZoneId,
        scheduleText: (MedicineEntity, List<MedicineScheduleEntity>) -> String,
    ): DoctorReportModel {
        val memberIds = members.map { it.member.id }.toSet()
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val meds = members.flatMap { it.medicines }.associateBy { it.first.id }
        val inRange = doses.filter { it.familyMemberId in memberIds && it.scheduledAt in start until end && it.scheduledAt <= now }
        fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(dateTime)

        val sections = mutableListOf<ReportSection>()

        // Adherence
        val overall = AdherenceCalculator.calculate(inRange, now)
        val streak = StreakCalculator.calculate(doses.filter { it.familyMemberId in memberIds && it.scheduledAt <= now }, Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone)
        val perMedicine = inRange.filterNot(PrnRules::isPrn).groupBy { it.medicineId }.mapNotNull { (id, list) ->
            val m = meds[id]?.first ?: return@mapNotNull null
            val a = AdherenceCalculator.calculate(list, now)
            listOf(m.medicineName, a.percent?.let { "$it%" } ?: "-", a.taken.toString(), a.missed.toString(), a.skipped.toString())
        }.sortedBy { it[0].lowercase() }
        sections += ReportSection(
            "Adherence",
            lines = listOf(
                "Overall: ${overall.percent?.let { "$it%" } ?: "no doses due"} (${overall.taken} taken, ${overall.missed} missed, ${overall.skipped} skipped)",
                "Streak: ${streak.current} day${if (streak.current == 1) "" else "s"} with every dose taken (best ${streak.best})",
                "Counts scheduled doses that were due. As-needed doses are listed separately.",
            ),
            table = perMedicine.takeIf { it.isNotEmpty() }?.let { ReportTable(listOf("Medicine", "Adherence", "Taken", "Missed", "Skipped"), it, listOf(2.4f, 1f, 0.8f, 0.8f, 0.8f)) },
        )

        // Medicine list
        val medRows = members.flatMap { rm ->
            rm.medicines.filter { (m, _) -> !m.deleted && m.status != MedicineStatus.STOPPED }.map { (m, sch) ->
                listOfNotNull(
                    if (members.size > 1) rm.member.name else null,
                    m.medicineName + (m.strength?.let { " $it" } ?: ""),
                    Fmt.dose(m.dosageQuantity, m.dosageUnit),
                    scheduleText(m, sch) + if (m.status == MedicineStatus.PAUSED) " (paused)" else "",
                    m.prescribedBy ?: "",
                )
            }
        }
        val medCols = listOfNotNull(if (members.size > 1) "For" else null, "Medicine", "Dose", "When", "Prescribed by")
        sections += if (medRows.isEmpty()) ReportSection("Current medicines", lines = listOf("No current medicines."))
        else ReportSection("Current medicines", table = ReportTable(medCols, medRows, if (members.size > 1) listOf(1f, 1.8f, 1f, 2.2f, 1.2f) else listOf(1.8f, 1f, 2.4f, 1.3f)))

        // As-needed use
        val prn = inRange.filter { PrnRules.isPrn(it) && it.status == DoseStatus.TAKEN }.sortedBy { it.scheduledAt }
        if (prn.isNotEmpty()) {
            val rows = prn.groupBy { it.medicineId }.mapNotNull { (id, list) ->
                val m = meds[id]?.first ?: return@mapNotNull null
                listOf(m.medicineName, list.size.toString(), at(list.last().scheduledAt))
            }
            sections += ReportSection("As-needed use", table = ReportTable(listOf("Medicine", "Times taken", "Last taken"), rows, listOf(2f, 1f, 1.4f)))
        }

        // Health logs
        val myLogs = logs.filter { it.familyMemberId in memberIds && it.measuredAt in start until end }.sortedBy { it.measuredAt }
        val who = members.associate { it.member.id to it.member.name }
        fun withWho(row: List<String>, l: HealthLogEntity) = if (members.size > 1) listOf(who[l.familyMemberId] ?: "") + row else row
        fun cols(c: List<String>) = if (members.size > 1) listOf("For") + c else c
        HealthLogType.entries.forEach { type ->
            val list = myLogs.filter { it.type == type }
            if (list.isEmpty()) return@forEach
            val rows = list.map { l ->
                withWho(when (type) {
                    HealthLogType.BLOOD_PRESSURE -> listOf(at(l.measuredAt), "${Fmt.quantity(l.value1)}/${Fmt.quantity(l.value2 ?: 0.0)}", l.value3?.let { Fmt.quantity(it) } ?: "", l.notes.orEmpty())
                    HealthLogType.BLOOD_SUGAR -> listOf(at(l.measuredAt), Fmt.quantity(l.value1), l.sugarContext?.label ?: "", l.notes.orEmpty())
                    HealthLogType.WEIGHT -> listOf(at(l.measuredAt), Fmt.quantity(l.value1), l.notes.orEmpty())
                }, l)
            }
            val summary = when (type) {
                HealthLogType.BLOOD_PRESSURE -> "${list.size} readings. Average ${Fmt.quantity(list.map { it.value1 }.average().round1())}/${Fmt.quantity(list.mapNotNull { it.value2 }.average().round1())} mmHg."
                HealthLogType.BLOOD_SUGAR -> "${list.size} readings. " + com.gopinath.medreminder.data.db.SugarContext.entries.mapNotNull { c ->
                    list.filter { it.sugarContext == c }.takeIf { it.isNotEmpty() }?.let { "${c.label} average ${Fmt.quantity(it.map { l -> l.value1 }.average().round1())} mg/dL (${it.size})" }
                }.joinToString("; ") + "."
                HealthLogType.WEIGHT -> "${list.size} readings. First ${Fmt.quantity(list.first().value1)} kg, latest ${Fmt.quantity(list.last().value1)} kg."
            }
            val c = when (type) {
                HealthLogType.BLOOD_PRESSURE -> listOf("When", "mmHg", "Pulse", "Notes")
                HealthLogType.BLOOD_SUGAR -> listOf("When", "mg/dL", "Taken", "Notes")
                HealthLogType.WEIGHT -> listOf("When", "kg", "Notes")
            }
            val w = (if (members.size > 1) listOf(1f) else emptyList()) + when (type) {
                HealthLogType.WEIGHT -> listOf(1.3f, 0.8f, 2.5f)
                else -> listOf(1.3f, 0.9f, 0.9f, 2f)
            }
            sections += ReportSection(type.label, lines = listOf(summary), table = ReportTable(cols(c), rows, w))
        }

        // Diary
        val myDiary = diary.filter { it.familyMemberId in memberIds && it.entryAt in start until end }.sortedBy { it.entryAt }
        if (myDiary.isNotEmpty()) {
            val counts = myDiary.flatMap { it.symptomList }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
            val rows = myDiary.map { e ->
                val r = listOf(at(e.entryAt), Moods.label(e.mood) ?: "", e.symptomList.joinToString(", "), e.notes.orEmpty())
                if (members.size > 1) listOf(who[e.familyMemberId] ?: "") + r else r
            }
            sections += ReportSection(
                "Mood and symptoms",
                lines = listOf(if (counts.isEmpty()) "${myDiary.size} entries." else "${myDiary.size} entries. Symptoms noted: " + counts.joinToString(", ") { "${it.key} (${it.value})" } + "."),
                table = ReportTable(cols(listOf("When", "Mood", "Symptoms", "Notes")), rows, (if (members.size > 1) listOf(1f) else emptyList()) + listOf(1.2f, 0.9f, 1.8f, 1.8f)),
            )
        }

        // Upcoming appointments
        val upcoming = appointments.filter { it.familyMemberId in memberIds && it.status == AppointmentStatus.UPCOMING && it.startsAt > now }.sortedBy { it.startsAt }
        if (upcoming.isNotEmpty()) {
            sections += ReportSection("Upcoming appointments", lines = upcoming.map { a ->
                listOfNotNull(at(a.startsAt), a.doctorName, a.reason, a.place).joinToString(" · ")
            })
        }

        val names = members.joinToString(", ") { it.member.name }
        return DoctorReportModel(
            title = "Medication report",
            subtitle = listOf(
                names.ifBlank { "Everyone" },
                "${Fmt.date(from)} to ${Fmt.date(to)}",
                "Made with MedReminder on ${Fmt.dateOfMillis(now, zone)}",
            ),
            sections = sections,
            footer = "Based on records kept in MedReminder. Not medical advice.",
        )
    }

    private fun Double.round1() = Math.round(this * 10) / 10.0
}
