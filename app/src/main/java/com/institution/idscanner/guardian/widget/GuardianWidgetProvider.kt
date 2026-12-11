package com.institution.idscanner.guardian.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.work.Configuration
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
 *
 * Hardening (v1.6): NOTHING in this provider is allowed to throw out
 * of a broadcast dispatch — an uncaught exception is exactly what
 * surfaces on the home screen as "Can't load widget". Every entry
 * point is guarded, the view build has a minimal fallback, and a
 * missing WorkManager initialisation is repaired in place instead
 * of crashing the update.
 */
class GuardianWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            super.onReceive(context, intent)
        } catch (_: Exception) {
            // Last resort: render the fallback state on every widget
            // instead of leaving the host's error view on screen.
            runCatching { updateAllWidgets(context) }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        runCatching {
            for (appWidgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, appWidgetId)
            }
            scheduleRefresh(context)
        }
    }

    override fun onEnabled(context: Context) {
        runCatching { scheduleRefresh(context) }
    }

    override fun onDisabled(context: Context) {
        runCatching {
            workManager(context)?.cancelUniqueWork(PERIODIC_WORK_NAME)
        }
    }

    companion object {
        const val PERIODIC_WORK_NAME = "guardian_widget_refresh"
        const val ONCE_WORK_NAME = "guardian_widget_refresh_once"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = runCatching {
                buildViews(context, WidgetStore.load(context))
            }.getOrElse {
                buildFallbackViews(context)
            }
            runCatching { appWidgetManager.updateAppWidget(appWidgetId, views) }
        }

        fun updateAllWidgets(context: Context) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull()
                ?: return
            val ids = runCatching {
                manager.getAppWidgetIds(
                    ComponentName(context, GuardianWidgetProvider::class.java)
                )
            }.getOrNull() ?: return
            for (id in ids) {
                runCatching { updateAppWidget(context, manager, id) }
            }
        }

        /**
         * WorkManager normally self-initialises through the startup
         * provider. If that initialisation is ever missing on a
         * device, initialise explicitly instead of throwing out of
         * the widget update. Null when scheduling is unavailable:
         * the widget still renders its cached state.
         */
        private fun workManager(context: Context): WorkManager? {
            return try {
                WorkManager.getInstance(context)
            } catch (_: IllegalStateException) {
                runCatching {
                    WorkManager.initialize(
                        context,
                        Configuration.Builder().build()
                    )
                }
                runCatching { WorkManager.getInstance(context) }.getOrNull()
            } catch (_: Exception) {
                null
            }
        }

        private fun scheduleRefresh(context: Context) {
            val wm = workManager(context) ?: return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val periodic = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
            // Populate a newly placed widget without waiting up to 15 minutes.
            val once = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setConstraints(constraints)
                .build()
            wm.enqueueUniqueWork(
                ONCE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                once
            )
        }

        /** Minimal state that can never fail to build: same layout,
         *  message only, tap opens the app. */
        private fun buildFallbackViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_guardian)
            views.setOnClickPendingIntent(
                R.id.widget_root,
                openAppIntent(context)
            )
            views.setTextViewText(R.id.widget_name, "গার্ডিয়ান অ্যাপ")
            views.setViewVisibility(R.id.widget_class, View.GONE)
            views.setViewVisibility(R.id.widget_rows, View.GONE)
            views.setViewVisibility(R.id.widget_message, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_message,
                "খুলতে ট্যাপ করুন"
            )
            views.setViewVisibility(R.id.widget_updated, View.GONE)
            return views
        }

        private fun openAppIntent(context: Context): PendingIntent {
            return PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun buildViews(context: Context, state: WidgetState?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_guardian)

            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))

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
