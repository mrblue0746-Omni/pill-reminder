package com.example.pillreminder

import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.report.AdherenceReport
import com.example.pillreminder.util.ScheduleUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class AdherenceReportTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val endDate = LocalDate.of(2026, 12, 28)

    private fun pill(
        id: Long = 1,
        name: String = "Vitamin D",
        dosage: String = "1 tablet",
        times: String = "08:00",
        createdAt: Long = 1_700_000_000_000L
    ) = Pill(
        id = id,
        name = name,
        dosage = dosage,
        category = ScheduleUtils.CATEGORY_MORNING,
        hour = 8,
        minute = 0,
        asNeeded = false,
        stock = 30,
        timesCsv = times,
        createdAt = createdAt
    )

    private fun log(
        pill: Pill,
        date: LocalDate,
        slot: String,
        status: String,
        loggedAt: LocalDateTime = date.atTime(8, 30)
    ) = DoseLog(
        pillId = pill.id,
        pillName = pill.name,
        dosage = pill.dosage,
        dateKey = date.toString(),
        scheduledAt = date.atTime(8, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        loggedAt = loggedAt.toInstant(ZoneOffset.UTC).toEpochMilli(),
        status = status,
        slotKey = slot
    )

    @Test
    fun csvContainsSummaryDailyRowsAndDoseHistory() {
        val med = pill(name = "Metformin, XR", dosage = "\"500 mg\"", times = "08:00,20:00")
        val today = endDate
        val takenMorning = log(med, today, "08:00", DoseLog.STATUS_TAKEN)
        val skippedEvening = log(med, today, "20:00", DoseLog.STATUS_SKIPPED)
        val tooOld = log(med, today.minusDays(40), "08:00", DoseLog.STATUS_TAKEN)

        val data = AdherenceReport.build(
            pills = listOf(med),
            logs = listOf(takenMorning, skippedEvening, tooOld),
            endDate = endDate,
            dayCount = 7,
            zone = zone
        )
        assertEquals(LocalDate.of(2026, 12, 22), data.startDate)
        assertEquals(14, data.summary.expected)
        assertEquals(1, data.summary.taken)
        assertEquals(2, data.rows.size)

        val csv = AdherenceReport.toCsv(data)
        assertTrue(csv.startsWith("Pill Reminder adherence report\n"))
        assertTrue(csv.contains("Period,2026-12-22 to 2026-12-28 (7 days)"))
        assertTrue(csv.contains("Doses taken,1"))
        assertTrue(csv.contains("Doses expected,14"))
        assertTrue(csv.contains("Adherence,7%\n"))
        assertTrue(csv.contains("2026-12-28,Mon,1,2,50%"))
        assertTrue(csv.contains("\"Metformin, XR\",\"\"\"500 mg\"\"\""))
        assertTrue(csv.contains("08:00 AM,taken,2026-12-28 08:30"))
        assertTrue(csv.contains("08:00 PM,skipped,2026-12-28 08:30"))
        assertFalse(csv.contains("2026-11-18"))
    }

    @Test
    fun pdfIsValidMultiSectionDocument() {
        val med = pill(name = "Vitamin D")
        val logs = (0..9).map { back ->
            val date = endDate.minusDays(back.toLong())
            log(med, date, "08:00", DoseLog.STATUS_TAKEN)
        }
        val data = AdherenceReport.build(listOf(med), logs, endDate, dayCount = 30, zone = zone)
        val bytes = AdherenceReport.toPdf(data)
        val text = String(bytes, Charsets.ISO_8859_1)

        assertTrue(text.startsWith("%PDF-1.4"))
        assertTrue(text.contains("Adherence report"))
        assertTrue(text.contains("Daily adherence"))
        assertTrue(text.contains("Dose history"))
        assertTrue(text.contains("Page 1 of"))
        assertTrue(text.endsWith("%%EOF\n"))
        assertTrue(text.contains("startxref"))
        assertTrue(text.contains("/Root 1 0 R"))
        assertTrue(text.contains("Vitamin D"))
    }

    @Test
    fun emptyHistoryStillProducesReadableReports() {
        val data = AdherenceReport.build(emptyList(), emptyList(), endDate, dayCount = 7, zone = zone)
        assertEquals("n/a", data.percentText)
        assertTrue(data.rows.isEmpty())
        val csv = AdherenceReport.toCsv(data)
        assertTrue(csv.contains("Adherence,n/a"))
        assertTrue(csv.contains("Date,Medicine,Dosage,Scheduled time,Status,Logged at"))
        val pdf = String(AdherenceReport.toPdf(data), Charsets.ISO_8859_1)
        assertTrue(pdf.contains("No doses were logged in this period."))
    }

    @Test
    fun asNeededSlotHasHumanReadableLabel() {
        val prn = Pill(
            id = 9,
            name = "Ibuprofen",
            dosage = "200 mg",
            asNeeded = true,
            daysOfWeek = 0,
            createdAt = 1_700_000_000_000L
        )
        val row = log(prn, endDate, ScheduleUtils.SLOT_AS_NEEDED, DoseLog.STATUS_TAKEN)
        val data = AdherenceReport.build(listOf(prn), listOf(row), endDate, dayCount = 7, zone = zone)
        assertEquals("As needed", data.rows.single().scheduledTime)
    }
}
