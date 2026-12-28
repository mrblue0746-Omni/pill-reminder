package com.example.pillreminder.report

import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.AdherenceSummary
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.util.computeAdherence
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ReportLogRow(
    val date: LocalDate,
    val medicine: String,
    val dosage: String,
    val scheduledTime: String,
    val status: String,
    val loggedAt: String
)

data class AdherenceReportData(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val generatedOn: LocalDate,
    val dayCount: Int,
    val summary: AdherenceSummary,
    val rows: List<ReportLogRow>
) {
    val percentText: String
        get() = summary.percent?.let { "$it%" } ?: "n/a"
}

/** Builds CSV and PDF adherence reports from medicines and dose history. Pure JVM friendly. */
object AdherenceReport {
    const val DEFAULT_DAYS = 30
    private val DAY_LABEL = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

    fun build(
        pills: List<Pill>,
        logs: List<DoseLog>,
        endDate: LocalDate,
        dayCount: Int = DEFAULT_DAYS,
        zone: ZoneId = ZoneId.systemDefault()
    ): AdherenceReportData {
        val days = dayCount.coerceAtLeast(1)
        val startDate = endDate.minusDays((days - 1).toLong())
        val summary = computeAdherence(pills, logs, endDate, days, zone)
        val rows = logs
            .mapNotNull { log ->
                val date = runCatching { LocalDate.parse(log.dateKey) }.getOrNull() ?: return@mapNotNull null
                if (date.isBefore(startDate) || date.isAfter(endDate)) return@mapNotNull null
                val status = if (log.status == DoseLog.STATUS_TAKEN) "taken" else "skipped"
                val logged = Instant.ofEpochMilli(log.loggedAt).atZone(zone).format(LOG_TIME)
                ReportLogRow(
                    date = date,
                    medicine = log.pillName,
                    dosage = log.dosage,
                    scheduledTime = scheduledLabel(log.slotKey),
                    status = status,
                    loggedAt = logged
                )
            }
            .sortedWith(
                compareBy<ReportLogRow> { it.date }
                    .thenBy { it.medicine.lowercase(Locale.US) }
                    .thenBy { it.scheduledTime }
            )
        return AdherenceReportData(
            startDate = startDate,
            endDate = endDate,
            generatedOn = endDate,
            dayCount = days,
            summary = summary,
            rows = rows
        )
    }

    fun toCsv(data: AdherenceReportData): String {
        val sb = StringBuilder()
        sb.append("Pill Reminder adherence report\n")
        sb.appendLine(row("Period", "${data.startDate} to ${data.endDate} (${data.dayCount} days)"))
        sb.appendLine(row("Generated", data.generatedOn.toString()))
        sb.appendLine(row("Doses taken", data.summary.taken))
        sb.appendLine(row("Doses expected", data.summary.expected))
        sb.appendLine(row("Adherence", data.percentText))
        sb.append('\n')
        sb.appendLine(row("Daily adherence"))
        sb.appendLine(row("Date", "Day", "Taken", "Expected", "Percent"))
        data.summary.days.forEach { day ->
            val percent = if (day.expected == 0) {
                "n/a"
            } else {
                "${(day.taken * 100 + day.expected / 2) / day.expected}%"
            }
            sb.appendLine(
                row(
                    day.date.toString(),
                    day.date.format(DAY_LABEL),
                    day.taken,
                    day.expected,
                    percent
                )
            )
        }
        sb.append('\n')
        sb.appendLine(row("Dose history"))
        sb.appendLine(row("Date", "Medicine", "Dosage", "Scheduled time", "Status", "Logged at"))
        data.rows.forEach { reportRow ->
            sb.appendLine(
                row(
                    reportRow.date.toString(),
                    reportRow.medicine,
                    reportRow.dosage,
                    reportRow.scheduledTime,
                    reportRow.status,
                    reportRow.loggedAt
                )
            )
        }
        return sb.toString()
    }

    fun toPdf(data: AdherenceReportData): ByteArray {
        val writer = SimplePdfWriter()
        val margin = 40f
        val right = SimplePdfWriter.A4_WIDTH - margin
        var canvas = writer.newPage()
        var y = 50f

        fun ensureSpace(needed: Float) {
            if (y + needed > SimplePdfWriter.A4_HEIGHT - 52f) {
                canvas = writer.newPage()
                y = 44f
                canvas.text(margin, y, "Pill Reminder adherence report (continued)", 10f, bold = true, gray = 0.45f)
                y += 18f
            }
        }

        canvas.text(margin, y, "Adherence report", 20f, bold = true)
        y += 18f
        canvas.text(
            margin,
            y,
            "${data.startDate} to ${data.endDate} - ${data.dayCount} days",
            10f,
            gray = 0.35f
        )
        y += 22f
        canvas.line(margin, y, right, y)
        y += 22f

        canvas.text(margin, y, "Adherence: ${data.percentText}", 14f, bold = true)
        y += 18f
        canvas.text(
            margin,
            y,
            "${data.summary.taken} of ${data.summary.expected} scheduled doses taken",
            10f
        )
        y += 15f
        canvas.text(margin, y, "Generated on ${data.generatedOn}", 9f, gray = 0.4f)
        y += 26f

        // Daily adherence table.
        canvas.text(margin, y, "Daily adherence", 12f, bold = true)
        y += 18f
        fun dailyHeader(atY: Float) {
            canvas.text(margin, atY, "Date", 9f, bold = true)
            canvas.text(margin + 110f, atY, "Day", 9f, bold = true)
            canvas.text(margin + 175f, atY, "Taken", 9f, bold = true)
            canvas.text(margin + 250f, atY, "Expected", 9f, bold = true)
            canvas.text(margin + 335f, atY, "Adherence", 9f, bold = true)
        }
        dailyHeader(y)
        y += 6f
        canvas.line(margin, y, right, y)
        y += 14f
        data.summary.days.forEach { day ->
            ensureSpace(16f)
            val percent = if (day.expected == 0) {
                "n/a"
            } else {
                "${day.taken}/${day.expected} (${(day.taken * 100 + day.expected / 2) / day.expected}%)"
            }
            canvas.text(margin, y, day.date.toString(), 9f)
            canvas.text(margin + 110f, y, day.date.format(DAY_LABEL), 9f)
            canvas.text(margin + 175f, y, day.taken.toString(), 9f)
            canvas.text(margin + 250f, y, day.expected.toString(), 9f)
            canvas.text(margin + 335f, y, percent, 9f)
            y += 14f
        }
        y += 14f

        // Dose history table.
        ensureSpace(46f)
        canvas.text(margin, y, "Dose history", 12f, bold = true)
        y += 18f
        fun historyHeader(atY: Float) {
            canvas.text(margin, atY, "Date", 8f, bold = true)
            canvas.text(margin + 62f, atY, "Medicine", 8f, bold = true)
            canvas.text(margin + 190f, atY, "Dosage", 8f, bold = true)
            canvas.text(margin + 290f, atY, "Scheduled", 8f, bold = true)
            canvas.text(margin + 368f, atY, "Status", 8f, bold = true)
            canvas.text(margin + 425f, atY, "Logged at", 8f, bold = true)
        }
        historyHeader(y)
        y += 5f
        canvas.line(margin, y, right, y)
        y += 13f
        if (data.rows.isEmpty()) {
            canvas.text(margin, y, "No doses were logged in this period.", 9f, gray = 0.4f)
            y += 14f
        } else {
            data.rows.forEach { reportRow ->
                ensureSpace(14f)
                canvas.text(margin, y, reportRow.date.toString(), 8f)
                canvas.text(margin + 62f, y, truncate(reportRow.medicine, 20), 8f)
                canvas.text(margin + 190f, y, truncate(reportRow.dosage, 16), 8f)
                canvas.text(margin + 290f, y, truncate(reportRow.scheduledTime, 12), 8f)
                canvas.text(margin + 368f, y, reportRow.status, 8f)
                canvas.text(margin + 425f, y, reportRow.loggedAt, 8f)
                y += 13f
            }
        }
        writer.appendFooter()
        return writer.build()
    }

    private fun scheduledLabel(slotKey: String): String {
        if (slotKey == ScheduleUtils.SLOT_AS_NEEDED) return "As needed"
        val time = ScheduleUtils.parseSlotKey(slotKey) ?: return ""
        return ScheduleUtils.timeLabel(time)
    }

    private fun truncate(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"

    private fun row(vararg values: Any?): String = values.joinToString(",") { escapeCsv(it?.toString() ?: "") }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }
}
