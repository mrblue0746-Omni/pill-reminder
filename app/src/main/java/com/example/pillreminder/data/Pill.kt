package com.example.pillreminder.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A medication the user wants to track.
 *
 * [hour]/[minute] and [daysOfWeek] are ignored when [asNeeded] is true.
 * [daysOfWeek] is a bitmask where bit 0 = Monday ... bit 6 = Sunday.
 */
@Entity(tableName = "pills")
data class Pill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dosage: String = "",
    val category: String = "Morning",
    val hour: Int = 8,
    val minute: Int = 0,
    val daysOfWeek: Int = 0b1111111,
    val asNeeded: Boolean = false,
    val stock: Int = 30,
    val lowStockThreshold: Int = 5,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** A record of a single scheduled (or as-needed) dose being taken or skipped. */
@Entity(
    tableName = "dose_logs",
    indices = [Index(value = ["pillId", "dateKey"], unique = true)]
)
data class DoseLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pillId: Long,
    val pillName: String,
    val dosage: String = "",
    /** ISO local date, e.g. "2026-12-28". One log per pill per day. */
    val dateKey: String,
    /** Epoch millis of the scheduled dose time (or the log time for as-needed meds). */
    val scheduledAt: Long,
    /** Epoch millis of when the user actually acted on the dose. */
    val loggedAt: Long,
    /** [STATUS_TAKEN] or [STATUS_SKIPPED]. */
    val status: String,
    /** True when this log caused one unit to be removed from stock. */
    val stockAdjusted: Boolean = false
) {
    companion object {
        const val STATUS_TAKEN = "TAKEN"
        const val STATUS_SKIPPED = "SKIPPED"
    }
}
