@file:OptIn(ExperimentalMaterial3Api::class)

package com.omnipill.app.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipill.app.R
import com.omnipill.app.data.Pill
import com.omnipill.app.util.ScheduleUtils
import java.time.LocalTime

@Composable
fun PillEditorDialog(
    pill: Pill?,
    onDismiss: () -> Unit,
    onSave: (Pill) -> Unit
) {
    val isEdit = pill != null
    var name by remember(pill) { mutableStateOf(pill?.name ?: "") }
    var dosage by remember(pill) { mutableStateOf(pill?.dosage ?: "") }
    var category by remember(pill) { mutableStateOf(pill?.category ?: ScheduleUtils.CATEGORY_MORNING) }
    var times by remember(pill) {
        mutableStateOf(
            if (pill != null && !pill.asNeeded) {
                ScheduleUtils.timesFor(pill)
            } else {
                listOf(LocalTime.of(8, 0))
            }
        )
    }
    var daysOfWeek by remember(pill) { mutableIntStateOf(pill?.daysOfWeek ?: ScheduleUtils.ALL_DAYS) }
    var stockText by remember(pill) { mutableStateOf((pill?.stock ?: 30).toString()) }
    var thresholdText by remember(pill) { mutableStateOf((pill?.lowStockThreshold ?: 5).toString()) }
    var notes by remember(pill) { mutableStateOf(pill?.notes ?: "") }
    var nameError by remember { mutableStateOf(false) }
    var stockError by remember { mutableStateOf(false) }
    var thresholdError by remember { mutableStateOf(false) }
    var daysError by remember { mutableStateOf(false) }
    var timeError by remember { mutableStateOf<String?>(null) }

    val asNeeded = category == ScheduleUtils.CATEGORY_AS_NEEDED
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isEdit) R.string.dialog_edit_medication else R.string.dialog_add_medication
                ),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; nameError = false },
                    label = { Text(stringResource(R.string.field_medicine_name)) },
                    singleLine = true,
                    isError = nameError,
                    supportingText = if (nameError) ({ Text(stringResource(R.string.error_medicine_name)) }) else null,
                    modifier = Modifier.fillMaxWidth().testTag("editor_name")
                )
                OutlinedTextField(
                    value = dosage,
                    onValueChange = { dosage = it },
                    label = { Text(stringResource(R.string.field_dosage)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editor_dosage")
                )

                Text(
                    text = stringResource(R.string.editor_schedule),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScheduleUtils.CATEGORIES.forEach { option ->
                        FilterChip(
                            selected = category == option,
                            onClick = {
                                if (option != ScheduleUtils.CATEGORY_AS_NEEDED) {
                                    if (daysOfWeek == 0) {
                                        daysOfWeek = ScheduleUtils.ALL_DAYS
                                        daysError = false
                                    }
                                    // Keep reminder times inside the selected time slot; fall back
                                    // to a sensible default if none belong to it.
                                    val inCategory = times.filter {
                                        ScheduleUtils.isHourInCategory(it.hour, option)
                                    }
                                    times = inCategory.ifEmpty {
                                        val (defaultHour, defaultMinute) =
                                            ScheduleUtils.defaultTimeForCategory(option)
                                        listOf(LocalTime.of(defaultHour, defaultMinute))
                                    }
                                }
                                timeError = null
                                category = option
                            },
                            label = { Text(categoryLabel(option)) }
                        )
                    }
                }

                if (!asNeeded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.editor_reminder_times),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            times.forEach { time ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        TimePickerDialog(
                                            context,
                                            { _, hourOfDay, minuteOfHour ->
                                                if (ScheduleUtils.isHourInCategory(hourOfDay, category)) {
                                                    val picked = LocalTime.of(hourOfDay, minuteOfHour)
                                                    times = (times.filterNot { it == time } + picked)
                                                        .distinct()
                                                        .sorted()
                                                    timeError = null
                                                } else {
                                                    timeError = context.getString(
                                                        R.string.error_time_between,
                                                        categoryTimeRange(context, category).orEmpty(),
                                                        categoryLabel(context, category)
                                                    )
                                                }
                                            },
                                            time.hour,
                                            time.minute,
                                            DateFormat.is24HourFormat(context)
                                        ).show()
                                    },
                                    label = { Text(ScheduleUtils.timeLabel(time)) },
                                    trailingIcon = if (times.size > 1) {
                                        {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = stringResource(R.string.cd_remove_time, ScheduleUtils.timeLabel(time)),
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable {
                                                        times = times.filterNot { it == time }
                                                    }
                                            )
                                        }
                                    } else {
                                        null
                                    }
                                )
                            }
                            TextButton(
                                onClick = {
                                    val reference = times.lastOrNull() ?: LocalTime.of(8, 0)
                                    TimePickerDialog(
                                        context,
                                        { _, hourOfDay, minuteOfHour ->
                                            if (ScheduleUtils.isHourInCategory(hourOfDay, category)) {
                                                val picked = LocalTime.of(hourOfDay, minuteOfHour)
                                                times = (times + picked).distinct().sorted()
                                                timeError = null
                                            } else {
                                                timeError = context.getString(
                                                    R.string.error_time_between,
                                                    categoryTimeRange(context, category).orEmpty(),
                                                    categoryLabel(context, category)
                                                )
                                            }
                                        },
                                        reference.hour,
                                        reference.minute,
                                        DateFormat.is24HourFormat(context)
                                    ).show()
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(stringResource(R.string.editor_add_time))
                            }
                        }
                        Text(
                            text = timeError ?: stringResource(
                                R.string.editor_category_reminders,
                                categoryLabel(category),
                                categoryTimeRange(category).orEmpty()
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (timeError != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.editor_repeat),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = repeatLabel(daysOfWeek, false),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            for (index in 0..6) {
                                val selected = (daysOfWeek shr index) and 1 == 1
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .clickable {
                                            daysOfWeek = daysOfWeek xor (1 shl index)
                                            daysError = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dayLabel(index).take(2),
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = {
                                daysOfWeek = ScheduleUtils.ALL_DAYS
                                daysError = false
                            }) { Text(stringResource(R.string.repeat_every_day), fontSize = 12.sp) }
                            TextButton(onClick = {
                                daysOfWeek = ScheduleUtils.WEEKDAYS
                                daysError = false
                            }) { Text(stringResource(R.string.repeat_weekdays), fontSize = 12.sp) }
                            TextButton(onClick = {
                                daysOfWeek = ScheduleUtils.WEEKENDS
                                daysError = false
                            }) { Text(stringResource(R.string.repeat_weekends), fontSize = 12.sp) }
                        }
                        if (daysError) {
                            Text(
                                text = stringResource(R.string.editor_pick_day),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.editor_as_needed_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stockText,
                        onValueChange = { input ->
                            stockText = input.filter { it.isDigit() }.take(4)
                            stockError = false
                        },
                        label = { Text(stringResource(R.string.field_stock_count)) },
                        singleLine = true,
                        isError = stockError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("editor_stock")
                    )
                    OutlinedTextField(
                        value = thresholdText,
                        onValueChange = { input ->
                            thresholdText = input.filter { it.isDigit() }.take(3)
                            thresholdError = false
                        },
                        label = { Text(stringResource(R.string.field_low_stock_at)) },
                        singleLine = true,
                        isError = thresholdError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("editor_threshold")
                    )
                }
                if (stockError || thresholdError) {
                    Text(
                        text = stringResource(R.string.error_stock_numbers),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = stringResource(R.string.editor_refill_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.field_notes)) },
                    modifier = Modifier.fillMaxWidth().testTag("editor_notes")
                )
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.testTag("editor_save"),
                onClick = {
                    val stock = stockText.toIntOrNull()
                    val threshold = thresholdText.toIntOrNull()
                    nameError = name.isBlank()
                    stockError = stock == null
                    thresholdError = threshold == null
                    daysError = !asNeeded && daysOfWeek == 0
                    val orderedTimes = times.distinct().sorted()
                    val timeInvalid = !asNeeded && (
                        orderedTimes.isEmpty() ||
                            orderedTimes.any { !ScheduleUtils.isHourInCategory(it.hour, category) }
                        )
                    timeError = if (timeInvalid) {
                        context.getString(
                            R.string.error_time_between,
                            categoryTimeRange(context, category).orEmpty(),
                            categoryLabel(context, category)
                        )
                    } else {
                        null
                    }
                    if (!nameError && !stockError && !thresholdError && !daysError && !timeInvalid &&
                        stock != null && threshold != null
                    ) {
                        val primaryTime = orderedTimes.firstOrNull() ?: LocalTime.of(8, 0)
                        onSave(
                            Pill(
                                id = pill?.id ?: 0L,
                                name = name.trim(),
                                dosage = dosage.trim(),
                                category = category,
                                hour = primaryTime.hour,
                                minute = primaryTime.minute,
                                daysOfWeek = if (asNeeded) 0 else daysOfWeek,
                                asNeeded = asNeeded,
                                stock = stock,
                                lowStockThreshold = threshold.coerceAtLeast(0),
                                notes = notes.trim(),
                                createdAt = pill?.createdAt ?: System.currentTimeMillis(),
                                timesCsv = if (asNeeded) "" else ScheduleUtils.encodeTimes(orderedTimes)
                            )
                        )
                    }
                }
            ) {
                Text(stringResource(if (isEdit) R.string.action_save_changes else R.string.dialog_add_medication))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun RefillDialog(
    pill: Pill,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var amountText by remember(pill) { mutableStateOf("30") }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_refill_title, pill.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.dialog_refill_desc, stockLabel(pill)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 30, 60).forEach { quickAmount ->
                        FilterChip(
                            selected = amountText == quickAmount.toString(),
                            onClick = {
                                amountText = quickAmount.toString()
                                error = false
                            },
                            label = { Text("+$quickAmount") }
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        amountText = input.filter { it.isDigit() }.take(4)
                        error = false
                    },
                    label = { Text(stringResource(R.string.field_pills_to_add)) },
                    singleLine = true,
                    isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("refill_amount")
                )
                if (error) {
                    Text(
                        text = stringResource(R.string.error_refill_amount),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.testTag("refill_confirm"),
                onClick = {
                    val amount = amountText.toIntOrNull()
                    if (amount == null || amount <= 0) {
                        error = true
                    } else {
                        onConfirm(amount)
                    }
                }
            ) {
                Text(stringResource(R.string.action_add_to_stock))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun DeletePillDialog(
    pill: Pill,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_delete_title, pill.name), fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = stringResource(R.string.dialog_delete_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
