package com.omnipill.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.omnipill.app.ui.AppLockGate
import com.omnipill.app.ui.PillScreen
import com.omnipill.app.ui.PillViewModel
import com.omnipill.app.ui.theme.PillReminderTheme
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.AppTheme

class MainActivity : ComponentActivity() {
    private val viewModel: PillViewModel by viewModels()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _: Boolean ->
        // Result is reflected by the permission card on the Today screen.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Pick a matching window background before the first frame so launching the Activity
        // does not flash the opposite theme.
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = AppTheme.isDark(AppTheme.currentMode(this), systemDark)
        setTheme(if (dark) R.style.Theme_PillReminder_Dark else R.style.Theme_PillReminder)
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        requestNotificationPermission()

        setContent {
            AppContent(activity = this, viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_TODAY, false) == true) {
            viewModel.showToday()
            intent.removeExtra(EXTRA_OPEN_TODAY)
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_MEDICINES, false) == true) {
            viewModel.showMedicines()
            intent.removeExtra(EXTRA_OPEN_MEDICINES)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_TODAY = "open_today"
        const val EXTRA_OPEN_MEDICINES = "open_medicines"
    }
}

@Composable
private fun AppContent(activity: MainActivity, viewModel: PillViewModel) {
    var languageTag by remember { mutableStateOf(AppLocale.currentTag(activity)) }
    var themeMode by remember { mutableStateOf(AppTheme.currentMode(activity)) }
    var dynamicColor by remember { mutableStateOf(AppTheme.isDynamicColorEnabled(activity)) }

    DisposableEffect(activity) {
        val localePrefs = activity.getSharedPreferences(AppLocale.PREFS, Context.MODE_PRIVATE)
        val localeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == AppLocale.KEY_LANGUAGE) {
                languageTag = AppLocale.currentTag(activity)
            }
        }
        val themePrefs = activity.getSharedPreferences(AppTheme.PREFS, Context.MODE_PRIVATE)
        val themeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                AppTheme.KEY_MODE -> themeMode = AppTheme.currentMode(activity)
                AppTheme.KEY_DYNAMIC_COLOR -> dynamicColor = AppTheme.isDynamicColorEnabled(activity)
            }
        }
        localePrefs.registerOnSharedPreferenceChangeListener(localeListener)
        themePrefs.registerOnSharedPreferenceChangeListener(themeListener)
        onDispose {
            localePrefs.unregisterOnSharedPreferenceChangeListener(localeListener)
            themePrefs.unregisterOnSharedPreferenceChangeListener(themeListener)
        }
    }

    val localizedContext = remember(languageTag) { AppLocale.wrap(activity) }
    PillReminderTheme(
        darkTheme = AppTheme.isDark(themeMode, isSystemInDarkTheme()),
        dynamicColor = dynamicColor
    ) {
        CompositionLocalProvider(
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedContext.resources.configuration,
            // LocalContext is a configuration-wrapped Context, not the Activity, so explicitly
            // keep the Activity's result registry available to rememberLauncherForActivityResult.
            LocalActivityResultRegistryOwner provides activity
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                AppLockGate {
                    PillScreen(viewModel = viewModel)
                }
            }
        }
    }
}

