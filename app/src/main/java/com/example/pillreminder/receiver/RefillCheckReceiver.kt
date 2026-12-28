package com.example.pillreminder.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.pillreminder.PillApp
import com.example.pillreminder.widget.PillWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Runs once a day (inexact alarm) to post or clear refill reminders based on current stock and
 * the schedule forecast. Flexible timing keeps it battery friendly and free of exact-alarm needs.
 */
class RefillCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CHECK_REFILL) return
        val app = context.applicationContext as PillApp
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pills = app.repository.getAllPills()
                RefillNotifications.refresh(context, pills, app.repository.today())
                PillWidgetUpdater.update(context)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to refresh refill reminders", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "RefillCheckReceiver"
        const val ACTION_CHECK_REFILL = "com.example.pillreminder.action.CHECK_REFILL"
    }
}
