package com.omnipill.app.receiver

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.omnipill.app.MainActivity
import com.omnipill.app.PillApp
import com.omnipill.app.R
import com.omnipill.app.data.Pill
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.StockForecast
import java.time.LocalDate

/** Posts / clears low-stock and forecast-based refill reminders for each medicine. */
object RefillNotifications {
    private const val TAG = "RefillNotifications"
    private const val PREFS_NAME = "refill_notification_prefs"
    private const val KEY_POSTED_IDS = "posted_ids"

    fun notificationId(pillId: Long): Int =
        1_900_000_000 + (pillId % 1_000_000L).toInt()

    fun refresh(context: Context, pills: List<Pill>, today: LocalDate) {
        val appContext = context.applicationContext
        val localized = AppLocale.wrap(appContext)
        val manager = NotificationManagerCompat.from(appContext)
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousIds = prefs.getStringSet(KEY_POSTED_IDS, emptySet()).orEmpty().toSet()
        val newIds = mutableSetOf<String>()

        pills.filter { StockForecast.needsRefill(it, today) }.forEach { pill ->
            val id = notificationId(pill.id)
            val title = if (pill.stock <= 0) {
                localized.getString(R.string.notif_out_of_stock_title, pill.name)
            } else {
                localized.getString(R.string.notif_refill_title, pill.name)
            }
            val text = StockForecast.refillAlertText(localized, pill, today)
            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_MEDICINES, true)
            }
            val contentIntent = PendingIntent.getActivity(
                appContext,
                id,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(appContext, PillApp.REFILL_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .build()
            try {
                manager.notify(id, notification)
                newIds += id.toString()
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission missing; refill reminder not shown", e)
            }
        }

        // Clear reminders for medicines that were refilled, deleted or no longer due soon.
        (previousIds - newIds).forEach { raw ->
            raw.toIntOrNull()?.let { id ->
                try {
                    manager.cancel(id)
                } catch (_: SecurityException) {
                }
            }
        }
        prefs.edit().putStringSet(KEY_POSTED_IDS, newIds).apply()
    }
}
