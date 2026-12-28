@file:OptIn(ExperimentalMaterial3Api::class)

package com.omnipill.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.omnipill.app.R
import com.omnipill.app.data.DoseLog
import com.omnipill.app.data.Pill
import com.omnipill.app.util.ScheduleUtils
import com.omnipill.app.util.StockForecast
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Composable
fun TodayScreen(
    pills: List<Pill>,
    logs: List<DoseLog>,
    today: LocalDate,
    resumeTick: Int,
    onAdd: () -> Unit,
    onTake: (Pill, LocalTime?) -> Unit,
    onSkip: (Pill, LocalTime?) -> Unit,
    onUndo: (Pill, LocalTime?) -> Unit,
    onDayRollover: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            val latest = LocalDateTime.now()
            // Only trigger recomposition when the displayed minute actually changes.
            if (latest.minute != now.minute || latest.hour != now.hour || latest.toLocalDate() != now.toLocalDate()) {
                now = latest
            }
            if (latest.toLocalDate() != today) onDayRollover()
        }
    }

    val logsBySlot = remember(logs) { logs.associateBy { it.pillId to it.slotKey } }
    val scheduledDoses = remember(pills, today) {
        pills.filter { ScheduleUtils.isScheduledOn(it, today) }
            .flatMap { pill ->
                ScheduleUtils.timesFor(pill).map { time -> ScheduledDose(pill, time) }
            }
            .sortedWith(
                compareBy<ScheduledDose> { it.time }
                    .thenBy { it.pill.name.lowercase() }
            )
    }
    val asNeededPills = remember(pills) {
        pills.filter { it.asNeeded }.sortedBy { it.name.lowercase() }
    }
    val takenCount = remember(scheduledDoses, logsBySlot) {
        scheduledDoses.count { dose ->
            logsBySlot[dose.pill.id to ScheduleUtils.slotKey(dose.time)]?.status == DoseLog.STATUS_TAKEN
        }
    }
    val sections = remember(scheduledDoses, logsBySlot) {
        ScheduleUtils.CATEGORIES
            .filter { it != ScheduleUtils.CATEGORY_AS_NEEDED }
            .mapNotNull { category ->
                val items = scheduledDoses.filter { it.pill.category == category }
                if (items.isEmpty()) {
                    null
                } else {
                    TodaySection(
                        category = category,
                        doses = items,
                        taken = items.count { dose ->
                            logsBySlot[dose.pill.id to ScheduleUtils.slotKey(dose.time)]?.status ==
                                DoseLog.STATUS_TAKEN
                        }
                    )
                }
            }
    }

    val notificationsEnabled = remember(resumeTick) {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val exactAlarmsAllowed = remember(resumeTick) { areExactAlarmsAllowed(context) }

    if (pills.isEmpty()) {
        // Keep the onboarding state out of the LazyColumn so item keys never mix with the list.
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TodaySummaryCard(date = today, taken = 0, total = 0)
            if (!notificationsEnabled || !exactAlarmsAllowed) {
                PermissionCard(
                    notificationsEnabled = notificationsEnabled,
                    exactAlarmsAllowed = exactAlarmsAllowed,
                    onEnableNotifications = { openNotificationSettings(context) },
                    onEnableExactAlarms = { openExactAlarmSettings(context) }
                )
            }
            EmptyState(
                title = stringResource(R.string.today_empty_title),
                message = stringResource(R.string.today_empty_message),
                action = {
                    Button(onClick = onAdd) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.today_add_first))
                    }
                }
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "summary") {
            TodaySummaryCard(date = today, taken = takenCount, total = scheduledDoses.size)
        }

        if (!notificationsEnabled || !exactAlarmsAllowed) {
            item(key = "permissions") {
                PermissionCard(
                    notificationsEnabled = notificationsEnabled,
                    exactAlarmsAllowed = exactAlarmsAllowed,
                    onEnableNotifications = { openNotificationSettings(context) },
                    onEnableExactAlarms = { openExactAlarmSettings(context) }
                )
            }
        }

        if (scheduledDoses.isEmpty()) {
            item(key = "nothing_scheduled") {
                InfoCard(
                    title = stringResource(R.string.today_nothing_scheduled_title),
                    message = if (asNeededPills.isEmpty()) {
                        stringResource(R.string.today_nothing_scheduled_no_asneeded)
                    } else {
                        stringResource(R.string.today_nothing_scheduled_with_asneeded)
                    }
                )
            }
        }
        sections.forEach { section ->
            item(key = "header_${section.category}") {
                SectionTitle(
                    text = categoryLabel(section.category),
                    trailing = stringResource(R.string.today_section_progress, section.taken, section.doses.size),
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp)
                )
            }
            items(
                section.doses,
                key = { dose -> "dose_${dose.pill.id}_${ScheduleUtils.slotKey(dose.time)}" }
            ) { dose ->
                val slotKey = ScheduleUtils.slotKey(dose.time)
                DoseCard(
                    pill = dose.pill,
                    time = dose.time,
                    log = logsBySlot[dose.pill.id to slotKey],
                    today = today,
                    now = now,
                    onTake = { onTake(dose.pill, dose.time) },
                    onSkip = { onSkip(dose.pill, dose.time) },
                    onUndo = { onUndo(dose.pill, dose.time) }
                )
            }
        }
        if (asNeededPills.isNotEmpty()) {
            item(key = "header_as_needed") {
                SectionTitle(
                    text = stringResource(R.string.today_as_needed),
                    trailing = stringResource(R.string.today_no_reminder),
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp)
                )
            }
            items(asNeededPills, key = { "as_needed_${it.id}" }) { pill ->
                DoseCard(
                    pill = pill,
                    time = null,
                    log = logsBySlot[pill.id to ScheduleUtils.SLOT_AS_NEEDED],
                    today = today,
                    now = now,
                    onTake = { onTake(pill, null) },
                    onSkip = { onSkip(pill, null) },
                    onUndo = { onUndo(pill, null) }
                )
            }
        }
    }
}

private data class ScheduledDose(
    val pill: Pill,
    val time: LocalTime
)

private data class TodaySection(
    val category: String,
    val doses: List<ScheduledDose>,
    val taken: Int
)

@Composable
private fun TodaySummaryCard(date: LocalDate, taken: Int, total: Int) {
    val fraction = if (total > 0) taken.toFloat() / total else 0f
    val percent = if (total > 0) (fraction * 100).toInt() else 0
    val summaryState = when {
        total == 0 -> stringResource(R.string.summary_no_doses)
        taken == total -> stringResource(R.string.summary_all_taken_state, taken, total)
        else -> stringResource(R.string.summary_progress_state, taken, total, percent)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { stateDescription = summaryState },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ScheduleUtils.formatFriendlyDate(date),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            total == 0 -> stringResource(R.string.summary_no_doses)
                            taken == total -> stringResource(R.string.summary_all_taken)
                            else -> stringResource(R.string.summary_doses_taken, taken, total)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (total > 0) {
                    Spacer(Modifier.width(12.dp))
                    Box(modifier = Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = fraction,
                            modifier = Modifier.size(58.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                            strokeWidth = 6.dp
                        )
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            if (total > 0) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = fraction,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    notificationsEnabled: Boolean,
    exactAlarmsAllowed: Boolean,
    onEnableNotifications: () -> Unit,
    onEnableExactAlarms: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.permission_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Spacer(Modifier.height(4.dp))
            val message = when {
                !notificationsEnabled && !exactAlarmsAllowed ->
                    stringResource(R.string.permission_message_both)
                !notificationsEnabled ->
                    stringResource(R.string.permission_message_notifications)
                else ->
                    stringResource(R.string.permission_message_exact)
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                val buttonColors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
                if (!exactAlarmsAllowed) {
                    TextButton(onClick = onEnableExactAlarms, colors = buttonColors) {
                        Text(stringResource(R.string.permission_allow_exact), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (!notificationsEnabled) {
                    TextButton(onClick = onEnableNotifications, colors = buttonColors) {
                        Text(stringResource(R.string.permission_allow_notifications), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DoseCard(
    pill: Pill,
    time: LocalTime?,
    log: DoseLog?,
    today: LocalDate,
    now: LocalDateTime,
    onTake: () -> Unit,
    onSkip: () -> Unit,
    onUndo: () -> Unit
) {
    val taken = log != null && log.status == DoseLog.STATUS_TAKEN
    val skipped = log != null && log.status == DoseLog.STATUS_SKIPPED
    val scheduledDateTime = time?.let { now.toLocalDate().atTime(it) }
    val overdue = log == null && !pill.asNeeded && scheduledDateTime != null &&
        scheduledDateTime.isBefore(now)

    val containerColor = when {
        taken -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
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
                        if (overdue) {
                            Spacer(Modifier.width(8.dp))
                            StatusBadge(text = stringResource(R.string.badge_overdue), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    val detail = buildList {
                        if (pill.dosage.isNotBlank()) add(pill.dosage)
                        if (time != null) add(ScheduleUtils.timeLabel(time))
                    }.joinToString(" • ")
                    if (detail.isNotEmpty()) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (pill.notes.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = pill.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (pill.stock <= 0) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.today_out_of_stock_hint),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else if (isLowStock(pill)) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.stock_low, pill.stock),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    if (pill.stock > 0 && StockForecast.needsRefill(pill, today)) {
                        val forecastText = forecastLabel(pill, today)
                        if (forecastText != null) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = forecastText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            when {
                taken -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.today_taken_at, ScheduleUtils.formatClockTime(log!!.loggedAt)),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onUndo) { Text(stringResource(R.string.action_undo)) }
                }
                skipped -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.today_skipped),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onUndo) { Text(stringResource(R.string.action_undo)) }
                }
                else -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (overdue) {
                        Text(
                            text = stringResource(R.string.today_missed_dose),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (!pill.asNeeded) {
                        OutlinedButton(
                            onClick = onSkip,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Text(stringResource(R.string.action_skip))
                        }
                    }
                    Button(
                        onClick = onTake,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(if (pill.asNeeded) R.string.action_log_dose else R.string.action_take))
                    }
                }
            }
        }
    }
}

private fun openAppDetails(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
}


