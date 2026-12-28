package com.omnipill.app.widget

import com.omnipill.app.data.DoseLog
import com.omnipill.app.data.Pill
import com.omnipill.app.util.ScheduleUtils
import com.omnipill.app.util.StockForecast
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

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
         * the wall-clock time. Pure so it can be unit tested without Android. Pass localized
         * [strings] from the app context for translated widget text.
         */
        fun build(
            pills: List<Pill>,
            todayLogs: List<DoseLog>,
            today: LocalDate,
            now: LocalTime
        ): PillWidgetSnapshot = build(pills, todayLogs, today, now, WidgetStrings.English)

        fun build(
            pills: List<Pill>,
            todayLogs: List<DoseLog>,
            today: LocalDate,
            now: LocalTime,
            strings: WidgetStrings
        ): PillWidgetSnapshot {
            val dateLabel = ScheduleUtils.formatFriendlyDate(today)
            if (pills.isEmpty()) {
                return PillWidgetSnapshot(
                    dateLabel = dateLabel,
                    progressText = strings.noMedicines,
                    progressPercent = 0,
                    nextLabel = strings.noMedicinesHint,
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
                total == 0 -> strings.noDosesToday
                total == 1 -> String.format(Locale.getDefault(), strings.progressOne, taken, total)
                else -> String.format(Locale.getDefault(), strings.progressMany, taken, total)
            }

            val untaken = slots.filterNot { (pill, time) ->
                (pill.id to ScheduleUtils.slotKey(time)) in takenSlots
            }
            val nextLabel = when {
                untaken.isNotEmpty() -> {
                    val (pill, time) = untaken.first()
                    val prefix = if (time.isBefore(now)) strings.due else strings.next
                    String.format(
                        Locale.getDefault(),
                        strings.nextFormat,
                        prefix,
                        pill.name,
                        ScheduleUtils.timeLabel(time)
                    )
                }
                total > 0 -> futureDoseLabel(pills, today, strings, maxOffset = 1)
                    ?: strings.allTaken
                else -> futureDoseLabel(pills, today, strings) ?: strings.noSchedule
            }

            val dueRefills = pills.filter { StockForecast.needsRefill(it, today) }
            val refillText = when (dueRefills.size) {
                0 -> null
                1 -> String.format(Locale.getDefault(), strings.refillDueOne, dueRefills.first().name)
                else -> String.format(Locale.getDefault(), strings.refillsDueMany, dueRefills.size)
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
            strings: WidgetStrings,
            maxOffset: Int = 8
        ): String? {
            for (offset in 1..maxOffset) {
                val date = today.plusDays(offset.toLong())
                val slots = scheduledSlots(pills, date)
                if (slots.isNotEmpty()) {
                    val (pill, time) = slots.first()
                    val timeText = ScheduleUtils.timeLabel(time)
                    return if (offset == 1) {
                        String.format(Locale.getDefault(), strings.tomorrowFormat, pill.name, timeText)
                    } else {
                        String.format(
                            Locale.getDefault(),
                            strings.dateFormat,
                            ScheduleUtils.formatFriendlyDate(date),
                            pill.name,
                            timeText
                        )
                    }
                }
            }
            return null
        }
    }
}

/** Localized widget labels; English defaults keep pure unit tests independent of Android resources. */
data class WidgetStrings(
    val noMedicines: String,
    val noMedicinesHint: String,
    val noDosesToday: String,
    val noSchedule: String,
    val allTaken: String,
    val progressOne: String,
    val progressMany: String,
    val due: String,
    val next: String,
    val nextFormat: String,
    val refillDueOne: String,
    val refillsDueMany: String,
    val tomorrowFormat: String,
    val dateFormat: String
) {
    companion object {
        val English = WidgetStrings(
            noMedicines = PillWidgetSnapshot.TEXT_NO_MEDICINES,
            noMedicinesHint = PillWidgetSnapshot.TEXT_NO_MEDICINES_HINT,
            noDosesToday = PillWidgetSnapshot.TEXT_NO_DOSES_TODAY,
            noSchedule = PillWidgetSnapshot.TEXT_NO_SCHEDULE,
            allTaken = PillWidgetSnapshot.TEXT_ALL_TAKEN,
            progressOne = "%1\$d of %2\$d dose taken",
            progressMany = "%1\$d of %2\$d doses taken",
            due = "Due",
            next = "Next",
            nextFormat = "%1\$s: %2\$s · %3\$s",
            refillDueOne = "Refill due: %1\$s",
            refillsDueMany = "%1\$d refills due",
            tomorrowFormat = "Tomorrow: %1\$s · %2\$s",
            dateFormat = "%1\$s: %2\$s · %3\$s"
        )
    }
}
