package com.example.pillreminder

import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.widget.PillWidgetSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class PillWidgetSnapshotTest {
    private val today = LocalDate.of(2026, 12, 28) // Monday
    private val morning = LocalTime.of(8, 0)
    private val evening = LocalTime.of(19, 30)

    private fun pill(
        id: Long = 1,
        name: String = "Vitamin D",
        hour: Int = 8,
        minute: Int = 0,
        timesCsv: String = "",
        stock: Int = 30,
        threshold: Int = 5,
        daysOfWeek: Int = ScheduleUtils.ALL_DAYS,
        asNeeded: Boolean = false,
        createdAt: Long = 1_700_000_000_000L
    ) = Pill(
        id = id,
        name = name,
        dosage = "1 tablet",
        category = if (asNeeded) ScheduleUtils.CATEGORY_AS_NEEDED else ScheduleUtils.CATEGORY_MORNING,
        hour = hour,
        minute = minute,
        daysOfWeek = if (asNeeded) 0 else daysOfWeek,
        asNeeded = asNeeded,
        stock = stock,
        lowStockThreshold = threshold,
        timesCsv = timesCsv,
        createdAt = createdAt
    )

    private fun taken(pill: Pill, slot: String, date: LocalDate = today) = DoseLog(
        pillId = pill.id,
        pillName = pill.name,
        dateKey = date.toString(),
        scheduledAt = 0L,
        loggedAt = 0L,
        status = DoseLog.STATUS_TAKEN,
        slotKey = slot
    )

    @Test
    fun emptyCabinet_showsOnboardingText() {
        val snapshot = PillWidgetSnapshot.build(emptyList(), emptyList(), today, morning)
        assertEquals("Mon, 28 Dec", snapshot.dateLabel)
        assertEquals("No medications yet", snapshot.progressText)
        assertEquals("Add a medicine to get started", snapshot.nextLabel)
        assertEquals(0, snapshot.progressPercent)
        assertNull(snapshot.refillText)
    }

    @Test
    fun tracksProgressAndNextDoseAcrossMultipleTimes() {
        val multi = pill(id = 1, name = "Metformin", timesCsv = "08:00,19:30")
        val snapshot = PillWidgetSnapshot.build(
            pills = listOf(multi),
            todayLogs = listOf(taken(multi, "08:00")),
            today = today,
            now = LocalTime.of(12, 0)
        )
        assertEquals("1 of 2 doses taken", snapshot.progressText)
        assertEquals(50, snapshot.progressPercent)
        assertEquals("Next: Metformin · 07:30 PM", snapshot.nextLabel)
    }

    @Test
    fun untakenEarlierDose_isShownAsDue() {
        val pill = pill(id = 1, name = "Vitamin D", hour = 8)
        val snapshot = PillWidgetSnapshot.build(
            pills = listOf(pill),
            todayLogs = emptyList(),
            today = today,
            now = LocalTime.of(9, 15)
        )
        assertEquals("0 of 1 dose taken", snapshot.progressText)
        assertEquals("Due: Vitamin D · 08:00 AM", snapshot.nextLabel)
    }

    @Test
    fun allTaken_showsTomorrowsFirstDoseWhenScheduled() {
        val pill = pill(id = 1, name = "Vitamin D", hour = 8)
        val snapshot = PillWidgetSnapshot.build(
            pills = listOf(pill),
            todayLogs = listOf(taken(pill, "08:00")),
            today = today,
            now = evening
        )
        assertEquals("1 of 1 dose taken", snapshot.progressText)
        assertEquals(100, snapshot.progressPercent)
        assertEquals("Tomorrow: Vitamin D · 08:00 AM", snapshot.nextLabel)
    }

    @Test
    fun allTaken_withNoFutureDose_showsAllDone() {
        val mondayOnly = pill(
            id = 1,
            name = "Weekly",
            daysOfWeek = ScheduleUtils.dayBit(java.time.DayOfWeek.MONDAY)
        )
        val snapshot = PillWidgetSnapshot.build(
            pills = listOf(mondayOnly),
            todayLogs = listOf(taken(mondayOnly, "08:00")),
            today = today,
            now = evening
        )
        assertEquals("All doses taken today", snapshot.nextLabel)
    }

    @Test
    fun noDosesToday_showsNextScheduledDay() {
        // Tuesday today, pill only scheduled on Thursday.
        val tuesday = LocalDate.of(2026, 12, 29)
        val thursdayOnly = pill(
            id = 1,
            name = "Weekly",
            daysOfWeek = ScheduleUtils.dayBit(java.time.DayOfWeek.THURSDAY)
        )
        val snapshot = PillWidgetSnapshot.build(
            pills = listOf(thursdayOnly),
            todayLogs = emptyList(),
            today = tuesday,
            now = morning
        )
        assertEquals("No doses scheduled today", snapshot.progressText)
        assertEquals(0, snapshot.progressPercent)
        assertEquals("Thu, 31 Dec: Weekly · 08:00 AM", snapshot.nextLabel)
    }

    @Test
    fun asNeededOnlyMedicine_hasNoSchedule() {
        val prn = pill(id = 1, name = "Ibuprofen", asNeeded = true)
        val snapshot = PillWidgetSnapshot.build(listOf(prn), emptyList(), today, morning)
        assertEquals("No doses scheduled today", snapshot.progressText)
        assertEquals("No scheduled doses", snapshot.nextLabel)
    }

    @Test
    fun refillWarnings_showSingleNameOrCount() {
        val low1 = pill(id = 1, name = "Vitamin D", stock = 2, threshold = 5)
        val low2 = pill(id = 2, name = "Metformin", stock = 3, threshold = 5)
        val fine = pill(id = 3, name = "Aspirin", stock = 30, threshold = 5)

        assertEquals(
            "Refill due: Vitamin D",
            PillWidgetSnapshot.build(listOf(low1, fine), emptyList(), today, morning).refillText
        )
        assertEquals(
            "2 refills due",
            PillWidgetSnapshot.build(listOf(low1, low2, fine), emptyList(), today, morning).refillText
        )
        assertNull(PillWidgetSnapshot.build(listOf(fine), emptyList(), today, morning).refillText)
    }
}
