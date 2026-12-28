package com.omnipill.app.ui

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnipill.app.R

/** SharedPreferences file for small UI preferences (startup tip visibility, etc.). */
const val PREF_RELIABILITY = "pill_reminder_prefs"
const val KEY_HIDE_STARTUP_RELIABILITY = "hide_startup_reliability_tip"

/** True when the system no longer applies battery optimisation (Doze / background limits) to the app. */
fun isBatteryOptimizationDisabled(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

/** True when the app may schedule exact alarms ("Alarms & reminders" permission on Android 12+). */
fun areExactAlarmsAllowed(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
    return alarmManager.canScheduleExactAlarms()
}

/** Opens the system "Alarms & reminders" permission screen for this app. */
fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppInfo(context) }
    } else {
        openAppInfo(context)
    }
}

private fun autostartIntents(packageName: String): List<Intent> = listOf(
    Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
    Intent().setComponent(
        ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity"
        )
    ),
    Intent("com.meizu.safe.security.SHOW_APPSEC").putExtra("packageName", packageName)
)

/** True when this phone exposes an OEM autostart screen we can open directly. */
fun hasAutostartSettings(context: Context): Boolean =
    autostartIntents(context.packageName).any { it.resolveActivity(context.packageManager) != null }

fun openAppInfo(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** Opens the system battery optimisation screen, falling back to this app's info page. */
fun openBatterySettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure { openAppInfo(context) }
}

/** Opens the OEM autostart manager (MIUI/HyperOS, Meizu), falling back to this app's info page. */
fun openAutostartSettings(context: Context) {
    autostartIntents(context.packageName).forEach { intent ->
        val launched = runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (launched) return
    }
    openAppInfo(context)
}

/**
 * "Keep reminders reliable" info dialog: explains how to stop HyperOS / MIUI and other aggressive
 * battery savers from delaying or silencing dose reminders. Shown when the app starts and reopened
 * from the info icon in the top bar. No text fields inside, so it is easy to drive from UI tests.
 */
@Composable
fun ReliabilityDialog(
    exactAlarmsAllowed: Boolean,
    batteryOptimizationDisabled: Boolean,
    showAutostart: Boolean,
    startupTipHidden: Boolean,
    onDismiss: () -> Unit,
    onDontShowAgain: () -> Unit,
    onEnableExactAlarms: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAutostartSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Notifications, contentDescription = null) },
        title = { Text(stringResource(R.string.reliability_title), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.reliability_intro),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(10.dp))
                StatusRow(
                    label = stringResource(R.string.reliability_alarms),
                    ok = exactAlarmsAllowed,
                    okText = stringResource(R.string.reliability_alarms_ok),
                    problemText = stringResource(R.string.reliability_alarms_problem),
                    actionLabel = if (exactAlarmsAllowed) null else stringResource(R.string.action_allow),
                    onAction = onEnableExactAlarms
                )
                Spacer(Modifier.height(6.dp))
                StatusRow(
                    label = stringResource(R.string.reliability_battery),
                    ok = batteryOptimizationDisabled,
                    okText = stringResource(R.string.reliability_battery_ok),
                    problemText = stringResource(R.string.reliability_battery_problem),
                    actionLabel = stringResource(R.string.action_settings),
                    onAction = onOpenBatterySettings
                )
                if (showAutostart) {
                    Spacer(Modifier.height(6.dp))
                    StatusRow(
                        label = stringResource(R.string.reliability_autostart),
                        ok = null,
                        okText = "",
                        problemText = stringResource(R.string.reliability_autostart_problem),
                        actionLabel = stringResource(R.string.action_open),
                        onAction = onOpenAutostartSettings
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.reliability_restart_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_got_it), fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = if (startupTipHidden) {
            null
        } else {
            { TextButton(onClick = onDontShowAgain) { Text(stringResource(R.string.reliability_dont_show)) } }
        }
    )
}

/** One permission/setting line inside [ReliabilityDialog]: status icon, label, state text and an action. */
@Composable
private fun StatusRow(
    label: String,
    ok: Boolean?,
    okText: String,
    problemText: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    val tint = when (ok) {
        true -> MaterialTheme.colorScheme.primary
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (ok != null) {
            Icon(
                imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            val detail = if (ok == true) okText else problemText
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ok == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
