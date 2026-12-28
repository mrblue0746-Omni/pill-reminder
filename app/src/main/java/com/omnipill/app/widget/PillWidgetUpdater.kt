package com.omnipill.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.omnipill.app.MainActivity
import com.omnipill.app.PillApp
import com.omnipill.app.R
import com.omnipill.app.util.AppLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Loads the current schedule snapshot and pushes it to every home-screen widget. */
object PillWidgetUpdater {
    private const val TAG = "PillWidgetUpdater"
    private const val REQUEST_OPEN_TODAY = 7_310
    private const val REQUEST_REFRESH = 7_311
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Recomputes and renders the widget off the main thread. [widgetIds] defaults to every
     * widget instance. [onDone] always runs, even on failure (used with goAsync()).
     */
    fun refresh(
        context: Context,
        widgetIds: IntArray? = null,
        onDone: (() -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                update(appContext, widgetIds)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to update home-screen widget", t)
            } finally {
                onDone?.invoke()
            }
        }
    }

    /** Synchronous (suspend) update for callers that are already on a background coroutine. */
    suspend fun update(context: Context, widgetIds: IntArray? = null) {
        val appContext = context.applicationContext
        val app = appContext as? PillApp ?: return
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = widgetIds
            ?: manager.getAppWidgetIds(ComponentName(appContext, PillWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val today = app.repository.today()
        val localized = AppLocale.wrap(appContext)
        val strings = WidgetStrings(
            noMedicines = localized.getString(R.string.widget_no_medicines),
            noMedicinesHint = localized.getString(R.string.widget_no_medicines_hint),
            noDosesToday = localized.getString(R.string.widget_no_doses_today),
            noSchedule = localized.getString(R.string.widget_no_schedule),
            allTaken = localized.getString(R.string.widget_all_taken),
            progressOne = localized.getString(R.string.widget_progress_one),
            progressMany = localized.getString(R.string.widget_progress_many),
            due = localized.getString(R.string.widget_due),
            next = localized.getString(R.string.widget_next),
            nextFormat = localized.getString(R.string.widget_next_format),
            refillDueOne = localized.getString(R.string.widget_refill_due_one),
            refillsDueMany = localized.getString(R.string.widget_refills_due_many),
            tomorrowFormat = localized.getString(R.string.widget_tomorrow_format),
            dateFormat = localized.getString(R.string.widget_date_format)
        )
        val snapshot = PillWidgetSnapshot.build(
            pills = app.repository.getAllPills(),
            todayLogs = app.repository.getLogsForDate(today),
            today = today,
            now = LocalTime.now(),
            strings = strings
        )
        applySnapshot(appContext, snapshot, ids)
    }

    fun applySnapshot(context: Context, snapshot: PillWidgetSnapshot, widgetIds: IntArray) {
        val manager = AppWidgetManager.getInstance(context)
        val views = render(context, snapshot)
        widgetIds.forEach { id -> manager.updateAppWidget(id, views) }
    }

    fun render(context: Context, snapshot: PillWidgetSnapshot): RemoteViews {
        val appContext = context.applicationContext
        val views = RemoteViews(appContext.packageName, R.layout.pill_widget)
        views.setTextViewText(R.id.widget_date, snapshot.dateLabel)
        views.setTextViewText(R.id.widget_progress, snapshot.progressText)
        views.setProgressBar(R.id.widget_progress_bar, 100, snapshot.progressPercent, false)
        views.setTextViewText(R.id.widget_next, snapshot.nextLabel)
        if (snapshot.refillText != null) {
            views.setViewVisibility(R.id.widget_refill, View.VISIBLE)
            views.setTextViewText(R.id.widget_refill, snapshot.refillText)
        } else {
            views.setViewVisibility(R.id.widget_refill, View.GONE)
        }

        // Tapping the widget opens Today; tapping the refresh icon reloads the snapshot.
        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TODAY, true)
        }
        val openPending = PendingIntent.getActivity(
            appContext,
            REQUEST_OPEN_TODAY,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openPending)

        val refreshIntent = Intent(appContext, PillWidgetProvider::class.java)
            .setAction(PillWidgetProvider.ACTION_REFRESH)
        val refreshPending = PendingIntent.getBroadcast(
            appContext,
            REQUEST_REFRESH,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)
        return views
    }
}
