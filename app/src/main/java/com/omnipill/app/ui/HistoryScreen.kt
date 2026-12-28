@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.omnipill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnipill.app.data.DoseLog
import com.omnipill.app.data.Pill
import com.omnipill.app.util.AdherenceDay
import com.omnipill.app.util.AdherenceSummary
import com.omnipill.app.util.ScheduleUtils
import com.omnipill.app.R
import com.omnipill.app.report.ReportSharer
import com.omnipill.app.util.computeAdherence
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import android.widget.Toast

@Composable
fun HistoryScreen(
    pills: List<Pill>,
    logs: List<DoseLog>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val thirtyDay = remember(pills, logs, today) { computeAdherence(pills, logs, today, 30) }
    val sevenDay = remember(thirtyDay) {
        val days = thirtyDay.days.takeLast(7)
        AdherenceSummary(days = days, taken = days.sumOf { it.taken }, expected = days.sumOf { it.expected })
    }
    val skippedLast7 = remember(logs, today) {
        val from = today.minusDays(6).toString()
        logs.count { it.status == DoseLog.STATUS_SKIPPED && it.dateKey >= from }
    }
    val recentLogs = remember(logs) { logs.take(40) }
    val grouped = remember(recentLogs) {
        recentLogs.groupBy { it.dateKey }.toList().sortedByDescending { it.first }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    title = stringResource(R.string.history_7_day_title),
                    percent = sevenDay.percent,
                    caption = stringResource(R.string.history_doses_taken_caption, sevenDay.taken, sevenDay.expected),
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    title = stringResource(R.string.history_30_day_title),
                    percent = thirtyDay.percent,
                    caption = stringResource(R.string.history_doses_taken_caption, thirtyDay.taken, thirtyDay.expected),
                    container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    content = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "chart") {
            WeeklyChartCard(days = sevenDay.days, today = today, skipped = skippedLast7)
        }

        item(key = "report") {
            AdherenceReportCard(
                pills = pills,
                logs = logs,
                today = today
            )
        }

        item(key = "recent_header") {
            SectionTitle(
                text = stringResource(R.string.history_recent_activity),
                trailing = if (recentLogs.isEmpty()) null
                else stringResource(R.string.history_last_entries, recentLogs.size),
                modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp)
            )
        }

        if (grouped.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    title = stringResource(R.string.history_empty_title),
                    message = stringResource(R.string.history_empty_message)
                )
            }
        } else {
            grouped.forEach { (dateKey, dayLogs) ->
                item(key = "date_$dateKey") {
                    Text(
                        text = dayHeading(dateKey, today),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp)
                    )
                }
                dayLogs.forEach { log ->
                    item(key = "log_${log.id}_${log.pillId}_${log.dateKey}_${log.slotKey}") {
                        ActivityRow(log = log)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    title: String,
    percent: Int?,
    caption: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = content.copy(alpha = 0.8f),
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (percent == null) "—" else "$percent%",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = content
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = content.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun WeeklyChartCard(days: List<AdherenceDay>, today: LocalDate, skipped: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.history_last_7_days),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (skipped > 0) stringResource(R.string.history_skipped_count, skipped)
                    else stringResource(R.string.history_taken_scheduled),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(124.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                days.forEach { day ->
                    val fraction = if (day.expected > 0) day.taken.toFloat() / day.expected else 0f
                    val barColor = when {
                        day.expected == 0 -> MaterialTheme.colorScheme.outlineVariant
                        day.taken >= day.expected -> MaterialTheme.colorScheme.primary
                        day.taken > 0 -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                    }
                    val isToday = day.date == today
                    val dayDescription = stringResource(
                        R.string.history_day_description,
                        day.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())),
                        day.taken,
                        day.expected
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clearAndSetSemantics { contentDescription = dayDescription },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f))
                            ) {
                                if (day.expected > 0) {
                                    val barModifier = if (day.taken == 0) {
                                        Modifier.fillMaxWidth().height(5.dp)
                                    } else {
                                        Modifier.fillMaxWidth().fillMaxHeight(fraction.coerceAtLeast(0.1f))
                                    }
                                    Box(
                                        modifier = barModifier
                                            .align(Alignment.BottomCenter)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(barColor)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = day.date.format(DateTimeFormatter.ofPattern("EE", Locale.getDefault())),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = if (isToday) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${day.taken}/${day.expected}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(log: DoseLog) {
    val taken = log.status == DoseLog.STATUS_TAKEN
    val accent = if (taken) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (taken) Icons.Default.CheckCircle else Icons.Default.Close,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (taken) R.string.history_log_taken else R.string.history_log_skipped,
                        log.pillName
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val slotTime = ScheduleUtils.parseSlotKey(log.slotKey)
                val subtitle = buildString {
                    if (log.dosage.isNotBlank()) append(log.dosage).append(" • ")
                    if (slotTime != null) append(ScheduleUtils.timeLabel(slotTime)).append(" • ")
                    append(ScheduleUtils.formatClockTime(log.loggedAt))
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun dayHeading(dateKey: String, today: LocalDate): String {
    val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return dateKey
    return when (date) {
        today -> stringResource(R.string.history_today, ScheduleUtils.formatFriendlyDate(date))
        today.minusDays(1) -> stringResource(R.string.history_yesterday, ScheduleUtils.formatFriendlyDate(date))
        else -> ScheduleUtils.formatFriendlyDate(date)
    }
}

@Composable
private fun AdherenceReportCard(
    pills: List<Pill>,
    logs: List<DoseLog>,
    today: LocalDate
) {
    var rangeDays by rememberSaveable { mutableIntStateOf(30) }
    val context = LocalContext.current
    fun share(format: String) {
        runCatching {
            if (format == "csv") {
                ReportSharer.shareCsv(context, pills, logs, today, rangeDays)
            } else {
                ReportSharer.sharePdf(context, pills, logs, today, rangeDays)
            }
        }.onFailure { error ->
            Toast.makeText(
                context,
                context.getString(R.string.report_error, error.message ?: context.getString(R.string.error_unknown)),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(R.string.report_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.report_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = rangeDays == 7,
                    onClick = { rangeDays = 7 },
                    label = { Text(stringResource(R.string.report_7_days)) }
                )
                FilterChip(
                    selected = rangeDays == 30,
                    onClick = { rangeDays = 30 },
                    label = { Text(stringResource(R.string.report_30_days)) }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { share("csv") },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.share_csv)) }
                OutlinedButton(
                    onClick = { share("pdf") },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.share_pdf)) }
            }
        }
    }
}
