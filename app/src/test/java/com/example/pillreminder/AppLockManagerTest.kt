package com.example.pillreminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pillreminder.security.AppLockManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class AppLockManagerTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLockManager.clearPin(context)
    }

    @Test
    fun pinValidationRequiresFourToEightDigits() {
        assertTrue(AppLockManager.isValidPin("1234"))
        assertTrue(AppLockManager.isValidPin("12345678"))
        assertFalse(AppLockManager.isValidPin("123"))
        assertFalse(AppLockManager.isValidPin("123456789"))
        assertFalse(AppLockManager.isValidPin("12a4"))
        assertFalse(AppLockManager.isValidPin(""))
    }

    @Test
    fun setPinStoresOnlySaltedHashAndVerifies() {
        assertFalse(AppLockManager.isEnabled(context))
        assertTrue(AppLockManager.setPin(context, "4821"))
        assertTrue(AppLockManager.isEnabled(context))
        assertFalse(AppLockManager.setPin(context, "12"))

        val prefs = context.getSharedPreferences("app_lock_prefs", Context.MODE_PRIVATE)
        val stored = prefs.all.values.joinToString(" ") { it.toString() }
        assertFalse("Plain PIN must not be stored", stored.contains("4821"))
        assertTrue(AppLockManager.verifyPin(context, "4821"))
        assertFalse(AppLockManager.verifyPin(context, "0000"))

        val firstHash = prefs.getString("pin_hash", null)
        assertTrue(AppLockManager.setPin(context, "4821"))
        val secondHash = prefs.getString("pin_hash", null)
        assertNotEquals("A fresh salt should produce a different hash", firstHash, secondHash)
        assertTrue(AppLockManager.verifyPin(context, "4821"))
    }

    @Test
    fun clearPinTurnsLockOff() {
        assertTrue(AppLockManager.setPin(context, "2468"))
        assertTrue(AppLockManager.isEnabled(context))
        AppLockManager.clearPin(context)
        assertFalse(AppLockManager.isEnabled(context))
        assertFalse(AppLockManager.verifyPin(context, "2468"))
    }
}
