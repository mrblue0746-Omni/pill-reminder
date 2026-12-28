package com.example.pillreminder.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.pillreminder.util.StockForecast
import java.time.LocalDateTime

/** Schedules a single inexact repeating daily check for refill reminders. */
object RefillReminderScheduler {
    private const val TAG = "RefillScheduler"
    private const val REQUEST_CODE = 91_000

    fun ensureScheduled(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(appContext, RefillCheckReceiver::class.java)
            .setAction(RefillCheckReceiver.ACTION_CHECK_REFILL)
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                StockForecast.nextDailyCheckMillis(LocalDateTime.now()),
                AlarmManager.INTERVAL_DAY,
                pendingIntent
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not schedule refill check", e)
        }
    }
}
