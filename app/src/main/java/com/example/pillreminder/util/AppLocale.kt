package com.example.pillreminder.util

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
    val SUPPORTED = listOf(SYSTEM, ENGLISH, SPANISH)

    private const val PREFS = "app_locale_prefs"
    private const val KEY_LANGUAGE = "language"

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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val manager = context.getSystemService(LocaleManager::class.java)
                val locales = when (chosen) {
                    ENGLISH -> LocaleList.forLanguageTags(ENGLISH)
                    SPANISH -> LocaleList.forLanguageTags(SPANISH)
                    else -> LocaleList.getEmptyLocaleList()
                }
                manager?.applicationLocales = locales
            }
        }
    }

    /** Returns a context whose resources use the chosen language, or [base] for system default. */
    fun wrap(base: Context): Context {
        val tag = currentTag(base)
        if (tag == SYSTEM) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
