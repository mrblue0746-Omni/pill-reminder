package com.example.pillreminder

import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders the main screens on the JVM with Robolectric native graphics and writes PNG
 * screenshots to `app/build/outputs/screenshots/`. This gives visual feedback without an
 * emulator or device: open the PNGs to inspect layout, colours and typography.
 *
 * Run with: ./gradlew testDebugUnitTest --tests "com.example.pillreminder.ScreenshotTest"
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], application = PillApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val outDir: File = File("build/outputs/screenshots").apply { mkdirs() }

    @Test
    fun captureMainScreens() {
        val repository = (rule.activity.application as PillApp).repository

        // Startup dialog with the battery saver / autostart reminder (dialogs live in their own
        // window, so only its dismissal is exercised here; it reopens from the top-bar info icon)
        waitFor(hasText("Got it"))
        rule.onNodeWithText("Got it").performClick()
        waitUntil(15_000) { rule.onAllNodes(hasText("Got it")).fetchSemanticsNodes().isEmpty() }

        // Start clean even if an earlier test in this JVM left rows in the database.
        runBlocking {
            repository.observePills().first().forEach { repository.deletePill(it) }
        }

        // Empty state first
        waitFor(hasText("No medications yet"))
        capture("01-today-empty")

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
                    name = "Metformin",
                    dosage = "500 mg",
                    category = ScheduleUtils.CATEGORY_EVENING,
                    hour = 19,
                    minute = 30,
                    stock = 28,
                    lowStockThreshold = 7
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

        waitFor(hasText("Vitamin D"))
        capture("02-today")

        // Take the scheduled Vitamin D dose, then log the as-needed dose
        rule.onAllNodesWithText("Take").onFirst().performClick()
        waitFor(hasText("Undo"))
        capture("03-today-taken")
        // Lazy items below the fold are only composed once scrolled into view
        var swipes = 0
        while (rule.onAllNodes(hasText("Log dose")).fetchSemanticsNodes().isEmpty() && swipes < 6) {
            rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            rule.waitForIdle()
            swipes++
        }
        rule.onNodeWithText("Log dose").performScrollTo().performClick()
        waitUntil(15_000) {
            rule.onAllNodes(hasText("Undo")).fetchSemanticsNodes().size == 2
        }
        capture("03b-today-logged")

        rule.onNodeWithText("Medicines").performClick()
        waitFor(hasText("Refill"))
        capture("04-medicines")

        rule.onNodeWithText("History").performClick()
        waitFor(hasText("Recent activity"))
        capture("05-history")

        listOf(
            "01-today-empty",
            "02-today",
            "03-today-taken",
            "03b-today-logged",
            "04-medicines",
            "05-history"
        ).forEach {
            val file = File(outDir, "$it.png")
            assertTrue("Expected screenshot ${file.absolutePath}", file.isFile && file.length() > 0)
        }
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        // captureToImage() relies on window redraw callbacks that Robolectric never delivers, so
        // draw the decor view straight into a software bitmap instead (Robolectric native graphics).
        var view: android.view.View = rule.activity.window.decorView
        if (view.width == 0 || view.height == 0) {
            view = rule.activity.findViewById(android.R.id.content)
        }
        assertTrue(
            "View has no size (${view.width}x${view.height})",
            view.width > 0 && view.height > 0
        )
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        FileOutputStream(File(outDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        waitUntil(15_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitUntil(timeoutMillis: Long, condition: () -> Boolean) {
        rule.waitUntil(timeoutMillis) {
            rule.mainClock.advanceTimeBy(32)
            condition()
        }
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }
}
