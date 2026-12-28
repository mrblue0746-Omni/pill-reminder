package com.example.pillreminder.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.pillreminder.PillApp
import com.example.pillreminder.data.DoseLog
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Handles reminder alarms and the notification actions (Take / Snooze / Skip).
 * After a reminder fires the next occurrence for that pill is scheduled again.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pillId = intent.getLongExtra(EXTRA_PILL_ID, -1L)
        if (pillId <= 0L) return
        val action = intent.action ?: ACTION_REMINDER
        val app = context.applicationContext as PillApp
        val repository = app.repository
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pill = repository.getPill(pillId)
                val slotKey = intent.getStringExtra(EXTRA_SLOT_KEY)?.takeIf { it.isNotBlank() }
                    ?: pill?.let { defaultSlotKey(it) }
                    ?: ""
                val slotTime = ScheduleUtils.parseSlotKey(slotKey)
                when (action) {
                    ACTION_TAKE -> if (pill != null) {
                        val taken = repository.takeDose(pill, parseDate(intent, repository.today()), slotTime)
                        ReminderNotifications.cancel(context, pillId, slotKey)
                        if (taken) toast(context, "${pill.name} marked as taken")
                    }
                    ACTION_SKIP -> if (pill != null) {
                        repository.skipDose(pill, parseDate(intent, repository.today()), slotTime)
                        ReminderNotifications.cancel(context, pillId, slotKey)
                        toast(context, "${pill.name} skipped for this dose")
                    }
                    ACTION_SNOOZE -> if (pill != null && !pill.asNeeded) {
                        ReminderNotifications.cancel(context, pillId, slotKey)
                        app.scheduler.snooze(pillId, SNOOZE_MINUTES, slotKey)
                        toast(context, "${pill.name}: snoozed for $SNOOZE_MINUTES minutes")
                    }
                    else -> if (pill != null && !pill.asNeeded) {
                        val todayKey = ScheduleUtils.dateKey(repository.today())
                        val log = repository.getLog(pillId, todayKey, slotKey)
                        val handled = log != null &&
                            (log.status == DoseLog.STATUS_TAKEN || log.status == DoseLog.STATUS_SKIPPED)
                        if (!handled) {
                            ReminderNotifications.show(
                                context = context,
                                pill = pill,
                                dateKey = todayKey,
                                slotKey = slotKey,
                                snoozed = intent.getBooleanExtra(EXTRA_SNOOZED, false)
                            )
                        }
                        // Re-arm for the next scheduled occurrence of every slot.
                        app.scheduler.schedule(pill)
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to handle reminder action $action", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun defaultSlotKey(pill: Pill): String =
        if (pill.asNeeded) ScheduleUtils.SLOT_AS_NEEDED
        else ScheduleUtils.slotKey(ScheduleUtils.timesFor(pill).first())

    private fun parseDate(intent: Intent, fallback: LocalDate): LocalDate {
        val raw = intent.getStringExtra(EXTRA_DATE_KEY) ?: return fallback
        return try {
            LocalDate.parse(raw)
        } catch (e: Exception) {
            fallback
        }
    }

    private fun toast(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "ReminderReceiver"
        const val SNOOZE_MINUTES = 10

        const val ACTION_REMINDER = "com.example.pillreminder.action.REMINDER"
        const val ACTION_TAKE = "com.example.pillreminder.action.TAKE"
        const val ACTION_SKIP = "com.example.pillreminder.action.SKIP"
        const val ACTION_SNOOZE = "com.example.pillreminder.action.SNOOZE"

        const val EXTRA_PILL_ID = "pill_id"
        const val EXTRA_DATE_KEY = "date_key"
        const val EXTRA_SLOT_KEY = "slot_key"
        const val EXTRA_SNOOZED = "snoozed"
    }
}
