package com.example.pillreminder

import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.util.StockForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class StockForecastTest {
    private val today = LocalDate.of(2026, 12, 28) // Monday
    private val utc = ZoneId.of("UTC")

    private fun pill(
        name: String = "Test",
        hour: Int = 8,
        stock: Int = 10,
        threshold: Int = 3,
        daysOfWeek: Int = ScheduleUtils.ALL_DAYS,
        asNeeded: Boolean = false,
        timesCsv: String = ""
    ) = Pill(
        id = 1,
        name = name,
        dosage = "1 tablet",
        category = if (asNeeded) ScheduleUtils.CATEGORY_AS_NEEDED else ScheduleUtils.CATEGORY_MORNING,
        hour = hour,
        minute = 0,
        daysOfWeek = if (asNeeded) 0 else daysOfWeek,
        asNeeded = asNeeded,
        stock = stock,
        lowStockThreshold = threshold,
        timesCsv = timesCsv,
        createdAt = 1_700_000_000_000L
    )

    @Test
    fun dailyMedicine_forecastsDaysAndRunOutDate() {
        val daily = pill(stock = 10)
        assertEquals(1, StockForecast.dosesPerScheduledDay(daily))
        assertEquals(1.0, StockForecast.averageDailyDoses(daily), 0.0001)
        assertEquals(9, StockForecast.daysUntilEmpty(daily, 10, today))

        val forecast = StockForecast.forecast(daily, today)
        assertEquals(9, forecast.daysUntilEmpty)
        assertEquals(LocalDate.of(2027, 1, 6), forecast.runOutDate)
        assertEquals(
            "Runs out in 9 days (Wed, 6 Jan)",
            StockForecast.forecastLabel(daily, today)
        )
    }

    @Test
    fun multipleDailyTimes_multiplyConsumption() {
        val twiceDaily = pill(stock = 5, timesCsv = "08:00,20:00")
        assertEquals(2, StockForecast.dosesPerScheduledDay(twiceDaily))
        assertEquals(2.0, StockForecast.averageDailyDoses(twiceDaily), 0.0001)
        // 5 doses: today 2, tomorrow 2, day 2 uses the last one -> runs out on day 2.
        assertEquals(2, StockForecast.daysUntilEmpty(twiceDaily, 5, today))
        assertEquals("Runs out in 2 days (Wed, 30 Dec)", StockForecast.forecastLabel(twiceDaily, today))
    }

    @Test
    fun weeklySchedule_matchesOnlyScheduledWeekdays() {
        // Monday, Wednesday, Friday at two times per day.
        val mwf = pill(
            stock = 5,
            daysOfWeek = (1 shl 0) or (1 shl 2) or (1 shl 4),
            timesCsv = "08:00,20:00"
        )
        assertEquals(6 / 7.0, StockForecast.averageDailyDoses(mwf), 0.0001)
        // Mon uses 2 (3 left), Tue none, Wed uses 2 (1 left), Thu none, Fri uses last 2? 1 left -> 0 on Friday (offset 4).
        assertEquals(4, StockForecast.daysUntilEmpty(mwf, 5, today))

        // Starting on Saturday (2026-12-26): next scheduled day is Monday (offset 2), then Wed (4), Fri (6).
        val saturday = LocalDate.of(2026, 12, 26)
        assertEquals(6, StockForecast.daysUntilEmpty(mwf, 5, saturday))
    }

    @Test
    fun stockBoundaries_handleEmptyLastDoseAndOutOfStock() {
        val daily = pill(stock = 1)
        assertEquals(0, StockForecast.daysUntilEmpty(daily, 1, today))
        assertEquals("Runs out today", StockForecast.forecastLabel(daily, today))

        val oneLeftTomorrow = pill(stock = 2)
        assertEquals(1, StockForecast.daysUntilEmpty(oneLeftTomorrow, 2, today))
        assertEquals("Runs out tomorrow", StockForecast.forecastLabel(oneLeftTomorrow, today))

        val empty = pill(stock = 0)
        assertEquals(0, StockForecast.daysUntilEmpty(empty, 0, today))
        assertEquals("Refill now", StockForecast.forecastLabel(empty, today))
        assertTrue(StockForecast.needsRefill(empty, today))
    }

    @Test
    fun needsRefill_usesThresholdAndForecastLeadDays() {
        // Above threshold, 10 days left -> no reminder.
        assertFalse(StockForecast.needsRefill(pill(stock = 10, threshold = 3), today))
        // At/below threshold -> reminder even with plenty of days left.
        assertTrue(StockForecast.needsRefill(pill(stock = 3, threshold = 3), today))
        // Above threshold but forecast says 3 days or fewer -> reminder.
        assertTrue(StockForecast.needsRefill(pill(stock = 4, threshold = 1), today)) // runs out in 3 days
        assertFalse(StockForecast.needsRefill(pill(stock = 5, threshold = 1), today)) // runs out in 4 days
    }

    @Test
    fun asNeededMedicine_hasNoForecastButStillRemindsWhenLowOrEmpty() {
        val asNeeded = pill(asNeeded = true, stock = 8, threshold = 3)
        assertNull(StockForecast.daysUntilEmpty(asNeeded, 8, today))
        assertNull(StockForecast.forecastLabel(asNeeded, today))
        assertFalse(StockForecast.needsRefill(asNeeded, today))
        assertEquals(0.0, StockForecast.averageDailyDoses(asNeeded), 0.0001)

        assertTrue(StockForecast.needsRefill(asNeeded.copy(stock = 3), today))
        assertTrue(StockForecast.needsRefill(asNeeded.copy(stock = 0), today))
        assertEquals(
            "Only 3 left",
            StockForecast.refillAlertText(asNeeded.copy(stock = 3), today)
        )
    }

    @Test
    fun refillAlertText_combinesStockAndForecast() {
        val low = pill(stock = 2, threshold = 3)
        assertEquals("Only 2 left — Runs out tomorrow", StockForecast.refillAlertText(low, today))

        val dueByForecast = pill(stock = 4, threshold = 1)
        assertEquals(
            "4 left — Runs out in 3 days (Thu, 31 Dec)",
            StockForecast.refillAlertText(dueByForecast, today)
        )
        assertEquals("Out of stock — Refill now", StockForecast.refillAlertText(pill(stock = 0), today))
    }

    @Test
    fun unscheduledMedicine_hasNoForecast() {
        val noDays = pill(daysOfWeek = 0)
        assertNull(StockForecast.forecastLabel(noDays, today))
        assertNull(StockForecast.daysUntilEmpty(noDays, 10, today))
    }

    @Test
    fun nextDailyCheckMillis_returnsNext9am() {
        val beforeNine = LocalDateTime.of(2026, 12, 28, 8, 30)
        val expectedToday = LocalDateTime.of(2026, 12, 28, 9, 0)
            .atZone(utc).toInstant().toEpochMilli()
        assertEquals(expectedToday, StockForecast.nextDailyCheckMillis(beforeNine, 9, utc))

        val atNine = LocalDateTime.of(2026, 12, 28, 9, 0)
        val expectedTomorrow = LocalDateTime.of(2026, 12, 29, 9, 0)
            .atZone(utc).toInstant().toEpochMilli()
        assertEquals(expectedTomorrow, StockForecast.nextDailyCheckMillis(atNine, 9, utc))

        val lateEvening = LocalDateTime.of(2026, 12, 28, 22, 15)
        assertEquals(expectedTomorrow, StockForecast.nextDailyCheckMillis(lateEvening, 9, utc))
    }
}
