package com.omnipill.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.omnipill.app.data.PillDatabase
import com.omnipill.app.data.PillRepository
import com.omnipill.app.receiver.AlarmReminderScheduler
import com.omnipill.app.receiver.RefillReminderScheduler
import com.omnipill.app.util.AppLocale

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

        val localized = AppLocale.wrap(this)
        val doseName = localized.getString(R.string.channel_dose_name)
        val doseDescription = localized.getString(R.string.channel_dose_desc)
        val doseChannel = NotificationChannel(CHANNEL_ID, doseName, NotificationManager.IMPORTANCE_HIGH)
            .apply {
                description = doseDescription
                enableVibration(true)
            }
        notificationManager.createNotificationChannel(doseChannel)

        val refillName = localized.getString(R.string.channel_refill_name)
        val refillDescription = localized.getString(R.string.channel_refill_desc)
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
