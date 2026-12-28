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

/**
 * Schedules one-shot exact alarms for every daily time of a pill and re-schedules them when
 * they fire. Scheduled request codes are remembered per pill so a schedule change or delete can
 * cancel every old slot.
 */
class AlarmReminderScheduler(context: Context) : ReminderScheduler {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun schedule(pill: Pill) {
        cancel(pill.id)
        if (pill.asNeeded || pill.daysOfWeek == 0) return
        val now = LocalDateTime.now()
        val codes = mutableSetOf<Int>()
        ScheduleUtils.timesFor(pill).forEach { time ->
            val triggerAt = ScheduleUtils.nextTriggerMillis(pill, time, now)
            if (triggerAt != null) {
                val slotKey = ScheduleUtils.slotKey(time)
                val code = reminderRequestCode(pill.id, slotKey)
                setAlarm(triggerAt, reminderPendingIntent(pill.id, slotKey, code))
                codes += code
            }
        }
        if (codes.isNotEmpty()) {
            prefs.edit().putStringSet(prefsKey(pill.id), codes.map(Int::toString).toSet()).apply()
        }
    }

    override fun cancel(pillId: Long) {
        val stored = prefs.getStringSet(prefsKey(pillId), emptySet()).orEmpty().toSet()
        stored.forEach { raw ->
            raw.toIntOrNull()?.let { code -> cancelRequestCode(code) }
        }
        cancelLegacyRequests(pillId)
        prefs.edit().remove(prefsKey(pillId)).apply()
    }

    /** Cancels alarms scheduled by versions before multi-time support (request codes based on pill id). */
    private fun cancelLegacyRequests(pillId: Long) {
        listOf(pillId.toInt(), LEGACY_SNOOZE_REQUEST_OFFSET + pillId.toInt()).forEach { code ->
            cancelRequestCode(code)
        }
    }

    override fun snooze(pillId: Long, delayMinutes: Int, slotKey: String) {
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        val code = snoozeRequestCode(pillId, slotKey)
        setAlarm(triggerAt, snoozePendingIntent(pillId, slotKey, code))
        addTrackedCode(pillId, code)
    }

    private fun addTrackedCode(pillId: Long, code: Int) {
        val existing = prefs.getStringSet(prefsKey(pillId), emptySet()).orEmpty().toMutableSet()
        existing += code.toString()
        prefs.edit().putStringSet(prefsKey(pillId), existing).apply()
    }

    private fun cancelRequestCode(code: Int) {
        val intent = Intent(appContext, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_REMINDER)
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            code,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        pendingIntent?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun reminderPendingIntent(pillId: Long, slotKey: String, code: Int): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMINDER
            putExtra(ReminderReceiver.EXTRA_PILL_ID, pillId)
            putExtra(ReminderReceiver.EXTRA_SLOT_KEY, slotKey)
        }
        return PendingIntent.getBroadcast(
            appContext,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun snoozePendingIntent(pillId: Long, slotKey: String, code: Int): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMINDER
            putExtra(ReminderReceiver.EXTRA_PILL_ID, pillId)
            putExtra(ReminderReceiver.EXTRA_SLOT_KEY, slotKey)
            putExtra(ReminderReceiver.EXTRA_SNOOZED, true)
        }
        return PendingIntent.getBroadcast(
            appContext,
            code,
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

    private fun minuteOfDay(slotKey: String): Int =
        ScheduleUtils.parseSlotKey(slotKey)?.let { it.hour * 60 + it.minute } ?: 1500

    private fun reminderRequestCode(pillId: Long, slotKey: String): Int =
        ((pillId % 100_000L).toInt() * 10_000) + minuteOfDay(slotKey) + 1

    private fun snoozeRequestCode(pillId: Long, slotKey: String): Int =
        500_000_000 + ((pillId % 10_000L).toInt() * 10_000) + minuteOfDay(slotKey) + 1

    private fun prefsKey(pillId: Long): String = "alarm_codes_$pillId"

    companion object {
        private const val TAG = "AlarmScheduler"
        private const val PREFS_NAME = "alarm_scheduler_prefs"
        private const val LEGACY_SNOOZE_REQUEST_OFFSET = 100_000
    }
}
