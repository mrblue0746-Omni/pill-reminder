package com.example.pillreminder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.pillreminder.data.PillDatabase
import com.example.pillreminder.data.PillRepository
import com.example.pillreminder.receiver.AlarmReminderScheduler
import com.example.pillreminder.receiver.RefillReminderScheduler

class PillApp : Application() {
    val scheduler: AlarmReminderScheduler by lazy { AlarmReminderScheduler(this) }

    val repository: PillRepository by lazy {
        PillRepository(PillDatabase.getDatabase(this).pillDao(), scheduler)
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        RefillReminderScheduler.ensureScheduled(this)
    }

    private fun createNotificationChannels() {
        val notificationManager: NotificationManager =
            getSystemService(NotificationManager::class.java)

        val doseName = "Medication reminders"
        val doseDescription = "Reminders to take your medications on schedule"
        val doseChannel = NotificationChannel(CHANNEL_ID, doseName, NotificationManager.IMPORTANCE_HIGH)
            .apply {
                description = doseDescription
                enableVibration(true)
            }
        notificationManager.createNotificationChannel(doseChannel)

        val refillName = "Refill reminders"
        val refillDescription = "Low-stock and refill-due alerts based on your schedule forecast"
        val refillChannel = NotificationChannel(
            REFILL_CHANNEL_ID,
            refillName,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = refillDescription
        }
        notificationManager.createNotificationChannel(refillChannel)
    }

    companion object {
        const val CHANNEL_ID = "pill_reminder_channel"
        const val REFILL_CHANNEL_ID = "pill_reminder_refills"
    }
}
