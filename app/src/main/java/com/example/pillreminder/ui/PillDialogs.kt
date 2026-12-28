@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.pillreminder.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils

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
    var hour by remember(pill) { mutableIntStateOf(pill?.hour ?: 8) }
    var minute by remember(pill) { mutableIntStateOf(pill?.minute ?: 0) }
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
                text = if (isEdit) "Edit medication" else "Add medication",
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
                    label = { Text("Medicine name") },
                    singleLine = true,
                    isError = nameError,
                    supportingText = if (nameError) ({ Text("Enter a medicine name") }) else null,
                    modifier = Modifier.fillMaxWidth().testTag("editor_name")
                )
                OutlinedTextField(
                    value = dosage,
                    onValueChange = { dosage = it },
                    label = { Text("Dosage (e.g. 1 tablet, 500 mg)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("editor_dosage")
                )

                Text(
                    text = "Schedule",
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
                                    // Keep the reminder time inside the selected time slot; if the
                                    // current time no longer belongs to it, jump to a sensible one.
                                    if (!ScheduleUtils.isHourInCategory(hour, option)) {
                                        val (defaultHour, defaultMinute) =
                                            ScheduleUtils.defaultTimeForCategory(option)
                                        hour = defaultHour
                                        minute = defaultMinute
                                    }
                                }
                                timeError = null
                                category = option
                            },
                            label = { Text(option) }
                        )
                    }
                }

                if (!asNeeded) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = ScheduleUtils.formatTime12h(hour, minute),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Reminder time — tap to change") },
                            singleLine = true,
                            isError = timeError != null,
                            supportingText = {
                                Text(
                                    text = timeError
                                        ?: "${category} reminders: ${ScheduleUtils.categoryTimeRangeLabel(category)}"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    TimePickerDialog(
                                        context,
                                        { _, hourOfDay, minuteOfHour ->
                                            if (ScheduleUtils.isHourInCategory(hourOfDay, category)) {
                                                hour = hourOfDay
                                                minute = minuteOfHour
                                                timeError = null
                                            } else {
                                                timeError = "Pick a time between " +
                                                    "${ScheduleUtils.categoryTimeRangeLabel(category)} for $category"
                                            }
                                        },
                                        hour,
                                        minute,
                                        DateFormat.is24HourFormat(context)
                                    ).show()
                                }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Repeat",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = ScheduleUtils.repeatLabel(daysOfWeek, false),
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
                                        text = ScheduleUtils.shortDayLabel(index).take(2),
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
                            }) { Text("Every day", fontSize = 12.sp) }
                            TextButton(onClick = {
                                daysOfWeek = ScheduleUtils.WEEKDAYS
                                daysError = false
                            }) { Text("Weekdays", fontSize = 12.sp) }
                            TextButton(onClick = {
                                daysOfWeek = ScheduleUtils.WEEKENDS
                                daysError = false
                            }) { Text("Weekends", fontSize = 12.sp) }
                        }
                        if (daysError) {
                            Text(
                                text = "Pick at least one day of the week",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    Text(
                        text = "As-needed medicines are tracked in Today but do not ring an alarm.",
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
                        label = { Text("Stock count") },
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
                        label = { Text("Low stock at") },
                        singleLine = true,
                        isError = thresholdError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("editor_threshold")
                    )
                }
                if (stockError || thresholdError) {
                    Text(
                        text = "Stock and low-stock alert must be whole numbers",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (e.g. take with food)") },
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
                    val timeInvalid = !asNeeded && !ScheduleUtils.isHourInCategory(hour, category)
                    timeError = if (timeInvalid) {
                        "Pick a time between ${ScheduleUtils.categoryTimeRangeLabel(category)} for $category"
                    } else {
                        null
                    }
                    if (!nameError && !stockError && !thresholdError && !daysError && !timeInvalid &&
                        stock != null && threshold != null
                    ) {
                        onSave(
                            Pill(
                                id = pill?.id ?: 0L,
                                name = name.trim(),
                                dosage = dosage.trim(),
                                category = category,
                                hour = hour,
                                minute = minute,
                                daysOfWeek = if (asNeeded) 0 else daysOfWeek,
                                asNeeded = asNeeded,
                                stock = stock,
                                lowStockThreshold = threshold.coerceAtLeast(0),
                                notes = notes.trim(),
                                createdAt = pill?.createdAt ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            ) {
                Text(if (isEdit) "Save changes" else "Add medication")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
        title = { Text("Refill ${pill.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Currently ${stockLabel(pill).lowercase()}. How many pills are you adding?",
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
                    label = { Text("Pills to add") },
                    singleLine = true,
                    isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("refill_amount")
                )
                if (error) {
                    Text(
                        text = "Enter an amount greater than 0",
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
                Text("Add to stock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
        title = { Text("Delete ${pill.name}?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "This cancels its reminder and removes its dose history. This cannot be undone.",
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
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
