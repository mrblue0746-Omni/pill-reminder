package com.omnipill.app.report

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.omnipill.app.R
import com.omnipill.app.data.DoseLog
import com.omnipill.app.data.Pill
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Writes CSV/PDF reports to the app cache and opens Android's share sheet. No network used. */
object ReportSharer {
    const val MIME_CSV = "text/csv"
    const val MIME_PDF = "application/pdf"
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)

    fun shareCsv(
        context: Context,
        pills: List<Pill>,
        logs: List<DoseLog>,
        endDate: LocalDate,
        dayCount: Int = AdherenceReport.DEFAULT_DAYS
    ): File {
        val data = AdherenceReport.build(pills, logs, endDate, dayCount)
        val bytes = AdherenceReport.toCsv(data).toByteArray(Charsets.UTF_8)
        val file = writeReport(context, "pill-reminder-adherence-${stamp(endDate)}.csv", bytes)
        shareFile(
            context,
            file,
            MIME_CSV,
            context.getString(R.string.report_share_subject),
            context.getString(R.string.report_share_chooser)
        )
        return file
    }

    fun sharePdf(
        context: Context,
        pills: List<Pill>,
        logs: List<DoseLog>,
        endDate: LocalDate,
        dayCount: Int = AdherenceReport.DEFAULT_DAYS
    ): File {
        val data = AdherenceReport.build(pills, logs, endDate, dayCount)
        val bytes = AdherenceReport.toPdf(data)
        val file = writeReport(context, "pill-reminder-adherence-${stamp(endDate)}.pdf", bytes)
        shareFile(
            context,
            file,
            MIME_PDF,
            context.getString(R.string.report_share_subject),
            context.getString(R.string.report_share_chooser)
        )
        return file
    }

    internal fun writeReport(context: Context, fileName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        return File(dir, fileName).apply { writeBytes(bytes) }
    }

    private fun shareFile(
        context: Context,
        file: File,
        mimeType: String,
        subject: String,
        chooserTitle: String
    ) {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun stamp(date: LocalDate): String = date.format(STAMP)
}
