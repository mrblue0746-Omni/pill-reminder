package com.omnipill.app.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * In-app language selection backed by Android's per-app locale API on Android 13+ and a
 * configuration-wrapped Context on older versions. "system" follows the device language.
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

    private const val PREFS = "app_locale_prefs"
    private const val KEY_LANGUAGE = "language"

    fun currentTag(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM
    }

    /**
     * Stores the chosen language and applies it through Android's per-app locale API on
     * Android 13+. Returns true when the platform will recreate the Activity itself.
     */
    fun setLanguage(context: Context, tag: String): Boolean {
        val chosen = if (tag in SUPPORTED) tag else SYSTEM
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, chosen)
            .apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return runCatching {
                val manager = context.getSystemService(LocaleManager::class.java) ?: return@runCatching false
                val locales = if (chosen == SYSTEM) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(chosen)
                }
                manager.applicationLocales = locales
                true
            }.getOrDefault(false)
        }
        return false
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
