package com.omnipill.app

import android.content.Context
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omnipill.app.util.AppLocale
import com.omnipill.app.util.AppTheme
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], application = PillApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveAppearanceTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @After
    fun resetPreferences() {
        val context: Context = ApplicationProvider.getApplicationContext()
        AppLocale.setLanguage(context, AppLocale.SYSTEM)
        AppTheme.setMode(context, AppTheme.SYSTEM)
        AppTheme.setDynamicColorEnabled(context, false)
    }

    @Test
    fun languageAndThemeChangeLiveWithoutRecreatingActivity() {
        waitFor(hasText("Got it"))
        rule.onNodeWithText("Got it").performClick()
        waitUntil(8_000) { rule.onAllNodes(hasText("Got it")).fetchSemanticsNodes().isEmpty() }

        val activity = rule.activity
        rule.runOnIdle { AppLocale.setLanguage(activity, AppLocale.SYSTEM) }
        waitFor(hasText("Settings"))
        assertSame(activity, rule.activity)

        // Compose the Settings screen too: it registers the backup/restore ActivityResult
        // launchers through LocalActivityResultRegistryOwner.
        rule.onNodeWithText("Settings").performClick()
        waitFor(hasText("Backup & restore"))
        assertSame(activity, rule.activity)

        rule.runOnIdle { AppLocale.setLanguage(activity, AppLocale.FRENCH) }
        waitFor(hasText("Paramètres"))
        waitFor(hasText("Langue"))
        assertSame(activity, rule.activity)

        rule.runOnIdle { AppLocale.setLanguage(activity, AppLocale.HINDI) }
        waitFor(hasText("सेटिंग्स"))
        waitFor(hasText("भाषा"))
        assertSame(activity, rule.activity)

        rule.runOnIdle { AppTheme.setMode(activity, AppTheme.DARK) }
        rule.waitForIdle()
        assertSame(activity, rule.activity)

        rule.runOnIdle { AppTheme.setMode(activity, AppTheme.LIGHT) }
        rule.waitForIdle()
        assertSame(activity, rule.activity)
    }

    private fun sync() {
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        waitUntil(8_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitUntil(timeoutMillis: Long, condition: () -> Boolean) {
        rule.waitUntil(timeoutMillis) {
            rule.mainClock.advanceTimeBy(32)
            condition()
        }
        sync()
    }
}
