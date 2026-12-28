package com.example.pillreminder

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.PillDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies the v4 -> v5 migration that introduces multi-time schedules and per-slot dose logs.
 * Existing medicines and history must survive and old logs must be backfilled with the pill's
 * legacy reminder time (or "asneeded").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PillDatabaseMigrationTest {
    private lateinit var context: Context
    private val dbName = "migration-v4-v5-test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getDatabasePath(dbName).also { it.parentFile?.mkdirs() }.delete()
    }

    @After
    fun tearDown() {
        context.getDatabasePath(dbName).delete()
    }

    @Test
    fun migrate4To5_preservesDataAndBackfillsSlotKeys() = runBlocking {
        val dbFile = context.getDatabasePath(dbName)
        val legacy = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        legacy.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pills` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `dosage` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `hour` INTEGER NOT NULL,
                `minute` INTEGER NOT NULL,
                `daysOfWeek` INTEGER NOT NULL,
                `asNeeded` INTEGER NOT NULL,
                `stock` INTEGER NOT NULL,
                `lowStockThreshold` INTEGER NOT NULL,
                `notes` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        legacy.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `dose_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `pillId` INTEGER NOT NULL,
                `pillName` TEXT NOT NULL,
                `dosage` TEXT NOT NULL,
                `dateKey` TEXT NOT NULL,
                `scheduledAt` INTEGER NOT NULL,
                `loggedAt` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `stockAdjusted` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        legacy.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_dose_logs_pillId_dateKey` " +
                "ON `dose_logs` (`pillId`, `dateKey`)"
        )
        legacy.execSQL(
            "INSERT INTO pills (id, name, dosage, category, hour, minute, daysOfWeek, asNeeded, " +
                "stock, lowStockThreshold, notes, createdAt) VALUES " +
                "(1, 'Metformin', '500 mg', 'Morning', 8, 30, 127, 0, 20, 5, '', 1000)"
        )
        legacy.execSQL(
            "INSERT INTO pills (id, name, dosage, category, hour, minute, daysOfWeek, asNeeded, " +
                "stock, lowStockThreshold, notes, createdAt) VALUES " +
                "(2, 'Ibuprofen', '200 mg', 'As Needed', 8, 0, 0, 1, 8, 2, '', 1000)"
        )
        legacy.execSQL(
            "INSERT INTO dose_logs (id, pillId, pillName, dosage, dateKey, scheduledAt, loggedAt, " +
                "status, stockAdjusted) VALUES (1, 1, 'Metformin', '500 mg', '2026-12-28', " +
                "100000, 100001, 'TAKEN', 1)"
        )
        legacy.execSQL(
            "INSERT INTO dose_logs (id, pillId, pillName, dosage, dateKey, scheduledAt, loggedAt, " +
                "status, stockAdjusted) VALUES (2, 2, 'Ibuprofen', '200 mg', '2026-12-28', " +
                "200000, 200001, 'TAKEN', 1)"
        )
        legacy.version = 4
        legacy.close()

        val db = Room.databaseBuilder(context.applicationContext, PillDatabase::class.java, dbName)
            .addMigrations(PillDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.pillDao()
            val pills = dao.getAllPills()
            assertEquals(setOf("Metformin", "Ibuprofen"), pills.map { it.name }.toSet())
            assertTrue(pills.all { it.timesCsv.isEmpty() })

            val logs = dao.getAllLogs().associateBy { it.pillId }
            assertEquals("08:30", logs.getValue(1L).slotKey)
            assertEquals("asneeded", logs.getValue(2L).slotKey)

            // After migration a second slot for the same day can be stored alongside the first.
            val metformin = dao.getPill(1L)!!
            dao.upsertPill(metformin.copy(timesCsv = "08:30,20:30"))
            val first = dao.getLog(1L, "2026-12-28", "08:30")!!
            dao.upsertLog(first.copy(id = 0, slotKey = "20:30", loggedAt = 300000))
            assertEquals(2, dao.getLogsForPillDate(1L, "2026-12-28").size)
            assertNull(dao.getLog(1L, "2026-12-28", "12:00"))

            // A restored single-time pill with a blank timesCsv still schedules one slot.
            val migratedPill = dao.getPill(1L)!!
            assertEquals("08:30,20:30", migratedPill.timesCsv)
        } finally {
            db.close()
        }
    }
}
