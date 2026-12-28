package com.omnipill.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.omnipill.app.ui.AppLockGate
import com.omnipill.app.ui.PillScreen
import com.omnipill.app.ui.PillViewModel
import com.omnipill.app.ui.theme.PillReminderTheme
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.AppTheme

class MainActivity : ComponentActivity() {
    private val viewModel: PillViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _: Boolean ->
        // Result is reflected by the permission card on the Today screen.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Pick a matching window background before the first frame so recreating the Activity
        // (for example after a theme/language change) does not flash the opposite theme.
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = AppTheme.isDark(AppTheme.currentMode(this), systemDark)
        setTheme(if (dark) R.style.Theme_PillReminder_Dark else R.style.Theme_PillReminder)
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        requestNotificationPermission()

        val themeMode = AppTheme.currentMode(this)
        val dynamicColor = AppTheme.isDynamicColorEnabled(this)
        setContent {
            PillReminderTheme(
                darkTheme = AppTheme.isDark(themeMode, isSystemInDarkTheme()),
                dynamicColor = dynamicColor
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
