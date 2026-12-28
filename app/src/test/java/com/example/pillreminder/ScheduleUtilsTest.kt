package com.example.pillreminder

import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.util.computeAdherence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleUtilsTest {
    private val utc = ZoneId.of("UTC")

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(utc).toInstant().toEpochMilli()

    private fun pill(
        name: String = "Test",
        category: String = ScheduleUtils.CATEGORY_MORNING,
        hour: Int = 8,
        minute: Int = 0,
        daysOfWeek: Int = ScheduleUtils.ALL_DAYS,
        asNeeded: Boolean = false,
        stock: Int = 30,
        createdAt: Long = millis(LocalDateTime.of(2026, 12, 20, 12, 0))
    ) = Pill(
        id = 1,
        name = name,
        dosage = "1 tablet",
        category = category,
        hour = hour,
        minute = minute,
        daysOfWeek = daysOfWeek,
        asNeeded = asNeeded,
        stock = stock,
        createdAt = createdAt
    )

    @Test
    fun formatTime12h_handlesMidnightNoonAndEvening() {
        assertEquals("12:05 AM", ScheduleUtils.formatTime12h(0, 5))
        assertEquals("08:00 AM", ScheduleUtils.formatTime12h(8, 0))
        assertEquals("12:30 PM", ScheduleUtils.formatTime12h(12, 30))
        assertEquals("01:05 PM", ScheduleUtils.formatTime12h(13, 5))
        assertEquals("11:59 PM", ScheduleUtils.formatTime12h(23, 59))
    }

    @Test
    fun slotForHour_mapsHoursToCategories() {
        assertEquals("Morning", ScheduleUtils.slotForHour(5))
        assertEquals("Morning", ScheduleUtils.slotForHour(11))
        assertEquals("Afternoon", ScheduleUtils.slotForHour(12))
        assertEquals("Afternoon", ScheduleUtils.slotForHour(16))
        assertEquals("Evening", ScheduleUtils.slotForHour(17))
        assertEquals("Evening", ScheduleUtils.slotForHour(20))
        assertEquals("Night", ScheduleUtils.slotForHour(21))
        assertEquals("Night", ScheduleUtils.slotForHour(0))
        assertEquals("Night", ScheduleUtils.slotForHour(4))
    }

    @Test
    fun isHourInCategory_restrictsEachSlotToItsTimeWindow() {
        assertTrue(ScheduleUtils.isHourInCategory(5, ScheduleUtils.CATEGORY_MORNING))
        assertTrue(ScheduleUtils.isHourInCategory(11, ScheduleUtils.CATEGORY_MORNING))
        assertFalse(ScheduleUtils.isHourInCategory(4, ScheduleUtils.CATEGORY_MORNING))
        assertFalse(ScheduleUtils.isHourInCategory(12, ScheduleUtils.CATEGORY_MORNING))

        assertTrue(ScheduleUtils.isHourInCategory(12, ScheduleUtils.CATEGORY_AFTERNOON))
        assertTrue(ScheduleUtils.isHourInCategory(16, ScheduleUtils.CATEGORY_AFTERNOON))
        assertFalse(ScheduleUtils.isHourInCategory(11, ScheduleUtils.CATEGORY_AFTERNOON))
        assertFalse(ScheduleUtils.isHourInCategory(17, ScheduleUtils.CATEGORY_AFTERNOON))

        assertTrue(ScheduleUtils.isHourInCategory(17, ScheduleUtils.CATEGORY_EVENING))
        assertTrue(ScheduleUtils.isHourInCategory(20, ScheduleUtils.CATEGORY_EVENING))
        assertFalse(ScheduleUtils.isHourInCategory(16, ScheduleUtils.CATEGORY_EVENING))
        assertFalse(ScheduleUtils.isHourInCategory(21, ScheduleUtils.CATEGORY_EVENING))

        assertTrue(ScheduleUtils.isHourInCategory(21, ScheduleUtils.CATEGORY_NIGHT))
        assertTrue(ScheduleUtils.isHourInCategory(23, ScheduleUtils.CATEGORY_NIGHT))
        assertTrue(ScheduleUtils.isHourInCategory(0, ScheduleUtils.CATEGORY_NIGHT))
        assertTrue(ScheduleUtils.isHourInCategory(4, ScheduleUtils.CATEGORY_NIGHT))
        assertFalse(ScheduleUtils.isHourInCategory(5, ScheduleUtils.CATEGORY_NIGHT))
        assertFalse(ScheduleUtils.isHourInCategory(8, ScheduleUtils.CATEGORY_NIGHT))
        assertFalse(ScheduleUtils.isHourInCategory(20, ScheduleUtils.CATEGORY_NIGHT))

        assertTrue(ScheduleUtils.isHourInCategory(8, ScheduleUtils.CATEGORY_AS_NEEDED))
    }

    @Test
    fun defaultTimeAndRangeLabelAreConsistentWithCategoryWindows() {
        for (category in listOf(
            ScheduleUtils.CATEGORY_MORNING,
            ScheduleUtils.CATEGORY_AFTERNOON,
            ScheduleUtils.CATEGORY_EVENING,
            ScheduleUtils.CATEGORY_NIGHT
        )) {
            val (hour, minute) = ScheduleUtils.defaultTimeForCategory(category)
            assertEquals(0, minute)
            assertTrue(category, ScheduleUtils.isHourInCategory(hour, category))
            assertEquals(category, ScheduleUtils.slotForHour(hour))
            assertTrue(ScheduleUtils.categoryTimeRangeLabel(category)!!.isNotBlank())
        }
        assertEquals(null, ScheduleUtils.categoryTimeRangeLabel(ScheduleUtils.CATEGORY_AS_NEEDED))
    }

    @Test
    fun isScheduledOn_respectsWeekdayMaskAndAsNeeded() {
        val daily = pill()
        assertTrue(ScheduleUtils.isScheduledOn(daily, LocalDate.of(2026, 12, 28))) // Monday
        assertTrue(ScheduleUtils.isScheduledOn(daily, LocalDate.of(2027, 1, 3))) // Sunday

        val weekdays = pill(daysOfWeek = ScheduleUtils.WEEKDAYS)
        assertTrue(ScheduleUtils.isScheduledOn(weekdays, LocalDate.of(2026, 12, 28))) // Monday
        assertTrue(ScheduleUtils.isScheduledOn(weekdays, LocalDate.of(2027, 1, 1))) // Friday
        assertFalse(ScheduleUtils.isScheduledOn(weekdays, LocalDate.of(2027, 1, 2))) // Saturday
        assertFalse(ScheduleUtils.isScheduledOn(weekdays, LocalDate.of(2027, 1, 3))) // Sunday

        val thursdayOnly = pill(daysOfWeek = 1 shl (DayOfWeek.THURSDAY.value - 1))
        assertTrue(ScheduleUtils.isScheduledOn(thursdayOnly, LocalDate.of(2026, 12, 31)))
        assertFalse(ScheduleUtils.isScheduledOn(thursdayOnly, LocalDate.of(2026, 12, 30)))

        assertFalse(ScheduleUtils.isScheduledOn(pill(asNeeded = true), LocalDate.of(2026, 12, 28)))
    }

    @Test
    fun repeatLabel_describesCommonPatterns() {
        assertEquals("Every day", ScheduleUtils.repeatLabel(ScheduleUtils.ALL_DAYS, false))
        assertEquals("Weekdays", ScheduleUtils.repeatLabel(ScheduleUtils.WEEKDAYS, false))
        assertEquals("Weekends", ScheduleUtils.repeatLabel(ScheduleUtils.WEEKENDS, false))
        // Monday + Wednesday + Friday
        assertEquals("Mon, Wed, Fri", ScheduleUtils.repeatLabel((1 shl 0) or (1 shl 2) or (1 shl 4), false))
        assertEquals("No days selected", ScheduleUtils.repeatLabel(0, false))
        assertEquals("Only when needed", ScheduleUtils.repeatLabel(ScheduleUtils.ALL_DAYS, true))
    }

    @Test
    fun nextTrigger_isLaterTodayWhenTimeHasNotPassed() {
        val now = LocalDateTime.of(2026, 12, 28, 7, 30) // Monday
        val next = ScheduleUtils.nextTriggerMillis(pill(hour = 8, minute = 0), now, utc)
        assertEquals(millis(LocalDateTime.of(2026, 12, 28, 8, 0)), next)
    }

    @Test
    fun nextTrigger_rollsToTomorrowWhenTimeIsNowOrPassed() {
        val exact = LocalDateTime.of(2026, 12, 28, 8, 0)
        val nextFromExact = ScheduleUtils.nextTriggerMillis(pill(hour = 8, minute = 0), exact, utc)
        assertEquals(millis(LocalDateTime.of(2026, 12, 29, 8, 0)), nextFromExact)

        val later = LocalDateTime.of(2026, 12, 28, 9, 15)
        val nextFromLater = ScheduleUtils.nextTriggerMillis(pill(hour = 8, minute = 0), later, utc)
        assertEquals(millis(LocalDateTime.of(2026, 12, 29, 8, 0)), nextFromLater)
    }

    @Test
    fun nextTrigger_skipsUnscheduledDays() {
        // Friday 9:00, medicine only on weekdays -> next is Monday 8:00
        val friday = LocalDateTime.of(2027, 1, 1, 9, 0)
        val next = ScheduleUtils.nextTriggerMillis(pill(daysOfWeek = ScheduleUtils.WEEKDAYS), friday, utc)
        assertEquals(millis(LocalDateTime.of(2027, 1, 4, 8, 0)), next)
    }

    @Test
    fun nextTrigger_findsNextMatchingWeekday() {
        // Monday 9:00, medicine only on Saturdays at 10:30 -> next is Saturday 10:30
        val monday = LocalDateTime.of(2026, 12, 28, 9, 0)
        val saturdayOnly = pill(hour = 10, minute = 30, daysOfWeek = 1 shl (DayOfWeek.SATURDAY.value - 1))
        val next = ScheduleUtils.nextTriggerMillis(saturdayOnly, monday, utc)
        assertEquals(millis(LocalDateTime.of(2027, 1, 2, 10, 30)), next)
    }

    @Test
    fun nextTrigger_isNullForAsNeededOrEmptySchedule() {
        val now = LocalDateTime.of(2026, 12, 28, 7, 0)
        assertNull(ScheduleUtils.nextTriggerMillis(pill(asNeeded = true), now, utc))
        assertNull(ScheduleUtils.nextTriggerMillis(pill(daysOfWeek = 0), now, utc))
    }

    @Test
    fun nextTrigger_handlesMondayOnlyWrappingAcrossWeek() {
        // Sunday 9:00, Monday-only pill at 8:00 -> next day (Monday) 8:00
        val sunday = LocalDateTime.of(2027, 1, 3, 9, 0)
        val mondayOnly = pill(daysOfWeek = 1 shl (DayOfWeek.MONDAY.value - 1))
        val next = ScheduleUtils.nextTriggerMillis(mondayOnly, sunday, utc)
        assertEquals(millis(LocalDateTime.of(2027, 1, 4, 8, 0)), next)
    }

    @Test
    fun dateKeyAndZoneHelpers_roundTrip() {
        val instant = ZonedDateTime.of(2026, 12, 28, 23, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals("2026-12-28", ScheduleUtils.dateKeyOf(instant, utc))
        assertEquals("2026-12-29", ScheduleUtils.dateKeyOf(instant, ZoneId.of("Asia/Tokyo")))
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 28, 8, 15)),
            ScheduleUtils.scheduledAtMillis(LocalDate.of(2026, 12, 28), 8, 15, utc)
        )
    }

    @Test
    fun computeAdherence_countsOnlyScheduledDaysSincePillWasAdded() {
        val end = LocalDate.of(2026, 12, 28)
        val addedEarly = millis(LocalDateTime.of(2026, 12, 20, 12, 0))
        val addedToday = millis(LocalDateTime.of(2026, 12, 28, 6, 0))
        val daily = pill(name = "A", createdAt = addedEarly).copy(id = 1)
        val weekdays = pill(name = "B", daysOfWeek = ScheduleUtils.WEEKDAYS, createdAt = addedEarly).copy(id = 2)
        val newToday = pill(name = "C", createdAt = addedToday).copy(id = 3)
        val asNeeded = pill(name = "D", asNeeded = true, createdAt = addedEarly).copy(id = 4)

        fun log(pillId: Long, date: String, status: String = DoseLog.STATUS_TAKEN) = DoseLog(
            pillId = pillId, pillName = "x", dateKey = date, scheduledAt = 0, loggedAt = 0, status = status
        )

        val logs = listOf(
            log(1, "2026-12-28"),
            log(1, "2026-12-27", DoseLog.STATUS_SKIPPED),
            log(2, "2026-12-28"),
            log(2, "2026-12-26"), // Saturday: B is not scheduled -> must not count
            log(3, "2026-12-28"),
            log(4, "2026-12-28") // as-needed: never expected, never counted
        )

        val summary = computeAdherence(listOf(daily, weekdays, newToday, asNeeded), logs, end, 7, utc)

        // Expected: A on all 7 days (7), B Mon-Fri only (5), C today only (1) => 13
        assertEquals(13, summary.expected)
        assertEquals(3, summary.taken)
        assertEquals(23, summary.percent!!) // round(3/13*100) = 23
        assertEquals(7, summary.days.size)

        // Today: A, B and C are all expected and all taken
        val today = summary.days.last()
        assertEquals(end, today.date)
        assertEquals(3, today.expected)
        assertEquals(3, today.taken)

        // Yesterday (Sunday): only A is scheduled, and it was skipped
        val yesterday = summary.days[summary.days.size - 2]
        assertEquals(1, yesterday.expected)
        assertEquals(0, yesterday.taken)
    }

    @Test
    fun computeAdherence_returnsNullPercentWhenNothingExpected() {
        val summary = computeAdherence(emptyList(), emptyList(), LocalDate.of(2026, 12, 28), 7, utc)
        assertEquals(0, summary.expected)
        assertNull(summary.percent)
    }

    @Test
    fun timesFor_parsesSortsDeduplicatesAndFallsBackToLegacyTime() {
        val legacy = pill(hour = 9, minute = 45)
        assertEquals(listOf(java.time.LocalTime.of(9, 45)), ScheduleUtils.timesFor(legacy))
        assertEquals("09:45 AM", ScheduleUtils.timeLabel(legacy))
        assertEquals("09:45 AM", ScheduleUtils.timeLabels(legacy))

        val multi = legacy.copy(timesCsv = "20:15, 08:00, 08:00, bad, 25:99")
        assertEquals(
            listOf(java.time.LocalTime.of(8, 0), java.time.LocalTime.of(20, 15)),
            ScheduleUtils.timesFor(multi)
        )
        assertEquals("08:00 AM, 08:15 PM", ScheduleUtils.timeLabels(multi))
        assertEquals("08:00,20:15", ScheduleUtils.encodeTimes(ScheduleUtils.timesFor(multi)))
        assertEquals("08:00", ScheduleUtils.slotKey(8, 0))
        assertEquals(java.time.LocalTime.of(20, 15), ScheduleUtils.parseSlotKey("20:15"))
        assertNull(ScheduleUtils.parseSlotKey(ScheduleUtils.SLOT_AS_NEEDED))
        assertNull(ScheduleUtils.parseSlotKey("not-a-time"))
    }

    @Test
    fun nextTrigger_picksEarliestRemainingSlotTodayAndWrapsToTomorrow() {
        val multi = pill(hour = 8, minute = 0).copy(timesCsv = "08:00,20:00")

        val beforeMorning = LocalDateTime.of(2026, 12, 28, 7, 30)
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 28, 8, 0)),
            ScheduleUtils.nextTriggerMillis(multi, beforeMorning, utc)
        )

        val betweenSlots = LocalDateTime.of(2026, 12, 28, 9, 0)
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 28, 20, 0)),
            ScheduleUtils.nextTriggerMillis(multi, betweenSlots, utc)
        )

        val afterEvening = LocalDateTime.of(2026, 12, 28, 21, 0)
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 29, 8, 0)),
            ScheduleUtils.nextTriggerMillis(multi, afterEvening, utc)
        )

        // Per-slot helper only considers the requested time.
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 29, 20, 0)),
            ScheduleUtils.nextTriggerMillis(multi, java.time.LocalTime.of(20, 0), afterEvening, utc)
        )
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 28, 20, 0)),
            ScheduleUtils.nextTriggerMillis(multi, java.time.LocalTime.of(20, 0), betweenSlots, utc)
        )
    }

    @Test
    fun computeAdherence_countsEveryDailyTimeSeparately() {
        val end = LocalDate.of(2026, 12, 28)
        val addedEarly = millis(LocalDateTime.of(2026, 12, 28, 0, 0))
        val twiceDaily = pill(name = "Twice", hour = 8, minute = 0, createdAt = addedEarly)
            .copy(id = 1, timesCsv = "08:00,20:00")

        fun log(slotKey: String) = DoseLog(
            pillId = 1,
            pillName = "Twice",
            dateKey = "2026-12-28",
            scheduledAt = 0,
            loggedAt = 0,
            status = DoseLog.STATUS_TAKEN,
            slotKey = slotKey
        )

        val onlyMorning = computeAdherence(listOf(twiceDaily), listOf(log("08:00")), end, 1, utc)
        assertEquals(2, onlyMorning.expected)
        assertEquals(1, onlyMorning.taken)
        assertEquals(50, onlyMorning.percent)

        val both = computeAdherence(listOf(twiceDaily), listOf(log("08:00"), log("20:00")), end, 1, utc)
        assertEquals(2, both.expected)
        assertEquals(2, both.taken)
        assertEquals(100, both.percent)

        // A legacy log without slotKey counts towards the pill's primary time.
        val legacy = computeAdherence(listOf(twiceDaily), listOf(log("")), end, 1, utc)
        assertEquals(1, legacy.taken)
    }
}
