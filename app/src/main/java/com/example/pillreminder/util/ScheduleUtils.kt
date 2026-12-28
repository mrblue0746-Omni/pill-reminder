package com.example.pillreminder.util

import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure date/time helpers shared by the UI, the repository and the alarm scheduler. */
object ScheduleUtils {
    const val CATEGORY_MORNING = "Morning"
    const val CATEGORY_AFTERNOON = "Afternoon"
    const val CATEGORY_EVENING = "Evening"
    const val CATEGORY_NIGHT = "Night"
    const val CATEGORY_AS_NEEDED = "As Needed"

    val CATEGORIES = listOf(
        CATEGORY_MORNING,
        CATEGORY_AFTERNOON,
        CATEGORY_EVENING,
        CATEGORY_NIGHT,
        CATEGORY_AS_NEEDED
    )

    /** All seven days selected (bit 0 = Monday ... bit 6 = Sunday). */
    const val ALL_DAYS = 0b1111111
    const val WEEKDAYS = 0b0011111
    const val WEEKENDS = 0b1100000

    private val SHORT_DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    fun shortDayLabel(dayIndex: Int): String = SHORT_DAYS[dayIndex]

    fun isScheduledOn(pill: Pill, date: LocalDate): Boolean =
        !pill.asNeeded && (pill.daysOfWeek and dayBit(date.dayOfWeek)) != 0

    fun formatTime12h(hour: Int, minute: Int): String {
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val suffix = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%02d:%02d %s", h12, minute, suffix)
    }

    fun timeLabel(pill: Pill): String = formatTime12h(pill.hour, pill.minute)

    fun slotForHour(hour: Int): String = when (hour) {
        in 5..11 -> CATEGORY_MORNING
        in 12..16 -> CATEGORY_AFTERNOON
        in 17..20 -> CATEGORY_EVENING
        else -> CATEGORY_NIGHT
    }

    /** True when [hour] (0..23) belongs to the time window of [category]. */
    fun isHourInCategory(hour: Int, category: String): Boolean = when (category) {
        CATEGORY_MORNING -> hour in 5..11
        CATEGORY_AFTERNOON -> hour in 12..16
        CATEGORY_EVENING -> hour in 17..20
        CATEGORY_NIGHT -> hour >= 21 || hour <= 4
        else -> true // As Needed has no fixed time
    }

    /** Sensible starting time (hour, minute) when the user picks a scheduled category. */
    fun defaultTimeForCategory(category: String): Pair<Int, Int> = when (category) {
        CATEGORY_MORNING -> 8 to 0
        CATEGORY_AFTERNOON -> 13 to 0
        CATEGORY_EVENING -> 19 to 0
        CATEGORY_NIGHT -> 22 to 0
        else -> 8 to 0
    }

    /** Human-readable allowed time window for a scheduled category, e.g. "9:00 PM – 4:59 AM". */
    fun categoryTimeRangeLabel(category: String): String? = when (category) {
        CATEGORY_MORNING -> "5:00 AM – 11:59 AM"
        CATEGORY_AFTERNOON -> "12:00 PM – 4:59 PM"
        CATEGORY_EVENING -> "5:00 PM – 8:59 PM"
        CATEGORY_NIGHT -> "9:00 PM – 4:59 AM"
        else -> null
    }

    /** A human readable description of the repeat days, e.g. "Every day" or "Mon, Wed, Fri". */
    fun repeatLabel(daysOfWeek: Int, asNeeded: Boolean): String = when {
        asNeeded -> "Only when needed"
        daysOfWeek == ALL_DAYS -> "Every day"
        daysOfWeek == WEEKDAYS -> "Weekdays"
        daysOfWeek == WEEKENDS -> "Weekends"
        daysOfWeek == 0 -> "No days selected"
        else -> (0..6).filter { (daysOfWeek shr it) and 1 == 1 }.joinToString(", ") { SHORT_DAYS[it] }
    }

    /**
     * Epoch millis of the next time [pill] should ring strictly after [now], or null when the
     * medication has no schedule (as-needed or no days selected).
     */
    fun nextTriggerMillis(pill: Pill, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (pill.asNeeded || pill.daysOfWeek == 0) return null
        val today = now.toLocalDate()
        for (offset in 0..7) {
            val date = today.plusDays(offset.toLong())
            if (!isScheduledOn(pill, date)) continue
            val candidate = date.atTime(pill.hour, pill.minute)
            if (candidate.isAfter(now)) {
                return candidate.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return null
    }

    fun dateKey(date: LocalDate): String = date.toString()

    fun dateKeyOf(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toString()

    fun scheduledAtMillis(date: LocalDate, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    fun createdOnDate(pill: Pill, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(pill.createdAt).atZone(zone).toLocalDate()

    /** e.g. "Mon, 28 Dec" */
    fun formatFriendlyDate(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))

    /** e.g. "8:05 AM" for an epoch timestamp. */
    fun formatClockTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
            .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
}

data class AdherenceDay(val date: LocalDate, val taken: Int, val expected: Int)

data class AdherenceSummary(
    val days: List<AdherenceDay>,
    val taken: Int,
    val expected: Int
) {
    /** Percentage 0..100, or null when nothing was scheduled in the window. */
    val percent: Int?
        get() = if (expected == 0) null else ((taken * 100) + expected / 2) / expected
}

/**
 * Works out how many scheduled doses were expected and how many were taken for each day in the
 * window ending on [endDate]. Pills only count from the day they were added onward.
 */
fun computeAdherence(
    pills: List<Pill>,
    logs: List<DoseLog>,
    endDate: LocalDate,
    dayCount: Int = 7,
    zone: ZoneId = ZoneId.systemDefault()
): AdherenceSummary {
    val takenKeys = logs
        .filter { it.status == DoseLog.STATUS_TAKEN }
        .map { it.pillId to it.dateKey }
        .toSet()
    val days = (dayCount - 1 downTo 0).map { back ->
        val date = endDate.minusDays(back.toLong())
        val key = date.toString()
        var expected = 0
        var taken = 0
        pills.forEach { pill ->
            if (ScheduleUtils.isScheduledOn(pill, date) && !date.isBefore(ScheduleUtils.createdOnDate(pill, zone))) {
                expected++
                if ((pill.id to key) in takenKeys) taken++
            }
        }
        AdherenceDay(date, taken, expected)
    }
    return AdherenceSummary(days, days.sumOf { it.taken }, days.sumOf { it.expected })
}
