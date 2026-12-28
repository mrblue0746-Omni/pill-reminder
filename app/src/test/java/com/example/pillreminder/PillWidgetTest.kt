package com.example.pillreminder

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.pillreminder.data.Pill
import com.example.pillreminder.util.ScheduleUtils
import com.example.pillreminder.widget.PillWidgetProvider
import com.example.pillreminder.widget.PillWidgetSnapshot
import com.example.pillreminder.widget.PillWidgetUpdater
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppWidgetManager
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = PillApp::class)
class PillWidgetTest {
    private lateinit var app: PillApp
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
    }

    @Test
    fun render_populatesTextsVisibilityAndProgress() {
        val snapshot = PillWidgetSnapshot(
            dateLabel = "Mon, 28 Dec",
            progressText = "1 of 2 doses taken",
            progressPercent = 50,
            nextLabel = "Next: Metformin · 07:30 PM",
            refillText = "Refill due: Vitamin D"
        )
        val views = PillWidgetUpdater.render(context, snapshot)
        val root = views.apply(context, FrameLayout(context))

        assertEquals("Mon, 28 Dec", root.findViewById<TextView>(R.id.widget_date).text.toString())
        assertEquals(
            "1 of 2 doses taken",
            root.findViewById<TextView>(R.id.widget_progress).text.toString()
        )
        assertEquals(
            "Next: Metformin · 07:30 PM",
            root.findViewById<TextView>(R.id.widget_next).text.toString()
        )
        assertEquals(
            "Refill due: Vitamin D",
            root.findViewById<TextView>(R.id.widget_refill).text.toString()
        )
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.widget_refill).visibility)
        assertNotNull(root.findViewById(R.id.widget_progress_bar))

        val withoutRefill = PillWidgetSnapshot(
            dateLabel = "Mon, 28 Dec",
            progressText = "No doses scheduled today",
            progressPercent = 0,
            nextLabel = "No scheduled doses",
            refillText = null
        )
        val root2 = PillWidgetUpdater.render(context, withoutRefill)
            .apply(context, FrameLayout(context))
        assertEquals(View.GONE, root2.findViewById<View>(R.id.widget_refill).visibility)
    }

    @Test
    fun tappingWidgetOpensTodayAndRefreshSendsUpdateBroadcast() {
        val snapshot = PillWidgetSnapshot(
            dateLabel = "Mon, 28 Dec",
            progressText = "No doses scheduled today",
            progressPercent = 0,
            nextLabel = "No scheduled doses",
            refillText = null
        )
        val root = PillWidgetUpdater.render(context, snapshot)
            .apply(context, FrameLayout(context))

        root.findViewById<View>(R.id.widget_root).performClick()
        val started = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertTrue(started.getBooleanExtra(MainActivity.EXTRA_OPEN_TODAY, false))

        root.findViewById<View>(R.id.widget_refresh).performClick()
        val broadcast = shadowOf(app).broadcastIntents.lastOrNull { intent ->
            intent.action == PillWidgetProvider.ACTION_REFRESH
        }
        assertNotNull("Expected widget refresh broadcast", broadcast)
        assertEquals(PillWidgetProvider::class.java.name, broadcast!!.component?.className)
    }

    @Test
    fun update_writesSnapshotToRegisteredWidget() {
        runBlocking {
            app.repository.observePills().first().forEach { app.repository.deletePill(it) }
            app.repository.savePill(
                Pill(
                    name = "Vitamin D",
                    dosage = "1 tablet",
                    category = ScheduleUtils.CATEGORY_MORNING,
                    hour = 8,
                    minute = 0,
                    stock = 2,
                    lowStockThreshold = 5
                )
            )
        }
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager: ShadowAppWidgetManager = shadowOf(manager)
        val widgetId = shadowManager.createWidget(
            PillWidgetProvider::class.java,
            R.layout.pill_widget
        )

        runBlocking { PillWidgetUpdater.update(context) }

        val updated = shadowManager.getViewFor(widgetId)
        val progress = updated.findViewById<TextView>(R.id.widget_progress).text.toString()
        val next = updated.findViewById<TextView>(R.id.widget_next).text.toString()
        val refill = updated.findViewById<TextView>(R.id.widget_refill).text.toString()
        assertTrue(progress, progress.contains("of 1 dose taken"))
        assertTrue(next, next.startsWith("Due:") || next.startsWith("Next:"))
        assertEquals("Refill due: Vitamin D", refill)
    }
}
