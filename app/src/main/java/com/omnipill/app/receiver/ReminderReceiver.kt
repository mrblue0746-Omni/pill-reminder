package com.omnipill.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.omnipill.app.PillApp
import com.omnipill.app.R
import com.omnipill.app.data.DoseLog
import com.omnipill.app.data.Pill
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.ScheduleUtils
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
                val localized = AppLocale.wrap(context.applicationContext)
                val slotKey = intent.getStringExtra(EXTRA_SLOT_KEY)?.takeIf { it.isNotBlank() }
                    ?: pill?.let { defaultSlotKey(it) }
                    ?: ""
                val slotTime = ScheduleUtils.parseSlotKey(slotKey)
                when (action) {
                    ACTION_TAKE -> if (pill != null) {
                        val taken = repository.takeDose(pill, parseDate(intent, repository.today()), slotTime)
                        ReminderNotifications.cancel(context, pillId, slotKey)
                        if (taken) toast(
                            context,
                            localized.getString(R.string.toast_dose_taken, pill.name)
                        )
                    }
                    ACTION_SKIP -> if (pill != null) {
                        repository.skipDose(pill, parseDate(intent, repository.today()), slotTime)
                        ReminderNotifications.cancel(context, pillId, slotKey)
                        toast(
                            context,
                            localized.getString(R.string.toast_dose_skipped, pill.name)
                        )
                    }
                    ACTION_SNOOZE -> if (pill != null && !pill.asNeeded) {
                        ReminderNotifications.cancel(context, pillId, slotKey)
                        app.scheduler.snooze(pillId, SNOOZE_MINUTES, slotKey)
                        toast(
                            context,
                            localized.getString(R.string.toast_dose_snoozed, pill.name, SNOOZE_MINUTES)
                        )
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

        const val ACTION_REMINDER = "com.omnipill.app.action.REMINDER"
        const val ACTION_TAKE = "com.omnipill.app.action.TAKE"
        const val ACTION_SKIP = "com.omnipill.app.action.SKIP"
        const val ACTION_SNOOZE = "com.omnipill.app.action.SNOOZE"

        const val EXTRA_PILL_ID = "pill_id"
        const val EXTRA_DATE_KEY = "date_key"
        const val EXTRA_SLOT_KEY = "slot_key"
        const val EXTRA_SNOOZED = "snoozed"
    }
}
