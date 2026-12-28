package com.example.pillreminder.receiver

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.pillreminder.MainActivity
import com.example.pillreminder.PillApp
import com.example.pillreminder.R
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils

/** Builds and posts the dose reminder notification with Take / Snooze / Skip actions. */
object ReminderNotifications {
    private const val TAG = "ReminderNotifications"
    private const val TAKE_REQUEST_OFFSET = 1_000_000_000
    private const val SNOOZE_REQUEST_OFFSET = 1_100_000_000
    private const val SKIP_REQUEST_OFFSET = 1_200_000_000
    private const val NOTIFICATION_SLOT_AS_NEEDED = 1_500

    fun notificationId(pillId: Long, slotKey: String): Int {
        val minute = ScheduleUtils.parseSlotKey(slotKey)?.let { it.hour * 60 + it.minute }
            ?: NOTIFICATION_SLOT_AS_NEEDED
        return ((pillId % 100_000L).toInt() * 10_000) + minute + 1
    }

    fun show(
        context: Context,
        pill: Pill,
        dateKey: String,
        slotKey: String,
        snoozed: Boolean = false
    ) {
        val appContext = context.applicationContext
        val slotTime = ScheduleUtils.parseSlotKey(slotKey) ?: ScheduleUtils.timesFor(pill).first()
        val timeLabel = ScheduleUtils.timeLabel(slotTime)
        val detail = buildString {
            append(if (pill.dosage.isBlank()) "Time to take your dose" else "Take ${pill.dosage}")
            if (pill.notes.isNotBlank()) append(" • ").append(pill.notes)
        }
        val title = if (snoozed) "Snoozed reminder: ${pill.name}" else "Time for ${pill.name}"

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TODAY, true)
        }
        val contentIntent = PendingIntent.getActivity(
            appContext,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, PillApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText("$timeLabel — $detail")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$timeLabel — $detail"))
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .addAction(
                R.drawable.ic_notification,
                "Take",
                actionIntent(appContext, ReminderReceiver.ACTION_TAKE, pill.id, dateKey, slotKey, TAKE_REQUEST_OFFSET)
            )
            .addAction(
                R.drawable.ic_notification,
                "Snooze 10 min",
                actionIntent(appContext, ReminderReceiver.ACTION_SNOOZE, pill.id, dateKey, slotKey, SNOOZE_REQUEST_OFFSET)
            )
            .addAction(
                0,
                "Skip",
                actionIntent(appContext, ReminderReceiver.ACTION_SKIP, pill.id, dateKey, slotKey, SKIP_REQUEST_OFFSET)
            )
            .build()

        try {
            NotificationManagerCompat.from(appContext)
                .notify(notificationId(pill.id, slotKey), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission missing; reminder not shown", e)
        }
    }

    fun cancel(context: Context, pillId: Long, slotKey: String) {
        NotificationManagerCompat.from(context.applicationContext)
            .cancel(notificationId(pillId, slotKey))
    }

    /** Cancels every possible per-slot notification for a pill (used when deleting/editing). */
    fun cancelAll(context: Context, pill: Pill) {
        val keys = ScheduleUtils.timesFor(pill).map { ScheduleUtils.slotKey(it) } +
            ScheduleUtils.SLOT_AS_NEEDED
        keys.forEach { cancel(context, pill.id, it) }
    }

    private fun actionIntent(
        context: Context,
        action: String,
        pillId: Long,
        dateKey: String,
        slotKey: String,
        baseRequestCode: Int
    ): PendingIntent {
        val minute = ScheduleUtils.parseSlotKey(slotKey)?.let { it.hour * 60 + it.minute }
            ?: NOTIFICATION_SLOT_AS_NEEDED
        val requestCode = baseRequestCode + ((pillId % 1_000L).toInt() * 10_000) + minute
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            this.action = action
            putExtra(ReminderReceiver.EXTRA_PILL_ID, pillId)
            putExtra(ReminderReceiver.EXTRA_DATE_KEY, dateKey)
            putExtra(ReminderReceiver.EXTRA_SLOT_KEY, slotKey)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
