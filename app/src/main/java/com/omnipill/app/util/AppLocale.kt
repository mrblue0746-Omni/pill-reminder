package com.omnipill.app.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * In-app language selection stored in private SharedPreferences and applied through a
 * configuration-wrapped Context. MainActivity observes the preference and recomposes the
 * Compose tree live, so switching languages never recreates the Activity or flashes the screen.
 */
object AppLocale {
    const val SYSTEM = "system"
    const val ENGLISH = "en"
    const val SPANISH = "es"
    const val FRENCH = "fr"
    const val GERMAN = "de"
    const val PORTUGUESE = "pt"
    const val ITALIAN = "it"
    const val HINDI = "hi"
    val SUPPORTED = listOf(SYSTEM, ENGLISH, SPANISH, FRENCH, GERMAN, PORTUGUESE, ITALIAN, HINDI)

    const val PREFS = "app_locale_prefs"
    const val KEY_LANGUAGE = "language"

    fun currentTag(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM
    }

    fun setLanguage(context: Context, tag: String) {
        val chosen = if (tag in SUPPORTED) tag else SYSTEM
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, chosen)
            .apply()
    }

    /** Returns a context whose resources use the chosen language, or [base] for system default. */
    fun wrap(base: Context): Context {
        val tag = currentTag(base)
        if (tag == SYSTEM) {
            val systemLocale = base.resources.configuration.locales[0]
            if (systemLocale != null) Locale.setDefault(systemLocale)
            return base
        }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
