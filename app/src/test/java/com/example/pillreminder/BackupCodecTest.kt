package com.example.pillreminder

import com.example.pillreminder.data.BackupCodec
import com.example.pillreminder.data.BackupException
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupCodecTest {
    private val pill = Pill(
        id = 7,
        name = "Vitamin D",
        dosage = "1 tablet",
        category = "Morning",
        hour = 8,
        minute = 15,
        daysOfWeek = 0b0011111,
        stock = 12,
        lowStockThreshold = 4,
        notes = "With food",
        createdAt = 1_700_000_000_000L
    )
    private val log = DoseLog(
        id = 3,
        pillId = 7,
        pillName = "Vitamin D",
        dosage = "1 tablet",
        dateKey = "2026-12-28",
        scheduledAt = 1_700_000_100_000L,
        loggedAt = 1_700_000_200_000L,
        status = DoseLog.STATUS_TAKEN,
        stockAdjusted = true,
        slotKey = "08:15"
    )

    @Test
    fun plainBackupRoundTrips() {
        val encoded = BackupCodec.encode(listOf(pill), listOf(log), password = null)
        assertFalse(encoded.contains("\"encrypted\": true"))

        val decoded = BackupCodec.decode(encoded, password = null)
        assertEquals(listOf(pill), decoded.pills)
        assertEquals(listOf(log), decoded.logs)
    }

    @Test
    fun encryptedBackupHidesContentsAndRoundTrips() {
        val encoded = BackupCodec.encode(listOf(pill), listOf(log), password = "correct horse")
        assertTrue(encoded.contains("\"encrypted\": true"))
        assertFalse(encoded.contains("Vitamin D"))

        val decoded = BackupCodec.decode(encoded, password = "correct horse")
        assertEquals(listOf(pill), decoded.pills)
        assertEquals(listOf(log), decoded.logs)
    }

    @Test
    fun wrongPasswordOrMissingPasswordFails() {
        val encoded = BackupCodec.encode(listOf(pill), listOf(log), password = "correct horse")

        assertTrue(runCatching { BackupCodec.decode(encoded, password = null) }.exceptionOrNull() is BackupException)
        assertTrue(runCatching { BackupCodec.decode(encoded, password = "wrong") }.exceptionOrNull() is BackupException)
        assertTrue(runCatching { BackupCodec.decode("not json", password = null) }.exceptionOrNull() is BackupException)
    }

    @Test
    fun multiTimePillAndSlotKeysRoundTrip() {
        val twiceDaily = pill.copy(timesCsv = "08:00,20:00", hour = 8, minute = 0)
        val eveningLog = log.copy(slotKey = "20:00", dateKey = "2026-12-28")
        val encoded = BackupCodec.encode(listOf(twiceDaily), listOf(log.copy(slotKey = "08:00"), eveningLog), null)

        val decoded = BackupCodec.decode(encoded, null)
        assertEquals("08:00,20:00", decoded.pills.single().timesCsv)
        assertEquals(setOf("08:00", "20:00"), decoded.logs.map { it.slotKey }.toSet())
    }

    @Test
    fun legacyPayloadWithoutSlotKeyFallsBackToPillPrimaryTime() {
        val legacyJson = """
            {
              "format": "pillreminder-backup",
              "version": 1,
              "encrypted": false,
              "payload": {
                "exportedAt": 1700000000000,
                "pills": [
                  {
                    "id": 5,
                    "name": "Aspirin",
                    "dosage": "1 tablet",
                    "category": "Morning",
                    "hour": 9,
                    "minute": 30,
                    "daysOfWeek": 127,
                    "asNeeded": false,
                    "stock": 10,
                    "lowStockThreshold": 5,
                    "notes": "",
                    "createdAt": 1600000000000
                  }
                ],
                "logs": [
                  {
                    "id": 8,
                    "pillId": 5,
                    "pillName": "Aspirin",
                    "dosage": "1 tablet",
                    "dateKey": "2026-12-28",
                    "scheduledAt": 1700000000000,
                    "loggedAt": 1700000000000,
                    "status": "TAKEN",
                    "stockAdjusted": true
                  }
                ]
              }
            }
        """.trimIndent()

        val decoded = BackupCodec.decode(legacyJson, null)
        assertEquals("", decoded.pills.single().timesCsv)
        assertEquals("09:30", decoded.logs.single().slotKey)
    }
}
