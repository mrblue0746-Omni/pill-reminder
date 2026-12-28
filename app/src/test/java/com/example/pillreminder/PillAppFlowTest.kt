package com.example.pillreminder

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI flow on the JVM (Robolectric) with real Room storage: medicines seeded through the
 * repository show up on Today, can be taken / logged, are summarised on Medicines and History,
 * and can be deleted. (Typing into dialog text fields is skipped here because Compose text
 * fields never report idle under Robolectric's paused clock; that logic is covered by the
 * repository and schedule unit tests.)
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], application = PillApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PillAppFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun trackDosesAcrossTabsAndDeleteMedicine() {
        val repository = (rule.activity.application as PillApp).repository

        // Start clean even if an earlier test in this JVM left rows in the database.
        runBlocking {
            repository.observePills().first().forEach { repository.deletePill(it) }
        }

        // Startup reminder about alarms permission / battery saver / autostart is shown and can be dismissed
        waitFor(hasText("Got it"))
        rule.onNodeWithText("Alarms & reminders").assertIsDisplayed()
        rule.onNodeWithText("Battery optimisation").assertIsDisplayed()
        rule.onNodeWithText("Got it").performClick()
        waitUntil(8_000) { rule.onAllNodes(hasText("Got it")).fetchSemanticsNodes().isEmpty() }
        // The info icon in the top bar reopens the reliability dialog at any time
        rule.onNodeWithContentDescription("Reminder reliability info").performClick()
        waitFor(hasText("Got it"))
        // Hiding the startup tip removes the action from the dialog afterwards
        rule.onNodeWithText("Don't show at launch").performClick()
        waitUntil(8_000) { rule.onAllNodes(hasText("Got it")).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithContentDescription("Reminder reliability info").performClick()
        waitFor(hasText("Got it"))
        rule.onNodeWithText("Don't show at launch").assertDoesNotExist()
        // Clear the preference so other Robolectric tests still see the startup dialog
        rule.activity.getSharedPreferences("pill_reminder_prefs", android.content.Context.MODE_PRIVATE)
            .edit().remove("hide_startup_reliability_tip").commit()
        rule.onNodeWithText("Got it").performClick()
        waitUntil(8_000) { rule.onAllNodes(hasText("Got it")).fetchSemanticsNodes().isEmpty() }

        // Initial empty state
        waitFor(hasText("No medications yet"))
        rule.onNodeWithText("No medications yet").assertIsDisplayed()

        // Seed two medicines: one scheduled, one as-needed
        runBlocking {
            repository.savePill(
                Pill(
                    name = "Vitamin D",
                    dosage = "1 tablet",
                    category = ScheduleUtils.CATEGORY_MORNING,
                    hour = 8,
                    minute = 0,
                    stock = 2,
                    lowStockThreshold = 5,
                    notes = "Take with breakfast"
                )
            )
            repository.savePill(
                Pill(
                    name = "Ibuprofen",
                    dosage = "200 mg",
                    category = ScheduleUtils.CATEGORY_AS_NEEDED,
                    asNeeded = true,
                    stock = 10
                )
            )
        }

        // Today lists both medicines
        waitFor(hasText("Vitamin D"))
        rule.onNodeWithText("No medications yet").assertDoesNotExist()
        rule.onNodeWithText("Vitamin D").assertIsDisplayed()
        rule.onNodeWithText("Ibuprofen").assertIsDisplayed()
        rule.onNodeWithText("Take with breakfast").assertIsDisplayed()
        rule.onNodeWithText("Take").assertIsDisplayed()
        rule.onNodeWithText("Skip").assertIsDisplayed()

        // Take the scheduled dose: stock drops to 1 and the low stock warning appears
        rule.onNodeWithText("Take").performClick()
        waitFor(hasText("Undo"))
        rule.onNodeWithText("All doses taken").assertIsDisplayed()
        rule.onNodeWithText("Low stock · 1 left").assertIsDisplayed()

        // Let the "marked as taken" snackbar dismiss so it cannot overlap the lower card.
        waitUntil(8_000) {
            rule.onAllNodes(hasText("Vitamin D marked as taken")).fetchSemanticsNodes().isEmpty()
        }

        // Log the as-needed dose too (scroll down until the as-needed card is on screen)
        var swipes = 0
        while (rule.onAllNodes(hasText("Log dose")).fetchSemanticsNodes().isEmpty() && swipes < 6) {
            rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            swipes++
        }
        rule.onNodeWithText("Log dose").performScrollTo().assertIsDisplayed().performClick()
        waitUntil(8_000) {
            rule.onAllNodes(hasText("Undo")).fetchSemanticsNodes().size == 2
        }

        // Medicines tab shows stock information
        rule.onNodeWithText("Medicines").performClick()
        waitFor(hasText("Refill"))
        rule.onNodeWithText("Low stock · 1 left").assertIsDisplayed()
        rule.onAllNodesWithText("9 pills left").onFirst().assertIsDisplayed() // Ibuprofen: 10 - 1

        // Delete the as-needed medicine after confirming the dialog
        rule.onNodeWithContentDescription("Delete Ibuprofen").performClick()
        rule.onNode(hasText("Delete") and hasClickAction()).performClick()
        waitFor(hasContentDescription("Delete Vitamin D"))
        waitFor(hasText("Ibuprofen and its history were deleted"))

        // History tab records both doses and reports full adherence for the seeded schedule
        rule.onNodeWithText("History").performClick()
        waitFor(hasText("Recent activity"))
        rule.onAllNodesWithText("Vitamin D taken").onFirst().assertIsDisplayed()
        rule.onAllNodesWithText("100%").onFirst().assertIsDisplayed()

        // Back on Today, undo the Vitamin D dose: Take returns and stock is restored
        rule.onNodeWithText("Today").performClick()
        waitFor(hasText("Undo"))
        rule.onNodeWithText("Undo").performClick()
        waitFor(hasText("Take"))
        rule.onNodeWithText("Low stock · 2 left").assertIsDisplayed()
    }

    private fun sync() {
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        waitUntil(8_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Waits in real time for Room flows and coroutines to deliver updates to the UI. */
    private fun waitUntil(timeoutMillis: Long, condition: () -> Boolean) {
        rule.waitUntil(timeoutMillis) {
            rule.mainClock.advanceTimeBy(32)
            condition()
        }
        sync()
    }
}
