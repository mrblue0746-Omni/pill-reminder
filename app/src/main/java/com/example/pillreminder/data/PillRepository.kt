package com.example.pillreminder.data

import com.example.pillreminder.util.ScheduleUtils
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Abstraction over the alarm scheduler so the repository can be unit tested on the JVM. */
interface ReminderScheduler {
    fun schedule(pill: Pill)
    fun cancel(pillId: Long)
    fun snooze(pillId: Long, delayMinutes: Int, slotKey: String)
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

    suspend fun getAllPills(): List<Pill> = dao.getAllPills()

    suspend fun getLogsForDate(date: LocalDate): List<DoseLog> =
        dao.getLogsForDate(ScheduleUtils.dateKey(date))

    suspend fun getLog(pillId: Long, dateKey: String, slotKey: String): DoseLog? =
        dao.getLog(pillId, dateKey, slotKey)

    /** Convenience overload for single-slot callers / tests; resolves the pill's primary slot. */
    suspend fun getLog(pillId: Long, dateKey: String): DoseLog? {
        val pill = dao.getPill(pillId)
        return dao.getLog(pillId, dateKey, defaultSlotKey(pill))
    }

    /** Inserts a new pill (id == 0) or updates an existing one, then (re)schedules its alarms. */
    suspend fun savePill(pill: Pill): Long {
        val times = ScheduleUtils.timesFor(pill)
        val normalized = pill.copy(
            hour = if (pill.asNeeded) pill.hour else times.first().hour,
            minute = if (pill.asNeeded) pill.minute else times.first().minute,
            timesCsv = if (pill.asNeeded) "" else ScheduleUtils.encodeTimes(times)
        )
        val insertedId = dao.upsertPill(normalized)
        val saved = normalized.copy(id = if (pill.id != 0L) pill.id else insertedId)
        if (saved.asNeeded || saved.daysOfWeek == 0) {
            scheduler.cancel(saved.id)
        } else {
            scheduler.schedule(saved)
        }
        return saved.id
    }

    /** Removes the pill, its reminders and its dose history. */
    suspend fun deletePill(pill: Pill) {
        scheduler.cancel(pill.id)
        dao.deleteLogsForPill(pill.id)
        dao.deletePillById(pill.id)
    }

    /**
     * Marks the dose for [date] and [time] (or the pill's first time when omitted) as taken and
     * removes one unit from stock when available. Returns false when this slot was already taken.
     */
    suspend fun takeDose(pill: Pill, date: LocalDate = today(), time: LocalTime? = null): Boolean {
        val key = ScheduleUtils.dateKey(date)
        val slotKey = slotKeyFor(pill, time)
        val existing = dao.getLog(pill.id, key, slotKey)
        if (existing != null && existing.status == DoseLog.STATUS_TAKEN) return false

        val now = clock()
        val scheduledAt = scheduledAtFor(pill, date, time, now)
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
                stockAdjusted = stockAdjusted,
                slotKey = slotKey
            )
        )
        return true
    }

    /** Marks the dose for [date] and [time] as skipped, restoring stock if it had been taken. */
    suspend fun skipDose(pill: Pill, date: LocalDate = today(), time: LocalTime? = null) {
        val key = ScheduleUtils.dateKey(date)
        val slotKey = slotKeyFor(pill, time)
        val existing = dao.getLog(pill.id, key, slotKey)
        if (existing != null && existing.status == DoseLog.STATUS_SKIPPED) return
        if (existing != null && existing.status == DoseLog.STATUS_TAKEN && existing.stockAdjusted) {
            dao.incrementStock(pill.id)
        }
        val now = clock()
        val scheduledAt = scheduledAtFor(pill, date, time, now)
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
                stockAdjusted = false,
                slotKey = slotKey
            )
        )
    }

    /** Removes one slot's log and puts the pill back into stock if it had been taken. */
    suspend fun undoDose(pillId: Long, dateKey: String, slotKey: String? = null) {
        val resolvedSlot = slotKey ?: defaultSlotKey(dao.getPill(pillId))
        val existing = dao.getLog(pillId, dateKey, resolvedSlot)
            ?: (if (slotKey == null) dao.getLogsForPillDate(pillId, dateKey).firstOrNull() else null)
            ?: return
        if (existing.status == DoseLog.STATUS_TAKEN && existing.stockAdjusted) {
            dao.incrementStock(pillId)
        }
        dao.deleteLog(pillId, dateKey, existing.slotKey.ifEmpty { resolvedSlot })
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

        val existingLogKeys = existingLogs.map { Triple(it.pillId, it.dateKey, it.slotKey) }.toMutableSet()
        var logsAdded = 0
        payload.logs.forEach { log ->
            val mappedPillId = idMap[log.pillId] ?: return@forEach
            val key = Triple(mappedPillId, log.dateKey, log.slotKey)
            if (existingLogKeys.add(key)) {
                dao.upsertLog(log.copy(id = 0L, pillId = mappedPillId))
                logsAdded++
            }
        }
        rescheduleAll()
        return BackupImportResult(pillsAdded, pillsUpdated, logsAdded)
    }

    private fun scheduledAtFor(pill: Pill, date: LocalDate, time: LocalTime?, now: Long): Long =
        if (pill.asNeeded) {
            now
        } else {
            ScheduleUtils.scheduledAtMillis(date, time ?: ScheduleUtils.timesFor(pill).first(), zone)
        }

    private fun slotKeyFor(pill: Pill, time: LocalTime?): String =
        if (pill.asNeeded) {
            ScheduleUtils.SLOT_AS_NEEDED
        } else {
            ScheduleUtils.slotKey(time ?: ScheduleUtils.timesFor(pill).first())
        }

    private fun defaultSlotKey(pill: Pill?): String = when {
        pill == null -> ScheduleUtils.slotKey(8, 0)
        pill.asNeeded -> ScheduleUtils.SLOT_AS_NEEDED
        else -> ScheduleUtils.slotKey(ScheduleUtils.timesFor(pill).first())
    }

    private fun sameMedicine(a: Pill, b: Pill): Boolean =
        a.name.trim().equals(b.name.trim(), ignoreCase = true) &&
            a.dosage.trim().equals(b.dosage.trim(), ignoreCase = true) &&
            a.category == b.category &&
            ScheduleUtils.timesFor(a) == ScheduleUtils.timesFor(b) &&
            a.daysOfWeek == b.daysOfWeek &&
            a.asNeeded == b.asNeeded
}
