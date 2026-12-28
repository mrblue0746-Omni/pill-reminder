package com.omnipill.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.omnipill.app.util.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class AppThemeTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_theme_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun defaultsToSystemThemeWithoutDynamicColours() {
        assertEquals(AppTheme.SYSTEM, AppTheme.currentMode(context))
        assertFalse(AppTheme.isDynamicColorEnabled(context))
        assertTrue(AppTheme.isDark(AppTheme.SYSTEM, systemDark = true))
        assertFalse(AppTheme.isDark(AppTheme.SYSTEM, systemDark = false))
    }

    @Test
    fun modeAndDynamicPreferencePersistAndValidate() {
        AppTheme.setMode(context, AppTheme.DARK)
        assertTrue(AppTheme.isDark(AppTheme.currentMode(context), systemDark = false))
        assertEquals(AppTheme.DARK, AppTheme.currentMode(context))

        AppTheme.setMode(context, AppTheme.LIGHT)
        assertFalse(AppTheme.isDark(AppTheme.currentMode(context), systemDark = true))
        assertEquals(AppTheme.LIGHT, AppTheme.currentMode(context))

        AppTheme.setMode(context, "neon")
        assertEquals(AppTheme.SYSTEM, AppTheme.currentMode(context))

        assertFalse(AppTheme.isDynamicColorEnabled(context))
        AppTheme.setDynamicColorEnabled(context, true)
        assertTrue(AppTheme.isDynamicColorEnabled(context))
        AppTheme.setDynamicColorEnabled(context, false)
        assertFalse(AppTheme.isDynamicColorEnabled(context))
    }
}
