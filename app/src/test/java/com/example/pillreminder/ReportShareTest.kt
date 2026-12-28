package com.example.pillreminder

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.report.AdherenceReport
import com.example.pillreminder.report.ReportSharer
import com.example.pillreminder.util.ScheduleUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class ReportShareTest {
    private val app: android.app.Application = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.of(2026, 12, 28)

    @Before
    fun clearFileProviderCache() {
        // Robolectric gives each test method a new temp data dir, but FileProvider caches roots statically.
        val field = FileProvider::class.java.getDeclaredField("sCache")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (field.get(null) as MutableMap<Any, Any>).clear()
    }

    private fun seed(): Pair<List<Pill>, List<DoseLog>> {
        val pill = Pill(
            id = 1,
            name = "Vitamin D",
            dosage = "1 tablet",
            category = ScheduleUtils.CATEGORY_MORNING,
            hour = 8,
            minute = 0,
            stock = 20,
            createdAt = 1_700_000_000_000L
        )
        val log = DoseLog(
            pillId = 1,
            pillName = "Vitamin D",
            dosage = "1 tablet",
            dateKey = today.toString(),
            scheduledAt = today.atTime(8, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
            loggedAt = today.atTime(8, 5).toInstant(ZoneOffset.UTC).toEpochMilli(),
            status = DoseLog.STATUS_TAKEN,
            slotKey = "08:00"
        )
        return listOf(pill) to listOf(log)
    }

    @Test
    fun shareCsvWritesCacheFileAndStartsChooser() {
        val (pills, logs) = seed()
        val file = ReportSharer.shareCsv(app, pills, logs, today, dayCount = 7)

        assertTrue(file.exists())
        assertEquals("pill-reminder-adherence-20261228.csv", file.name)
        assertEquals(File(app.cacheDir, "reports"), file.parentFile)
        val content = file.readText()
        assertTrue(content.contains("Pill Reminder adherence report"))
        assertTrue(content.contains("Vitamin D,1 tablet,08:00 AM,taken"))

        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        @Suppress("DEPRECATION")
        val send = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(ReportSharer.MIME_CSV, send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals("com.example.pillreminder.fileprovider", uri.authority)
    }

    @Test
    fun sharePdfWritesValidPdfAndUsesPdfMimeType() {
        val (pills, logs) = seed()
        val file = ReportSharer.sharePdf(app, pills, logs, today, dayCount = 30)

        assertTrue(file.exists())
        assertTrue(file.name.endsWith(".pdf"))
        val text = file.readText(Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4"))
        assertTrue(text.contains("Adherence report"))

        val started = shadowOf(app).nextStartedActivity
        @Suppress("DEPRECATION")
        val send = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(ReportSharer.MIME_PDF, send.type)
    }

    @Test
    fun sharedCsvMatchesGeneratorOutput() {
        val (pills, logs) = seed()
        val expected = AdherenceReport.toCsv(
            AdherenceReport.build(pills, logs, today, dayCount = 7)
        )
        val file = ReportSharer.shareCsv(app, pills, logs, today, dayCount = 7)
        assertEquals(expected, file.readText())
    }
}
