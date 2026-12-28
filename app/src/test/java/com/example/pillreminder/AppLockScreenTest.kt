package com.example.pillreminder

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.pillreminder.ui.AppLockScreen
import com.example.pillreminder.ui.theme.PillReminderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppLockScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun lockScreenRejectsWrongPinAndAcceptsCorrectPin() {
        val attempts = mutableListOf<String>()
        rule.setContent {
            PillReminderTheme {
                AppLockScreen { pin ->
                    attempts += pin
                    pin == "4321"
                }
            }
        }
        rule.onNodeWithText("App locked").assertIsDisplayed()
        rule.onNodeWithText("Unlock").assertIsNotEnabled()

        rule.onNode(hasSetTextAction()).performTextInput("1234")
        rule.onNodeWithText("Unlock").performClick()
        rule.onNodeWithText("Incorrect PIN. Try again.").assertIsDisplayed()
        assertEquals(listOf("1234"), attempts)

        rule.onNode(hasSetTextAction()).performTextInput("4321")
        rule.onNodeWithText("Unlock").performClick()
        assertEquals(listOf("1234", "4321"), attempts)
    }
}
