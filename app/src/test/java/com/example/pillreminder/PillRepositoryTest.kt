package com.example.pillreminder

import com.example.pillreminder.data.BackupCodec
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.data.PillDao
import com.example.pillreminder.data.PillRepository
import com.example.pillreminder.data.ReminderScheduler
import com.example.pillreminder.util.ScheduleUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** In-memory PillDao that mimics the Room queries used by PillRepository. */
private class FakePillDao : PillDao {
    private val pills = MutableStateFlow<List<Pill>>(emptyList())
    private val logs = MutableStateFlow<List<DoseLog>>(emptyList())
    private var nextPillId = 1L
    private var nextLogId = 1L

    private fun sortedPills(list: List<Pill>) =
        list.sortedWith(compareBy<Pill> { it.hour }.thenBy { it.minute }.thenBy { it.name.lowercase() })

    override fun observePills(): Flow<List<Pill>> = pills.map { sortedPills(it) }

    override suspend fun getAllPills(): List<Pill> = sortedPills(pills.value)

    override suspend fun getPill(pillId: Long): Pill? = pills.value.firstOrNull { it.id == pillId }

    override suspend fun upsertPill(pill: Pill): Long {
        val id = if (pill.id == 0L) nextPillId++ else pill.id
        val saved = pill.copy(id = id)
        pills.value = pills.value.filterNot { it.id == id } + saved
        return id
    }

    override suspend fun insertPills(pills: List<Pill>) {
        pills.forEach { pill ->
            val id = if (pill.id == 0L) nextPillId++ else pill.id
            this.pills.value = this.pills.value.filterNot { it.id == id } + pill.copy(id = id)
            if (id >= nextPillId) nextPillId = id + 1
        }
    }

    override suspend fun deletePillById(pillId: Long) {
        pills.value = pills.value.filterNot { it.id == pillId }
    }

    override suspend fun deleteAllPills() {
        pills.value = emptyList()
    }

    override suspend fun decrementStock(pillId: Long): Int {
        val pill = pills.value.firstOrNull { it.id == pillId } ?: return 0
        if (pill.stock <= 0) return 0
        pills.value = pills.value.map { if (it.id == pillId) it.copy(stock = it.stock - 1) else it }
        return 1
    }

    override suspend fun incrementStock(pillId: Long) {
        pills.value = pills.value.map { if (it.id == pillId) it.copy(stock = it.stock + 1) else it }
    }

    override suspend fun addStock(pillId: Long, amount: Int) {
        if (amount <= 0) return
        pills.value = pills.value.map { if (it.id == pillId) it.copy(stock = it.stock + amount) else it }
    }

    override fun observeLogsForDate(dateKey: String): Flow<List<DoseLog>> =
        logs.map { list -> list.filter { it.dateKey == dateKey }.sortedByDescending { it.loggedAt } }

    override fun observeRecentLogs(limit: Int): Flow<List<DoseLog>> =
        logs.map { list -> list.sortedByDescending { it.loggedAt }.take(limit) }

    override fun observeAllLogs(): Flow<List<DoseLog>> =
        logs.map { list -> list.sortedByDescending { it.loggedAt } }

    override suspend fun getAllLogs(): List<DoseLog> = logs.value.sortedByDescending { it.loggedAt }

    override suspend fun getLogsForDate(dateKey: String): List<DoseLog> =
        logs.value.filter { it.dateKey == dateKey }

    override fun observeLogsSince(minDateKey: String): Flow<List<DoseLog>> =
        logs.map { list -> list.filter { it.dateKey >= minDateKey }.sortedByDescending { it.loggedAt } }

    override suspend fun getLog(pillId: Long, dateKey: String, slotKey: String): DoseLog? =
        logs.value.firstOrNull {
            it.pillId == pillId && it.dateKey == dateKey && it.slotKey == slotKey
        }

    override suspend fun getLogsForPillDate(pillId: Long, dateKey: String): List<DoseLog> =
        logs.value.filter { it.pillId == pillId && it.dateKey == dateKey }

    override suspend fun upsertLog(log: DoseLog): Long {
        // Emulate the unique (pillId, dateKey, slotKey) index with REPLACE semantics.
        val existing = logs.value.firstOrNull {
            it.pillId == log.pillId && it.dateKey == log.dateKey && it.slotKey == log.slotKey
        }
        val id = when {
            log.id != 0L -> log.id
            existing != null -> existing.id
            else -> nextLogId++
        }
        val saved = log.copy(id = id)
        logs.value = logs.value.filterNot {
            it.id == id ||
                (it.pillId == saved.pillId && it.dateKey == saved.dateKey && it.slotKey == saved.slotKey)
        } + saved
        return id
    }

    override suspend fun insertLogs(logs: List<DoseLog>) {
        logs.forEach { log ->
            val id = if (log.id == 0L) nextLogId++ else log.id
            this.logs.value = this.logs.value.filterNot {
                it.id == id ||
                    (it.pillId == log.pillId && it.dateKey == log.dateKey && it.slotKey == log.slotKey)
            } + log.copy(id = id)
            if (id >= nextLogId) nextLogId = id + 1
        }
    }

    override suspend fun deleteLog(pillId: Long, dateKey: String, slotKey: String) {
        logs.value = logs.value.filterNot {
            it.pillId == pillId && it.dateKey == dateKey && it.slotKey == slotKey
        }
    }

    override suspend fun deleteLogsForPill(pillId: Long) {
        logs.value = logs.value.filterNot { it.pillId == pillId }
    }

    override suspend fun deleteAllLogs() {
        logs.value = emptyList()
    }
}

private class FakeScheduler : ReminderScheduler {
    val scheduled = mutableListOf<Pill>()
    val cancelled = mutableListOf<Long>()
    val snoozed = mutableListOf<Triple<Long, Int, String>>()

    override fun schedule(pill: Pill) {
        scheduled += pill
    }

    override fun cancel(pillId: Long) {
        cancelled += pillId
    }

    override fun snooze(pillId: Long, delayMinutes: Int, slotKey: String) {
        snoozed += Triple(pillId, delayMinutes, slotKey)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PillRepositoryTest {
    private val utc = ZoneId.of("UTC")
    private val now = LocalDateTime.of(2026, 12, 28, 9, 0) // Monday 09:00
    private val nowMillis = now.atZone(utc).toInstant().toEpochMilli()
    private val today = LocalDate.of(2026, 12, 28)

    private lateinit var dao: FakePillDao
    private lateinit var scheduler: FakeScheduler
    private lateinit var repository: PillRepository

    @Before
    fun setUp() {
        dao = FakePillDao()
        scheduler = FakeScheduler()
        repository = PillRepository(dao, scheduler, clock = { nowMillis }, zone = utc)
    }

    private fun newPill(
        name: String = "Aspirin",
        category: String = ScheduleUtils.CATEGORY_MORNING,
        hour: Int = 8,
        minute: Int = 0,
        stock: Int = 10,
        asNeeded: Boolean = false,
        daysOfWeek: Int = ScheduleUtils.ALL_DAYS,
        timesCsv: String = ""
    ) = Pill(
        name = name,
        dosage = "1 tablet",
        category = category,
        hour = hour,
        minute = minute,
        daysOfWeek = daysOfWeek,
        asNeeded = asNeeded,
        stock = stock,
        lowStockThreshold = 3,
        notes = "With food",
        createdAt = nowMillis - 86_400_000L,
        timesCsv = timesCsv
    )

    @Test
    fun savePill_insertsAndSchedulesNewScheduledPill() = runBlocking {
        val id = repository.savePill(newPill())
        assertTrue(id > 0)
        val saved = repository.getPill(id)
        assertNotNull(saved)
        assertEquals("Aspirin", saved!!.name)
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(id, scheduler.scheduled.single().id)
        assertTrue(scheduler.cancelled.isEmpty())
    }

    @Test
    fun savePill_doesNotScheduleAsNeededOrEmptySchedule() = runBlocking {
        val asNeededId = repository.savePill(newPill(name = "Ibuprofen", asNeeded = true))
        val noDaysId = repository.savePill(newPill(name = "None", daysOfWeek = 0))

        assertTrue(scheduler.scheduled.isEmpty())
        assertTrue(scheduler.cancelled.containsAll(listOf(asNeededId, noDaysId)))
    }

    @Test
    fun savePill_updatesExistingPillAndReschedules() = runBlocking {
        val id = repository.savePill(newPill())
        scheduler.scheduled.clear()

        val updated = repository.getPill(id)!!.copy(
            hour = 20,
            stock = 25,
            name = "Aspirin 500",
            timesCsv = "20:00"
        )
        val returnedId = repository.savePill(updated)

        assertEquals(id, returnedId)
        val saved = repository.getPill(id)!!
        assertEquals(20, saved.hour)
        assertEquals(25, saved.stock)
        assertEquals("Aspirin 500", saved.name)
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(20, scheduler.scheduled.single().hour)
    }

    @Test
    fun takeDose_decrementsStockAndCreatesTakenLog() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!

        val taken = repository.takeDose(pill, today)

        assertTrue(taken)
        assertEquals(9, repository.getPill(id)!!.stock)
        val log = repository.getLog(id, "2026-12-28")!!
        assertEquals(DoseLog.STATUS_TAKEN, log.status)
        assertTrue(log.stockAdjusted)
        assertEquals("Aspirin", log.pillName)
        assertEquals("1 tablet", log.dosage)
        assertEquals(nowMillis, log.loggedAt)
        assertEquals(ScheduleUtils.scheduledAtMillis(today, 8, 0, utc), log.scheduledAt)
    }

    @Test
    fun takeDose_twiceIsIdempotent() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!

        assertTrue(repository.takeDose(pill, today))
        assertFalse(repository.takeDose(pill, today))

        assertEquals(9, repository.getPill(id)!!.stock)
        assertEquals(1, repository.observeAllLogs().first().size)
    }

    @Test
    fun takeDose_withoutStock_stillLogsButDoesNotAdjustStock() = runBlocking {
        val id = repository.savePill(newPill(stock = 0))
        val pill = repository.getPill(id)!!

        assertTrue(repository.takeDose(pill, today))

        assertEquals(0, repository.getPill(id)!!.stock)
        val log = repository.getLog(id, "2026-12-28")!!
        assertEquals(DoseLog.STATUS_TAKEN, log.status)
        assertFalse(log.stockAdjusted)

        repository.undoDose(id, "2026-12-28")
        assertEquals(0, repository.getPill(id)!!.stock)
        assertNull(repository.getLog(id, "2026-12-28"))
    }

    @Test
    fun skipDose_doesNotChangeStock() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!

        repository.skipDose(pill, today)

        assertEquals(10, repository.getPill(id)!!.stock)
        val log = repository.getLog(id, "2026-12-28")!!
        assertEquals(DoseLog.STATUS_SKIPPED, log.status)
        assertFalse(log.stockAdjusted)
    }

    @Test
    fun skipDoseAfterTake_restoresStock() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!

        repository.takeDose(pill, today)
        assertEquals(9, repository.getPill(id)!!.stock)

        repository.skipDose(pill, today)
        assertEquals(10, repository.getPill(id)!!.stock)
        val log = repository.getLog(id, "2026-12-28")!!
        assertEquals(DoseLog.STATUS_SKIPPED, log.status)
        assertFalse(log.stockAdjusted)
    }

    @Test
    fun takeDoseAfterSkip_decrementsStockAgain() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!

        repository.skipDose(pill, today)
        assertTrue(repository.takeDose(pill, today))

        assertEquals(9, repository.getPill(id)!!.stock)
        assertEquals(DoseLog.STATUS_TAKEN, repository.getLog(id, "2026-12-28")!!.status)
    }

    @Test
    fun undoDose_afterTake_restoresStockAndRemovesLog() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!

        repository.takeDose(pill, today)
        repository.undoDose(id, "2026-12-28")

        assertEquals(10, repository.getPill(id)!!.stock)
        assertNull(repository.getLog(id, "2026-12-28"))
    }

    @Test
    fun undoDose_withoutLog_doesNothing() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        repository.undoDose(id, "2026-12-28")
        assertEquals(10, repository.getPill(id)!!.stock)
        assertNull(repository.getLog(id, "2026-12-28"))
    }

    @Test
    fun takeDose_forAsNeededPill_logsAtCurrentTime() = runBlocking {
        val id = repository.savePill(newPill(name = "Painkiller", asNeeded = true, stock = 4))
        val pill = repository.getPill(id)!!

        assertTrue(repository.takeDose(pill, today))

        val log = repository.getLog(id, "2026-12-28")!!
        assertEquals(nowMillis, log.scheduledAt)
        assertEquals(nowMillis, log.loggedAt)
        assertEquals(3, repository.getPill(id)!!.stock)
    }

    @Test
    fun takeDose_forExplicitDate_logsOnThatDate() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!
        val yesterday = today.minusDays(1)

        assertTrue(repository.takeDose(pill, yesterday))

        assertEquals(9, repository.getPill(id)!!.stock)
        assertNotNull(repository.getLog(id, "2026-12-27"))
        assertNull(repository.getLog(id, "2026-12-28"))
    }

    @Test
    fun refill_increasesStockAndIgnoresInvalidAmounts() = runBlocking {
        val id = repository.savePill(newPill(stock = 2))

        repository.refill(id, 30)
        assertEquals(32, repository.getPill(id)!!.stock)

        repository.refill(id, 0)
        repository.refill(id, -5)
        assertEquals(32, repository.getPill(id)!!.stock)
    }

    @Test
    fun deletePill_cancelsReminderAndRemovesHistory() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        val pill = repository.getPill(id)!!
        repository.takeDose(pill, today)
        assertNotNull(repository.getLog(id, "2026-12-28"))
        scheduler.cancelled.clear()

        repository.deletePill(pill)

        assertNull(repository.getPill(id))
        assertNull(repository.getLog(id, "2026-12-28"))
        assertEquals(listOf(id), scheduler.cancelled)
    }

    @Test
    fun rescheduleAll_schedulesActivePillsAndCancelsAsNeededOnes() = runBlocking {
        val activeId = repository.savePill(newPill(name = "Active"))
        val asNeededId = repository.savePill(newPill(name = "Needed", asNeeded = true))
        scheduler.scheduled.clear()
        scheduler.cancelled.clear()

        repository.rescheduleAll()

        assertEquals(listOf(activeId), scheduler.scheduled.map { it.id })
        assertEquals(listOf(asNeededId), scheduler.cancelled)
    }

    @Test
    fun today_usesInjectedClockAndZone() {
        assertEquals(today, repository.today())
        assertEquals(nowMillis, repository.nowMillis())
    }

    @Test
    fun exportAndImportBackup_replacesAllDataAndReschedules() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        repository.takeDose(repository.getPill(id)!!, today)
        val backup = repository.exportBackup(password = "secret-pass")

        // Wipe and replace with a different medicine, then restore the encrypted backup.
        repository.deletePill(repository.getPill(id)!!)
        repository.savePill(newPill(name = "Temporary"))
        scheduler.scheduled.clear()
        scheduler.cancelled.clear()

        val result = repository.importBackup(backup, "secret-pass", merge = false)

        assertEquals(1, result.pillsAdded)
        assertEquals(1, result.logsAdded)
        assertEquals(listOf("Aspirin"), repository.observePills().first().map { it.name })
        val restored = repository.observePills().first().single()
        assertEquals(9, restored.stock) // taken dose already decremented stock in backup
        assertNotNull(repository.getLog(restored.id, "2026-12-28"))
        assertEquals(listOf(restored.id), scheduler.scheduled.map { it.id })
    }

    @Test
    fun importBackup_mergeSkipsDuplicatesAndAddsMissing() = runBlocking {
        val id = repository.savePill(newPill(stock = 10))
        repository.takeDose(repository.getPill(id)!!, today)
        val backup = repository.exportBackup()

        val resultSame = repository.importBackup(backup, merge = true)
        assertEquals(0, resultSame.pillsAdded)
        assertEquals(1, resultSame.pillsUpdated)
        assertEquals(0, resultSame.logsAdded)
        assertEquals(1, repository.observeAllLogs().first().size)

        // Merge a backup containing a different medicine plus a log for it.
        val extra = Pill(
            id = 1,
            name = "Vitamin D",
            dosage = "1 tablet",
            category = ScheduleUtils.CATEGORY_MORNING,
            hour = 8,
            minute = 0,
            stock = 5,
            createdAt = nowMillis
        )
        val freshRepo = PillRepository(FakePillDao(), FakeScheduler(), clock = { nowMillis }, zone = utc)
        val extraBackup = BackupCodec.encode(
            listOf(extra),
            listOf(
                DoseLog(
                    pillId = 1,
                    pillName = "Vitamin D",
                    dateKey = "2026-12-28",
                    scheduledAt = nowMillis,
                    loggedAt = nowMillis,
                    status = DoseLog.STATUS_TAKEN,
                    stockAdjusted = true
                )
            ),
            password = null,
            exportedAt = nowMillis
        )
        // Import the original backup + extra into a fresh repo in merge mode.
        val first = freshRepo.importBackup(backup, merge = true)
        assertEquals(1, first.pillsAdded)
        assertEquals(1, first.logsAdded)
        val added = freshRepo.importBackup(extraBackup, merge = true)
        assertEquals(1, added.pillsAdded)
        assertEquals(1, added.logsAdded)
        assertEquals(setOf("Aspirin", "Vitamin D"), freshRepo.observePills().first().map { it.name }.toSet())
        assertEquals(2, freshRepo.observeAllLogs().first().size)
    }

    @Test
    fun importBackup_wrongPasswordFailsWithoutChangingData() = runBlocking {
        val id = repository.savePill(newPill())
        repository.takeDose(repository.getPill(id)!!, today)
        val backup = repository.exportBackup(password = "correct")

        val failure = runCatching { repository.importBackup(backup, password = "wrong", merge = false) }
        assertTrue(failure.isFailure)
        assertEquals(1, repository.observePills().first().size)
        assertEquals(1, repository.observeAllLogs().first().size)
    }

    @Test
    fun savePill_normalizesMultipleDailyTimes() = runBlocking {
        val id = repository.savePill(
            newPill(
                name = "Metformin",
                category = ScheduleUtils.CATEGORY_EVENING,
                timesCsv = " 20:30 ; 08:30, 08:30 "
            )
        )
        val saved = repository.getPill(id)!!
        assertEquals("08:30,20:30", saved.timesCsv)
        assertEquals(8, saved.hour)
        assertEquals(30, saved.minute)
        assertEquals(
            listOf(ScheduleUtils.slotKey(8, 30), ScheduleUtils.slotKey(20, 30)),
            ScheduleUtils.timesFor(saved).map { ScheduleUtils.slotKey(it) }
        )

        // A later single-time edit via hour/minute still produces a valid times list.
        repository.savePill(saved.copy(timesCsv = "", hour = 19, minute = 15))
        val edited = repository.getPill(id)!!
        assertEquals("19:15", edited.timesCsv)
    }

    @Test
    fun takeDose_tracksEachDailyTimeAsItsOwnDoseAndStockUnit() = runBlocking {
        val id = repository.savePill(
            newPill(name = "Metformin", hour = 8, minute = 0, stock = 10, timesCsv = "08:00,20:30")
        )
        val pill = repository.getPill(id)!!

        val morning = java.time.LocalTime.of(8, 0)
        val evening = java.time.LocalTime.of(20, 30)

        assertTrue(repository.takeDose(pill, today, morning))
        assertEquals(9, repository.getPill(id)!!.stock)
        val morningLog = repository.getLog(id, "2026-12-28", "08:00")!!
        assertEquals(DoseLog.STATUS_TAKEN, morningLog.status)
        assertTrue(morningLog.stockAdjusted)
        assertEquals(ScheduleUtils.scheduledAtMillis(today, morning, utc), morningLog.scheduledAt)

        // Taking the same slot again is idempotent and does not touch the other slot.
        assertFalse(repository.takeDose(pill, today, morning))
        assertEquals(9, repository.getPill(id)!!.stock)
        assertNull(repository.getLog(id, "2026-12-28", "20:30"))

        // The evening dose is independent and decrements stock a second time.
        assertTrue(repository.takeDose(pill, today, evening))
        assertEquals(8, repository.getPill(id)!!.stock)
        val eveningLog = repository.getLog(id, "2026-12-28", "20:30")!!
        assertEquals(DoseLog.STATUS_TAKEN, eveningLog.status)
        assertEquals(ScheduleUtils.scheduledAtMillis(today, evening, utc), eveningLog.scheduledAt)
        assertEquals(2, repository.observeAllLogs().first().size)

        // Skipping the evening dose restores one unit but leaves the morning entry untouched.
        repository.skipDose(pill, today, evening)
        assertEquals(9, repository.getPill(id)!!.stock)
        assertEquals(DoseLog.STATUS_SKIPPED, repository.getLog(id, "2026-12-28", "20:30")!!.status)
        assertEquals(DoseLog.STATUS_TAKEN, repository.getLog(id, "2026-12-28", "08:00")!!.status)

        // Undoing one slot only removes that slot's history.
        repository.undoDose(id, "2026-12-28", "20:30")
        assertNull(repository.getLog(id, "2026-12-28", "20:30"))
        assertNotNull(repository.getLog(id, "2026-12-28", "08:00"))
    }

    @Test
    fun undoDose_withoutSlotKeyFallsBackToExistingLogForTheDay() = runBlocking {
        val id = repository.savePill(newPill(hour = 8, minute = 0, stock = 10, timesCsv = "08:00,20:00"))
        val pill = repository.getPill(id)!!
        repository.takeDose(pill, today, java.time.LocalTime.of(20, 0))

        // Legacy callers that do not know the slot can still undo the day's only entry.
        repository.undoDose(id, "2026-12-28")

        assertEquals(10, repository.getPill(id)!!.stock)
        assertTrue(repository.observeAllLogs().first().isEmpty())
    }
}
