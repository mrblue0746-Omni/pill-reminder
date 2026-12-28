package com.example.pillreminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.pillreminder.util.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = android.app.Application::class)
class AppLocaleTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLocale.setLanguage(context, AppLocale.SYSTEM)
        context.resources.configuration.setLocale(java.util.Locale.US)
        java.util.Locale.setDefault(java.util.Locale.US)
    }

    @Test
    fun spanishLocaleTranslatesCoreStrings() {
        AppLocale.setLanguage(context, AppLocale.SPANISH)
        assertEquals(AppLocale.SPANISH, AppLocale.currentTag(context))

        val wrapped = AppLocale.wrap(context)
        assertEquals("Ajustes", wrapped.getString(R.string.nav_settings))
        assertEquals("Hoy", wrapped.getString(R.string.nav_today))
        assertEquals("Aplicación bloqueada", wrapped.getString(R.string.app_lock_title))
        assertEquals("Bloqueo de aplicación", wrapped.getString(R.string.settings_app_lock_title))
    }

    @Test
    fun systemAndEnglishFollowDefaults() {
        AppLocale.setLanguage(context, AppLocale.SYSTEM)
        assertEquals(AppLocale.SYSTEM, AppLocale.currentTag(context))
        assertEquals(context, AppLocale.wrap(context))

        AppLocale.setLanguage(context, AppLocale.ENGLISH)
        val wrapped = AppLocale.wrap(context)
        assertEquals("Settings", wrapped.getString(R.string.nav_settings))
        assertEquals("App locked", wrapped.getString(R.string.app_lock_title))
    }

    @Test
    fun unsupportedLanguageFallsBackToSystem() {
        AppLocale.setLanguage(context, "xx")
        assertEquals(AppLocale.SYSTEM, AppLocale.currentTag(context))
    }
}
