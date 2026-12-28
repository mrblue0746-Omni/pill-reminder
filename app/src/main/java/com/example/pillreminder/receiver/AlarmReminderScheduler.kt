package com.example.pillreminder.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.pillreminder.data.Pill
import com.example.pillreminder.data.ReminderScheduler
import com.example.pillreminder.util.ScheduleUtils
import java.time.LocalDateTime

/** Schedules one-shot exact alarms with AlarmManager and re-schedules them when they fire. */
class AlarmReminderScheduler(context: Context) : ReminderScheduler {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun schedule(pill: Pill) {
        val triggerAt = ScheduleUtils.nextTriggerMillis(pill, LocalDateTime.now()) ?: return
        alarmManager.cancel(reminderPendingIntent(pill.id))
        setAlarm(triggerAt, reminderPendingIntent(pill.id))
    }

    override fun cancel(pillId: Long) {
        alarmManager.cancel(reminderPendingIntent(pillId))
        alarmManager.cancel(snoozePendingIntent(pillId))
    }

    override fun snooze(pillId: Long, delayMinutes: Int) {
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        setAlarm(triggerAt, snoozePendingIntent(pillId))
    }

    private fun reminderPendingIntent(pillId: Long): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMINDER
            putExtra(ReminderReceiver.EXTRA_PILL_ID, pillId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            pillId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun snoozePendingIntent(pillId: Long): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMINDER
            putExtra(ReminderReceiver.EXTRA_PILL_ID, pillId)
            putExtra(ReminderReceiver.EXTRA_SNOOZED, true)
        }
        return PendingIntent.getBroadcast(
            appContext,
            SNOOZE_REQUEST_OFFSET + pillId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun setAlarm(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                // Exact alarms are not permitted: fall back to an inexact idle-safe alarm.
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm not permitted, falling back to inexact alarm", e)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    companion object {
        private const val TAG = "AlarmScheduler"
        private const val SNOOZE_REQUEST_OFFSET = 100_000
    }
}
