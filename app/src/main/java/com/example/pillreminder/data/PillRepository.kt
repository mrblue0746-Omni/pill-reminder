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
}
