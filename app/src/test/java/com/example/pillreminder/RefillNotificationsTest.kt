package com.example.pillreminder

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pillreminder.data.Pill
import com.example.pillreminder.receiver.RefillNotifications
import com.example.pillreminder.util.ScheduleUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RefillNotificationsTest {
    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager
    private val today = LocalDate.of(2026, 12, 28)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        context.getSharedPreferences("refill_notification_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        notificationManager.cancelAll()
    }

    private fun pill(id: Long, name: String, stock: Int, threshold: Int = 3) = Pill(
        id = id,
        name = name,
        dosage = "1 tablet",
        category = ScheduleUtils.CATEGORY_MORNING,
        hour = 8,
        minute = 0,
        stock = stock,
        lowStockThreshold = threshold,
        createdAt = 1_700_000_000_000L
    )

    @Test
    fun refresh_postsReminderForDueMedicineAndClearsAfterRefill() {
        val due = pill(1, "Aspirin", stock = 2, threshold = 5)
        val fine = pill(2, "Vitamin D", stock = 30, threshold = 5)

        RefillNotifications.refresh(context, listOf(due, fine), today)
        val shadow = shadowOf(notificationManager)
        assertEquals(1, shadow.allNotifications.size)
        val posted = shadow.allNotifications.single()
        assertEquals("Refill Aspirin", posted.extras.getString("android.title"))
        assertTrue(posted.extras.getString("android.text")!!.contains("Only 2 left"))

        // Refilling the medicine clears its reminder; an out-of-stock pill gets a new alert.
        val outOfStock = pill(2, "Vitamin D", stock = 0, threshold = 5)
        RefillNotifications.refresh(context, listOf(due.copy(stock = 20), outOfStock), today)
        assertEquals(1, shadow.allNotifications.size)
        val updated = shadow.allNotifications.single()
        assertEquals("Out of stock: Vitamin D", updated.extras.getString("android.title"))

        // Deleting everything clears all tracked reminders.
        RefillNotifications.refresh(context, emptyList(), today)
        assertEquals(0, shadow.allNotifications.size)
    }

    @Test
    fun forecastTriggeredReminder_showsRunOutText() {
        val almostEmpty = pill(3, "Metformin", stock = 3, threshold = 1)
        RefillNotifications.refresh(context, listOf(almostEmpty), today)

        val shadow = shadowOf(notificationManager)
        assertEquals(1, shadow.allNotifications.size)
        val text = shadow.allNotifications.single().extras.getString("android.text")!!
        assertTrue(text, text.contains("Runs out in 2 days"))
    }
}
