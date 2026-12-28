@file:OptIn(ExperimentalMaterial3Api::class)

package com.omnipill.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnipill.app.R
import com.omnipill.app.data.Pill
import com.omnipill.app.util.ScheduleUtils
import com.omnipill.app.util.StockForecast
import java.time.LocalDate

private const val FILTER_ALL = "All"
private const val FILTER_LOW_STOCK = "Low stock"
private const val FILTER_REFILL_DUE = "Refill due"

@Composable
fun MedicinesScreen(
    pills: List<Pill>,
    today: LocalDate,
    onEdit: (Pill) -> Unit,
    onRefill: (Pill) -> Unit,
    onDelete: (Pill) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    var filter by rememberSaveable { mutableStateOf(FILTER_ALL) }
    val filters = remember {
        listOf(FILTER_ALL) + ScheduleUtils.CATEGORIES + listOf(FILTER_LOW_STOCK, FILTER_REFILL_DUE)
    }
    val counts = remember(pills, today) {
        buildMap {
            put(FILTER_ALL, pills.size)
            put(FILTER_LOW_STOCK, pills.count { isLowStock(it) })
            put(FILTER_REFILL_DUE, pills.count { StockForecast.needsRefill(it, today) })
            ScheduleUtils.CATEGORIES.forEach { option ->
                put(option, pills.count { it.category == option })
            }
        }
    }
    val visible = remember(pills, filter, today) {
        when (filter) {
            FILTER_ALL -> pills
            FILTER_LOW_STOCK -> pills.filter { isLowStock(it) }
            FILTER_REFILL_DUE -> pills.filter { StockForecast.needsRefill(it, today) }
            else -> pills.filter { it.category == filter }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { option ->
                val count = counts[option] ?: 0
                val label = filterLabel(option)
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = { Text(if (count > 0 || option == FILTER_ALL) "$label ($count)" else label) }
                )
            }
        }

        if (visible.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                if (pills.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.medicines_empty_title),
                        message = stringResource(R.string.medicines_empty_message)
                    )
                } else {
                    EmptyState(
                        title = stringResource(R.string.medicines_nothing_title),
                        message = when (filter) {
                            FILTER_LOW_STOCK -> stringResource(R.string.medicines_no_low_stock)
                            FILTER_REFILL_DUE -> stringResource(R.string.medicines_no_refill_due)
                            else -> stringResource(R.string.medicines_no_group)
                        }
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { pill ->
                    MedicineCard(
                        pill = pill,
                        today = today,
                        onEdit = { onEdit(pill) },
                        onRefill = { onRefill(pill) },
                        onDelete = { onDelete(pill) }
                    )
                }
            }
        }
    }
}

@Composable
private fun filterLabel(option: String): String = when (option) {
    FILTER_ALL -> stringResource(R.string.filter_all)
    FILTER_LOW_STOCK -> stringResource(R.string.filter_low_stock)
    FILTER_REFILL_DUE -> stringResource(R.string.filter_refill_due)
    else -> categoryLabel(option)
}

@Composable
private fun MedicineCard(
    pill: Pill,
    today: LocalDate,
    onEdit: () -> Unit,
    onRefill: () -> Unit,
    onDelete: () -> Unit
) {
    val low = isLowStock(pill)
    val refillDue = StockForecast.needsRefill(pill, today)
    val forecastText = forecastLabel(pill, today)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                PillAvatar(category = pill.category)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = pill.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        CategoryBadge(category = pill.category)
                    }
                    if (pill.dosage.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = pill.dosage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (pill.asNeeded) {
                            stringResource(R.string.medicines_when_needed_no_alarm)
                        } else {
                            "${ScheduleUtils.timeLabels(pill)} • ${repeatLabel(pill.daysOfWeek, false)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (forecastText != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = forecastText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (refillDue) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (refillDue) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (pill.notes.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = pill.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stockLabel(pill),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        pill.stock <= 0 -> MaterialTheme.colorScheme.error
                        low -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRefill) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_refill))
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_edit))
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.cd_delete_medicine, pill.name),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
