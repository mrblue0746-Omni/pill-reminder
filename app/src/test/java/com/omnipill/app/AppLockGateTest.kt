package com.omnipill.app

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.omnipill.app.security.AppLockManager
import com.omnipill.app.ui.AppLockCoordinator
import com.omnipill.app.ui.AppLockGate
import com.omnipill.app.ui.theme.PillReminderTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class AppLockGateTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var context: Context
    private lateinit var owner: TestLifecycleOwner

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLockManager.clearPin(context)
        owner = TestLifecycleOwner()
        owner.registry.currentState = Lifecycle.State.RESUMED
    }

    @After
    fun tearDown() {
        AppLockManager.clearPin(context)
    }

    private fun setGateContent() {
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                PillReminderTheme {
                    AppLockGate {
                        Text("App content")
                    }
                }
            }
        }
    }

    @Test
    fun locksImmediatelyAfterBackgroundAndReturn() {
        AppLockManager.setPin(context, "4321")
        setGateContent()

        rule.onNodeWithText("App locked").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("4321")
        rule.onNodeWithText("Unlock").performClick()
        rule.onNodeWithText("App content").assertIsDisplayed()

        // Simulate Home/Back/screen-off then an immediate return (no grace period).
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
        rule.onNodeWithText("App locked").assertIsDisplayed()
    }

    @Test
    fun lockEnabledInCurrentSessionAppliesOnNextBackground() {
        setGateContent()
        rule.onNodeWithText("App content").assertIsDisplayed()

        rule.runOnIdle {
            AppLockManager.setPin(context, "2468")
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        rule.onNodeWithText("App locked").assertIsDisplayed()
    }

    @Test
    fun intentionalRecreateStaysUnlockedUntilNextBackground() {
        AppLockManager.setPin(context, "8642")
        AppLockCoordinator.suppressNextInitialLock()
        setGateContent()

        rule.onNodeWithText("App content").assertIsDisplayed()

        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
        rule.onNodeWithText("App locked").assertIsDisplayed()
    }

    @Test
    fun initialLockSuppressionIsConsumedEvenWhenLockIsOff() {
        AppLockCoordinator.suppressNextInitialLock()
        setGateContent()
        rule.onNodeWithText("App content").assertIsDisplayed()

        rule.runOnIdle {
            AppLockManager.setPin(context, "9753")
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        rule.onNodeWithText("App locked").assertIsDisplayed()
    }

    @Test
    fun recreateSuppressionSkipsBothOutgoingStopAndIncomingStartupLock() {
        AppLockManager.setPin(context, "1122")
        AppLockCoordinator.suppressForRecreate()
        setGateContent()

        // Incoming Activity stays unlocked after the intentional recreate.
        rule.onNodeWithText("App content").assertIsDisplayed()

        // Outgoing Activity's ON_STOP during recreate also must not flash the lock screen.
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
        rule.onNodeWithText("App content").assertIsDisplayed()

        // The next real background still locks immediately.
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
        rule.onNodeWithText("App locked").assertIsDisplayed()
    }

    @Test
    fun suppressedStopLockKeepsContentForDocumentPickerReturn() {
        AppLockManager.setPin(context, "1357")
        setGateContent()

        rule.onNode(hasSetTextAction()).performTextInput("1357")
        rule.onNodeWithText("Unlock").performClick()
        rule.onNodeWithText("App content").assertIsDisplayed()

        // Launching the backup/restore file picker returns without locking and losing its result.
        rule.runOnIdle {
            AppLockCoordinator.suppressNextStopLock()
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        rule.onNodeWithText("App content").assertIsDisplayed()

        // A normal background after that still locks immediately.
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        rule.runOnIdle { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
        rule.onNodeWithText("App locked").assertIsDisplayed()
    }
}
