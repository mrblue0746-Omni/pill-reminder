package com.example.pillreminder.widget

import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.util.StockForecast
import java.time.LocalDate
import java.time.LocalTime

/** Immutable text/state shown by the home-screen widget for one point in time. */
data class PillWidgetSnapshot(
    val dateLabel: String,
    val progressText: String,
    val progressPercent: Int,
    val nextLabel: String,
    val refillText: String?
) {
    companion object {
        const val TEXT_NO_MEDICINES = "No medications yet"
        const val TEXT_NO_MEDICINES_HINT = "Add a medicine to get started"
        const val TEXT_NO_DOSES_TODAY = "No doses scheduled today"
        const val TEXT_NO_SCHEDULE = "No scheduled doses"
        const val TEXT_ALL_TAKEN = "All doses taken today"

        /**
         * Builds the widget snapshot from the current medicines, today's dose logs, the date and
         * the wall-clock time. Pure so it can be unit tested without Android.
         */
        fun build(
            pills: List<Pill>,
            todayLogs: List<DoseLog>,
            today: LocalDate,
            now: LocalTime
        ): PillWidgetSnapshot {
            val dateLabel = ScheduleUtils.formatFriendlyDate(today)
            if (pills.isEmpty()) {
                return PillWidgetSnapshot(
                    dateLabel = dateLabel,
                    progressText = TEXT_NO_MEDICINES,
                    progressPercent = 0,
                    nextLabel = TEXT_NO_MEDICINES_HINT,
                    refillText = null
                )
            }

            val slots = scheduledSlots(pills, today)
            val pillsById = pills.associateBy { it.id }
            val takenSlots = mutableSetOf<Pair<Long, String>>()
            todayLogs.forEach { log ->
                if (log.status != DoseLog.STATUS_TAKEN) return@forEach
                val slot = if (log.slotKey.isNotBlank()) {
                    log.slotKey
                } else {
                    pillsById[log.pillId]?.let { ScheduleUtils.slotKey(ScheduleUtils.timesFor(it).first()) }
                } ?: return@forEach
                takenSlots += log.pillId to slot
            }

            val total = slots.size
            val taken = slots.count { (pill, time) ->
                (pill.id to ScheduleUtils.slotKey(time)) in takenSlots
            }
            val percent = if (total > 0) (taken * 100) / total else 0
            val progressText = when {
                total == 0 -> TEXT_NO_DOSES_TODAY
                else -> "$taken of $total ${if (total == 1) "dose" else "doses"} taken"
            }

            val untaken = slots.filterNot { (pill, time) ->
                (pill.id to ScheduleUtils.slotKey(time)) in takenSlots
            }
            val nextLabel = when {
                untaken.isNotEmpty() -> {
                    val (pill, time) = untaken.first()
                    val prefix = if (time.isBefore(now)) "Due" else "Next"
                    "$prefix: ${pill.name} · ${ScheduleUtils.timeLabel(time)}"
                }
                total > 0 -> futureDoseLabel(pills, today, maxOffset = 1) ?: TEXT_ALL_TAKEN
                else -> futureDoseLabel(pills, today) ?: TEXT_NO_SCHEDULE
            }

            val dueRefills = pills.filter { StockForecast.needsRefill(it, today) }
            val refillText = when (dueRefills.size) {
                0 -> null
                1 -> "Refill due: ${dueRefills.first().name}"
                else -> "${dueRefills.size} refills due"
            }

            return PillWidgetSnapshot(
                dateLabel = dateLabel,
                progressText = progressText,
                progressPercent = percent,
                nextLabel = nextLabel,
                refillText = refillText
            )
        }

        private fun scheduledSlots(pills: List<Pill>, date: LocalDate): List<Pair<Pill, LocalTime>> =
            pills
                .filter { ScheduleUtils.isScheduledOn(it, date) }
                .flatMap { pill ->
                    ScheduleUtils.timesFor(pill).map { time -> pill to time }
                }
                .sortedWith(
                    compareBy<Pair<Pill, LocalTime>> { it.second }
                        .thenBy { it.first.name.lowercase() }
                )

        private fun futureDoseLabel(
            pills: List<Pill>,
            today: LocalDate,
            maxOffset: Int = 8
        ): String? {
            for (offset in 1..maxOffset) {
                val date = today.plusDays(offset.toLong())
                val slots = scheduledSlots(pills, date)
                if (slots.isNotEmpty()) {
                    val (pill, time) = slots.first()
                    val timeText = ScheduleUtils.timeLabel(time)
                    return if (offset == 1) {
                        "Tomorrow: ${pill.name} · $timeText"
                    } else {
                        "${ScheduleUtils.formatFriendlyDate(date)}: ${pill.name} · $timeText"
                    }
                }
            }
            return null
        }
    }
}
