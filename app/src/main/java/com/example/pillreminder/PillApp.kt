package com.example.pillreminder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.pillreminder.data.PillDatabase
import com.example.pillreminder.data.PillRepository
import com.example.pillreminder.receiver.AlarmReminderScheduler

class PillApp : Application() {
    val scheduler: AlarmReminderScheduler by lazy { AlarmReminderScheduler(this) }

    val repository: PillRepository by lazy {
        PillRepository(PillDatabase.getDatabase(this).pillDao(), scheduler)
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val name = "Medication reminders"
        val descriptionText = "Reminders to take your medications on schedule"
        val importance = NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
            description = descriptionText
            enableVibration(true)
        }
        val notificationManager: NotificationManager =
            getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "pill_reminder_channel"
    }
}
