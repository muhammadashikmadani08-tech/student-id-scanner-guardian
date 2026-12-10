package com.institution.idscanner.guardian.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.institution.idscanner.guardian.MainActivity
import com.institution.idscanner.guardian.R
import java.util.concurrent.TimeUnit

/**
 * Home-screen widget: the linked student's name, today's attendance
 * status + time, dismissal status + time, and the fee line (when fee
 * records exist) — without opening the app. Tapping anywhere on the
 * widget opens the Guardian app.
 *
 * Refresh is periodic only (15 minutes, the WorkManager minimum):
 * there is no push/BlaZe path, so a scan does NOT appear instantly —
 * it shows up on the next refresh, at most ~15 minutes later.
 * [scheduleRefresh] is (re-)enqueued whenever the widget is added or
 * updated, and cancelled when the last widget is removed.
 */
class GuardianWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
        scheduleRefresh(context)
    }

    override fun onEnabled(context: Context) {
        scheduleRefresh(context)
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    companion object {
        const val PERIODIC_WORK_NAME = "guardian_widget_refresh"
        const val ONCE_WORK_NAME = "guardian_widget_refresh_once"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = buildViews(context, WidgetStore.load(context))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, GuardianWidgetProvider::class.java)
            )
            for (id in ids) {
                updateAppWidget(context, manager, id)
            }
        }

        private fun scheduleRefresh(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val periodic = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
            // Populate a newly placed widget without waiting up to 15 minutes.
            val once = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONCE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                once
            )
        }

        private fun buildViews(context: Context, state: WidgetState?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_guardian)

            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openApp)

            if (state == null) {
                views.setViewVisibility(R.id.widget_rows, View.GONE)
                views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_message,
                    "তথ্য দেখতে অ্যাপে সাইন ইন করুন"
                )
                views.setViewVisibility(R.id.widget_updated, View.GONE)
                return views
            }

            if (state.message != null) {
                views.setTextViewText(R.id.widget_name, "গার্ডিয়ান অ্যাপ")
                views.setViewVisibility(R.id.widget_class, View.GONE)
                views.setViewVisibility(R.id.widget_rows, View.GONE)
                views.setViewVisibility(R.id.widget_message, View.VISIBLE)
                views.setTextViewText(R.id.widget_message, state.message)
                views.setViewVisibility(R.id.widget_updated, View.GONE)
                return views
            }

            views.setTextViewText(R.id.widget_name, state.studentName)
            if (state.studentClass.isBlank()) {
                views.setViewVisibility(R.id.widget_class, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_class, View.VISIBLE)
                views.setTextViewText(R.id.widget_class, "শ্রেণি: ${state.studentClass}")
            }

            views.setViewVisibility(R.id.widget_rows, View.VISIBLE)
            views.setViewVisibility(R.id.widget_message, View.GONE)

            views.setTextViewText(R.id.widget_attendance_value, state.attendanceText)
            views.setTextColor(R.id.widget_attendance_value, state.attendanceColor)
            views.setTextViewText(R.id.widget_dismissal_value, state.dismissalText)
            views.setTextColor(R.id.widget_dismissal_value, state.dismissalColor)

            if (state.feeText != null) {
                views.setViewVisibility(R.id.widget_fee_row, View.VISIBLE)
                views.setTextViewText(R.id.widget_fee_value, state.feeText)
                views.setTextColor(R.id.widget_fee_value, state.feeColor)
            } else {
                views.setViewVisibility(R.id.widget_fee_row, View.GONE)
            }

            views.setViewVisibility(R.id.widget_updated, View.VISIBLE)
            views.setTextViewText(R.id.widget_updated, state.updatedText)
            return views
        }
    }
}
