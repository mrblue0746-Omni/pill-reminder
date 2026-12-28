package com.example.pillreminder.data

import com.example.pillreminder.util.ScheduleUtils
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Abstraction over the alarm scheduler so the repository can be unit tested on the JVM. */
interface ReminderScheduler {
    fun schedule(pill: Pill)
    fun cancel(pillId: Long)
    fun snooze(pillId: Long, delayMinutes: Int)
}

/**
 * Single source of truth for medication, stock and dose-log updates. Used both by the UI
 * (through the ViewModel) and by the reminder broadcast receivers.
 */
class PillRepository(
    private val dao: PillDao,
    private val scheduler: ReminderScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault()
) {
    fun observePills(): Flow<List<Pill>> = dao.observePills()

    fun observeLogsForDate(dateKey: String): Flow<List<DoseLog>> = dao.observeLogsForDate(dateKey)

    fun observeRecentLogs(limit: Int = 100): Flow<List<DoseLog>> = dao.observeRecentLogs(limit)

    fun observeAllLogs(): Flow<List<DoseLog>> = dao.observeAllLogs()

    fun observeLogsSince(minDateKey: String): Flow<List<DoseLog>> = dao.observeLogsSince(minDateKey)

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()

    fun nowMillis(): Long = clock()

    suspend fun getPill(pillId: Long): Pill? = dao.getPill(pillId)

    suspend fun getLog(pillId: Long, dateKey: String): DoseLog? = dao.getLog(pillId, dateKey)

    /** Inserts a new pill (id == 0) or updates an existing one, then (re)schedules its alarm. */
    suspend fun savePill(pill: Pill): Long {
        val insertedId = dao.upsertPill(pill)
        val saved = pill.copy(id = if (pill.id != 0L) pill.id else insertedId)
        if (saved.asNeeded || saved.daysOfWeek == 0) {
            scheduler.cancel(saved.id)
        } else {
            scheduler.schedule(saved)
        }
        return saved.id
    }

    /** Removes the pill, its reminder and its dose history. */
    suspend fun deletePill(pill: Pill) {
        scheduler.cancel(pill.id)
        dao.deleteLogsForPill(pill.id)
        dao.deletePillById(pill.id)
    }

    /**
     * Marks the dose for [date] as taken and removes one unit from stock when available.
     * Returns false when the dose was already marked as taken (safe to call repeatedly, e.g.
     * from the notification action and the app at the same time).
     */
    suspend fun takeDose(pill: Pill, date: LocalDate = today()): Boolean {
        val key = ScheduleUtils.dateKey(date)
        val existing = dao.getLog(pill.id, key)
        if (existing != null && existing.status == DoseLog.STATUS_TAKEN) return false

        val now = clock()
        val scheduledAt = if (pill.asNeeded) {
            now
        } else {
            ScheduleUtils.scheduledAtMillis(date, pill.hour, pill.minute, zone)
        }
        val stockAdjusted = dao.decrementStock(pill.id) > 0
        dao.upsertLog(
            DoseLog(
                id = existing?.id ?: 0,
                pillId = pill.id,
                pillName = pill.name,
                dosage = pill.dosage,
                dateKey = key,
                scheduledAt = scheduledAt,
                loggedAt = now,
                status = DoseLog.STATUS_TAKEN,
                stockAdjusted = stockAdjusted
            )
        )
        return true
    }

    /** Marks the dose for [date] as skipped, restoring stock if it had been marked taken. */
    suspend fun skipDose(pill: Pill, date: LocalDate = today()) {
        val key = ScheduleUtils.dateKey(date)
        val existing = dao.getLog(pill.id, key)
        if (existing != null && existing.status == DoseLog.STATUS_SKIPPED) return
        if (existing != null && existing.status == DoseLog.STATUS_TAKEN && existing.stockAdjusted) {
            dao.incrementStock(pill.id)
        }
        val now = clock()
        val scheduledAt = if (pill.asNeeded) {
            now
        } else {
            ScheduleUtils.scheduledAtMillis(date, pill.hour, pill.minute, zone)
        }
        dao.upsertLog(
            DoseLog(
                id = existing?.id ?: 0,
                pillId = pill.id,
                pillName = pill.name,
                dosage = pill.dosage,
                dateKey = key,
                scheduledAt = scheduledAt,
                loggedAt = now,
                status = DoseLog.STATUS_SKIPPED,
                stockAdjusted = false
            )
        )
    }

    /** Removes today's log for the pill and puts the pill back into stock if it was taken. */
    suspend fun undoDose(pillId: Long, dateKey: String) {
        val existing = dao.getLog(pillId, dateKey) ?: return
        if (existing.status == DoseLog.STATUS_TAKEN && existing.stockAdjusted) {
            dao.incrementStock(pillId)
        }
        dao.deleteLog(pillId, dateKey)
    }

    suspend fun refill(pillId: Long, amount: Int) {
        if (amount > 0) dao.addStock(pillId, amount)
    }

    /** Re-registers every alarm. Called on app start, after reboot and after clock changes. */
    suspend fun rescheduleAll() {
        dao.getAllPills().forEach { pill ->
            if (pill.asNeeded || pill.daysOfWeek == 0) scheduler.cancel(pill.id) else scheduler.schedule(pill)
        }
    }

    /** Serialises all medicines and dose logs into a plain or password-encrypted backup string. */
    suspend fun exportBackup(password: String? = null): String =
        BackupCodec.encode(dao.getAllPills(), dao.getAllLogs(), password)

    /**
     * Restores a backup. When [merge] is false local data is replaced in one transaction.
     * When [merge] is true matching medicines are reused and duplicate dose logs are skipped.
     */
    suspend fun importBackup(text: String, password: String? = null, merge: Boolean = false): BackupImportResult {
        val payload = BackupCodec.decode(text, password)
        if (!merge) {
            dao.getAllPills().forEach { scheduler.cancel(it.id) }
            dao.replaceAllData(payload.pills, payload.logs)
            rescheduleAll()
            return BackupImportResult(
                pillsAdded = payload.pills.size,
                pillsUpdated = 0,
                logsAdded = payload.logs.size
            )
        }

        val existingPills = dao.getAllPills().toMutableList()
        val existingLogs = dao.getAllLogs()
        val idMap = mutableMapOf<Long, Long>()
        var pillsAdded = 0
        var pillsUpdated = 0
        payload.pills.forEach { incoming ->
            val match = existingPills.firstOrNull { sameMedicine(it, incoming) }
            if (match != null) {
                idMap[incoming.id] = match.id
                pillsUpdated++
            } else {
                val newId = dao.upsertPill(incoming.copy(id = 0L))
                idMap[incoming.id] = newId
                existingPills.add(incoming.copy(id = newId))
                pillsAdded++
            }
        }

        val existingLogKeys = existingLogs.map { it.pillId to it.dateKey }.toMutableSet()
        var logsAdded = 0
        payload.logs.forEach { log ->
            val mappedPillId = idMap[log.pillId] ?: return@forEach
            val key = mappedPillId to log.dateKey
            if (existingLogKeys.add(key)) {
                dao.upsertLog(log.copy(id = 0L, pillId = mappedPillId))
                logsAdded++
            }
        }
        rescheduleAll()
        return BackupImportResult(pillsAdded, pillsUpdated, logsAdded)
    }

    private fun sameMedicine(a: Pill, b: Pill): Boolean =
        a.name.trim().equals(b.name.trim(), ignoreCase = true) &&
            a.dosage.trim().equals(b.dosage.trim(), ignoreCase = true) &&
            a.category == b.category &&
            a.hour == b.hour &&
            a.minute == b.minute &&
            a.daysOfWeek == b.daysOfWeek &&
            a.asNeeded == b.asNeeded
}
