package com.omnipill.app.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.omnipill.app.R
import com.omnipill.app.data.Pill
import com.omnipill.app.util.ScheduleUtils
import com.omnipill.app.util.StockForecast
import java.time.LocalDate

@StringRes
fun categoryLabelRes(category: String): Int = when (category) {
    ScheduleUtils.CATEGORY_MORNING -> R.string.category_morning
    ScheduleUtils.CATEGORY_AFTERNOON -> R.string.category_afternoon
    ScheduleUtils.CATEGORY_EVENING -> R.string.category_evening
    ScheduleUtils.CATEGORY_NIGHT -> R.string.category_night
    else -> R.string.category_as_needed
}

fun categoryLabel(context: Context, category: String): String = context.getString(categoryLabelRes(category))

@Composable
fun categoryLabel(category: String): String = stringResource(categoryLabelRes(category))

@StringRes
fun categoryTimeRangeRes(category: String): Int? = when (category) {
    ScheduleUtils.CATEGORY_MORNING -> R.string.time_range_morning
    ScheduleUtils.CATEGORY_AFTERNOON -> R.string.time_range_afternoon
    ScheduleUtils.CATEGORY_EVENING -> R.string.time_range_evening
    ScheduleUtils.CATEGORY_NIGHT -> R.string.time_range_night
    else -> null
}

fun categoryTimeRange(context: Context, category: String): String? =
    categoryTimeRangeRes(category)?.let { context.getString(it) }

@Composable
fun categoryTimeRange(category: String): String? = categoryTimeRangeRes(category)?.let { stringResource(it) }

@StringRes
fun dayLabelRes(dayIndex: Int): Int = when (dayIndex) {
    0 -> R.string.day_mon
    1 -> R.string.day_tue
    2 -> R.string.day_wed
    3 -> R.string.day_thu
    4 -> R.string.day_fri
    5 -> R.string.day_sat
    else -> R.string.day_sun
}

@Composable
fun dayLabel(dayIndex: Int): String = stringResource(dayLabelRes(dayIndex))

@Composable
fun repeatLabel(daysOfWeek: Int, asNeeded: Boolean): String {
    return when {
        asNeeded -> stringResource(R.string.repeat_only_when_needed)
        daysOfWeek == ScheduleUtils.ALL_DAYS -> stringResource(R.string.repeat_every_day)
        daysOfWeek == ScheduleUtils.WEEKDAYS -> stringResource(R.string.repeat_weekdays)
        daysOfWeek == ScheduleUtils.WEEKENDS -> stringResource(R.string.repeat_weekends)
        daysOfWeek == 0 -> stringResource(R.string.repeat_no_days)
        else -> {
            val labels = mutableListOf<String>()
            for (index in 0..6) {
                if ((daysOfWeek shr index) and 1 == 1) {
                    labels += stringResource(dayLabelRes(index))
                }
            }
            labels.joinToString(", ")
        }
    }
}

@Composable
fun stockLabel(pill: Pill): String = when {
    pill.stock <= 0 -> stringResource(R.string.stock_out)
    isLowStock(pill) -> stringResource(R.string.stock_low, pill.stock)
    pill.stock == 1 -> stringResource(R.string.stock_one)
    else -> stringResource(R.string.stock_many, pill.stock)
}

@Composable
fun forecastLabel(pill: Pill, today: LocalDate): String? = when {
    pill.asNeeded || pill.daysOfWeek == 0 -> null
    pill.stock <= 0 -> stringResource(R.string.forecast_refill_now)
    else -> when (val days = StockForecast.daysUntilEmpty(pill, pill.stock, today)) {
        null -> null
        0 -> stringResource(R.string.forecast_runs_out_today)
        1 -> stringResource(R.string.forecast_runs_out_tomorrow)
        else -> stringResource(
            R.string.forecast_runs_out_in,
            days,
            ScheduleUtils.formatFriendlyDate(today.plusDays(days.toLong()))
        )
    }
}
