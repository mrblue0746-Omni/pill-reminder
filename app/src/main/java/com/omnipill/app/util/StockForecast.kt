package com.omnipill.app.util

import android.content.Context
import com.omnipill.app.R
import com.omnipill.app.data.Pill
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Forecast of how long a medicine's current stock will last. */
data class RefillForecast(
    /** Average number of doses used per calendar day, e.g. 1.0 for once daily, 0.86 for Mon/Wed/Fri twice daily. */
    val dailyDoses: Double,
    /** Days from today until the last available dose is used (0 = runs out today), or null when unscheduled. */
    val daysUntilEmpty: Int?,
    /** Date the last dose is expected to be taken, or null when unscheduled. */
    val runOutDate: LocalDate?,
    /** Number of doses scheduled on each scheduled day. */
    val dosesPerScheduledDay: Int
)

/** Pure stock and refill-forecast helpers shared by the UI, notifications and unit tests. */
object StockForecast {
    /** Show/trigger a refill reminder when the forecast says this many days (or fewer) remain. */
    const val REFILL_LEAD_DAYS = 3

    /** Long enough to cover several years of even a weekly schedule. */
    private const val MAX_FORECAST_DAYS = 731

    fun dosesPerScheduledDay(pill: Pill): Int =
        if (pill.asNeeded || pill.daysOfWeek == 0) 0 else ScheduleUtils.timesFor(pill).size

    fun averageDailyDoses(pill: Pill): Double {
        if (pill.asNeeded || pill.daysOfWeek == 0) return 0.0
        val daysPerWeek = Integer.bitCount(pill.daysOfWeek and ScheduleUtils.ALL_DAYS)
        return daysPerWeek * dosesPerScheduledDay(pill) / 7.0
    }

    /**
     * Simulates scheduled doses day by day from [fromDate]. Returns the number of days after
     * [fromDate] on which the last available dose is used (0 = today), or null when the medicine
     * has no recurring schedule (as-needed or no days selected).
     */
    fun daysUntilEmpty(pill: Pill, stock: Int, fromDate: LocalDate): Int? {
        if (pill.asNeeded || pill.daysOfWeek == 0) return null
        if (stock <= 0) return 0
        val perDay = dosesPerScheduledDay(pill)
        var remaining = stock
        for (offset in 0..MAX_FORECAST_DAYS) {
            val date = fromDate.plusDays(offset.toLong())
            if (!ScheduleUtils.isScheduledOn(pill, date)) continue
            remaining -= perDay
            if (remaining <= 0) return offset
        }
        return MAX_FORECAST_DAYS
    }

    fun forecast(pill: Pill, today: LocalDate): RefillForecast {
        val days = daysUntilEmpty(pill, pill.stock, today)
        return RefillForecast(
            dailyDoses = averageDailyDoses(pill),
            daysUntilEmpty = days,
            runOutDate = days?.let { today.plusDays(it.toLong()) },
            dosesPerScheduledDay = dosesPerScheduledDay(pill)
        )
    }

    /**
     * True when the medicine needs a refill now: stock is at or below the low-stock level, or the
     * schedule forecast shows it running out within [REFILL_LEAD_DAYS] days.
     */
    fun needsRefill(pill: Pill, today: LocalDate): Boolean {
        if (pill.stock <= 0) return true
        if (pill.stock <= pill.lowStockThreshold) return true
        if (pill.asNeeded || pill.daysOfWeek == 0) return false
        val days = daysUntilEmpty(pill, pill.stock, today) ?: return false
        return days <= REFILL_LEAD_DAYS
    }

    /** Short forecast label for UI cards, or null for as-needed / unscheduled medicines. */
    fun forecastLabel(pill: Pill, today: LocalDate): String? {
        if (pill.asNeeded || pill.daysOfWeek == 0) return null
        if (pill.stock <= 0) return "Refill now"
        val days = daysUntilEmpty(pill, pill.stock, today) ?: return null
        return when (days) {
            0 -> "Runs out today"
            1 -> "Runs out tomorrow"
            else -> {
                val date = today.plusDays(days.toLong())
                "Runs out in $days days (${ScheduleUtils.formatFriendlyDate(date)})"
            }
        }
    }

    /** Text for the refill notification body. */
    fun refillAlertText(pill: Pill, today: LocalDate): String {
        val stockPart = when {
            pill.stock <= 0 -> "Out of stock"
            pill.stock <= pill.lowStockThreshold -> "Only ${pill.stock} left"
            else -> "${pill.stock} left"
        }
        val forecast = forecastLabel(pill, today)
        return if (forecast == null) stockPart else "$stockPart — $forecast"
    }

    /** Localized version of [forecastLabel] for UI and notifications. */
    fun forecastLabel(context: Context, pill: Pill, today: LocalDate): String? {
        if (pill.asNeeded || pill.daysOfWeek == 0) return null
        if (pill.stock <= 0) return context.getString(R.string.forecast_refill_now)
        val days = daysUntilEmpty(pill, pill.stock, today) ?: return null
        return when (days) {
            0 -> context.getString(R.string.forecast_runs_out_today)
            1 -> context.getString(R.string.forecast_runs_out_tomorrow)
            else -> {
                val date = today.plusDays(days.toLong())
                context.getString(
                    R.string.forecast_runs_out_in,
                    days,
                    ScheduleUtils.formatFriendlyDate(date)
                )
            }
        }
    }

    /** Localized version of [refillAlertText] for notifications. */
    fun refillAlertText(context: Context, pill: Pill, today: LocalDate): String {
        val stockPart = when {
            pill.stock <= 0 -> context.getString(R.string.refill_alert_out_of_stock)
            pill.stock <= pill.lowStockThreshold ->
                context.getString(R.string.refill_alert_only_left, pill.stock)
            else -> context.getString(R.string.refill_alert_left, pill.stock)
        }
        val forecast = forecastLabel(context, pill, today)
        return if (forecast == null) stockPart
        else context.getString(R.string.refill_alert_combined, stockPart, forecast)
    }

    /**
     * Epoch millis of the next daily 9:00 AM check strictly after [now], used to schedule the
     * once-a-day refill reminder job.
     */
    fun nextDailyCheckMillis(
        now: LocalDateTime,
        hour: Int = 9,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val todayTarget = now.toLocalDate().atTime(hour.coerceIn(0, 23), 0)
        val next = if (todayTarget.isAfter(now)) todayTarget else todayTarget.plusDays(1)
        return next.atZone(zone).toInstant().toEpochMilli()
    }
}
