package com.omnipill.app.util

import android.content.Context

/** Persisted app theme preferences: light/dark/system plus optional Android 12+ dynamic colours. */
object AppTheme {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
    val MODES = listOf(SYSTEM, LIGHT, DARK)

    private const val PREFS = "app_theme_prefs"
    private const val KEY_MODE = "mode"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color"

    fun currentMode(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_MODE, SYSTEM) ?: SYSTEM
        return if (stored in MODES) stored else SYSTEM
    }

    fun setMode(context: Context, mode: String) {
        val chosen = if (mode in MODES) mode else SYSTEM
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, chosen)
            .apply()
    }

    fun isDynamicColorEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_DYNAMIC_COLOR, false)
    }

    fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DYNAMIC_COLOR, enabled)
            .apply()
    }

    /** Resolves light/system/dark preference against the device's current dark-mode setting. */
    fun isDark(mode: String, systemDark: Boolean): Boolean = when (mode) {
        LIGHT -> false
        DARK -> true
        else -> systemDark
    }
}
