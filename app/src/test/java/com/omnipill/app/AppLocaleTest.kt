package com.omnipill.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.omnipill.app.util.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun newLanguagesTranslateCoreStrings() {
        val expectations = linkedMapOf(
            AppLocale.FRENCH to "Paramètres",
            AppLocale.GERMAN to "Einstellungen",
            AppLocale.PORTUGUESE to "Configurações",
            AppLocale.ITALIAN to "Impostazioni",
            AppLocale.HINDI to "सेटिंग्स"
        )
        expectations.forEach { (tag, expected) ->
            AppLocale.setLanguage(context, tag)
            assertEquals(tag, AppLocale.currentTag(context))
            val wrapped = AppLocale.wrap(context)
            assertEquals(expected, wrapped.getString(R.string.nav_settings))
            assertTrue(
                "Expected translated screen title for $tag",
                wrapped.getString(R.string.app_lock_title) != "App locked"
            )
        }
        AppLocale.setLanguage(context, AppLocale.SYSTEM)
        java.util.Locale.setDefault(java.util.Locale.US)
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
