package com.example.pillreminder.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PillDao {
    @Query("SELECT * FROM pills ORDER BY hour ASC, minute ASC, name COLLATE NOCASE ASC")
    fun observePills(): Flow<List<Pill>>

    @Query("SELECT * FROM pills ORDER BY hour ASC, minute ASC, name COLLATE NOCASE ASC")
    suspend fun getAllPills(): List<Pill>

    @Query("SELECT * FROM pills WHERE id = :pillId LIMIT 1")
    suspend fun getPill(pillId: Long): Pill?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPill(pill: Pill): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPills(pills: List<Pill>)

    @Query("DELETE FROM pills WHERE id = :pillId")
    suspend fun deletePillById(pillId: Long)

    @Query("DELETE FROM pills")
    suspend fun deleteAllPills()

    @Query("UPDATE pills SET stock = stock - 1 WHERE id = :pillId AND stock > 0")
    suspend fun decrementStock(pillId: Long): Int

    @Query("UPDATE pills SET stock = stock + 1 WHERE id = :pillId")
    suspend fun incrementStock(pillId: Long)

    @Query("UPDATE pills SET stock = stock + :amount WHERE id = :pillId AND :amount > 0")
    suspend fun addStock(pillId: Long, amount: Int)

    @Query("SELECT * FROM dose_logs WHERE dateKey = :dateKey ORDER BY loggedAt DESC")
    fun observeLogsForDate(dateKey: String): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs ORDER BY loggedAt DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs ORDER BY loggedAt DESC")
    fun observeAllLogs(): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs ORDER BY loggedAt DESC")
    suspend fun getAllLogs(): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE dateKey = :dateKey")
    suspend fun getLogsForDate(dateKey: String): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE dateKey >= :minDateKey ORDER BY loggedAt DESC")
    fun observeLogsSince(minDateKey: String): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs WHERE pillId = :pillId AND dateKey = :dateKey AND slotKey = :slotKey LIMIT 1")
    suspend fun getLog(pillId: Long, dateKey: String, slotKey: String): DoseLog?

    @Query("SELECT * FROM dose_logs WHERE pillId = :pillId AND dateKey = :dateKey")
    suspend fun getLogsForPillDate(pillId: Long, dateKey: String): List<DoseLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(log: DoseLog): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLogs(logs: List<DoseLog>)

    @Query("DELETE FROM dose_logs WHERE pillId = :pillId AND dateKey = :dateKey AND slotKey = :slotKey")
    suspend fun deleteLog(pillId: Long, dateKey: String, slotKey: String)

    @Query("DELETE FROM dose_logs WHERE pillId = :pillId")
    suspend fun deleteLogsForPill(pillId: Long)

    @Query("DELETE FROM dose_logs")
    suspend fun deleteAllLogs()

    /** Replaces all local pills and dose history in one transaction (used by restore). */
    @Transaction
    suspend fun replaceAllData(pills: List<Pill>, logs: List<DoseLog>) {
        deleteAllLogs()
        deleteAllPills()
        insertPills(pills)
        insertLogs(logs)
    }
}
