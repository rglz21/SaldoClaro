package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.FinanceDatabase
import com.example.notifications.AutoDetectPreferencesManager
import com.example.notifications.PaymentNotificationManager
import com.example.util.MonthlyPdfReportGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * FinanR Home Screen Widget:
 * - Top capsule: 3 quick action buttons (Ingreso +, Gasto -, Transferir) + "Compras sin confirmar" bar with count badge
 * - Bottom section: Google Calendar-style scrollable agenda listing upcoming scheduled payments, incomes,
 *   credit card dates, loan installments, and savings goal contributions.
 */
class FinanRWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val dao = FinanceDatabase.getInstance(appContext).financeDao()
                val pendingCount = dao.countPendingDetectedTransactions()

                appWidgetIds.forEach { widgetId ->
                    val views = buildRemoteViews(appContext, widgetId, pendingCount)
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_agenda_list)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildRemoteViews(
        context: Context,
        appWidgetId: Int,
        pendingCount: Int,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_finanr_summary)

        // Pending detected purchases badge (circular red when > 0, muted dark circle when 0)
        if (pendingCount > 0) {
            val badgeText = if (pendingCount > 99) "99+" else pendingCount.toString()
            views.setViewVisibility(R.id.widget_pending_badge_active, View.VISIBLE)
            views.setViewVisibility(R.id.widget_pending_badge_zero, View.GONE)
            views.setTextViewText(R.id.widget_pending_badge_active, badgeText)
        } else {
            views.setViewVisibility(R.id.widget_pending_badge_active, View.GONE)
            views.setViewVisibility(R.id.widget_pending_badge_zero, View.VISIBLE)
            views.setTextViewText(R.id.widget_pending_badge_zero, "0")
        }

        // Agenda section header month subtitle
        val cal = Calendar.getInstance()
        val monthTitle = MonthlyPdfReportGenerator.formatMonthTitle(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
        )
        views.setTextViewText(R.id.widget_agenda_title, "Agenda · $monthTitle")

        // Bind scrollable ListView to FinanRWidgetAgendaService
        val serviceIntent = Intent(context, FinanRWidgetAgendaService::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
        }
        views.setRemoteAdapter(R.id.widget_agenda_list, serviceIntent)
        views.setEmptyView(R.id.widget_agenda_list, R.id.widget_agenda_empty)

        // Click template for agenda rows -> opens FinanR Calendar
        val templateIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(PaymentNotificationManager.EXTRA_OPEN_CALENDAR, true)
        }
        val templateFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val agendaItemTemplate = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_CALENDAR_ITEM,
            templateIntent,
            templateFlags,
        )
        views.setPendingIntentTemplate(R.id.widget_agenda_list, agendaItemTemplate)

        // 1. Button: Ingreso (+)
        views.setOnClickPendingIntent(
            R.id.widget_btn_add_income,
            createActivityPendingIntent(context, REQUEST_ADD_INCOME) {
                putExtra(EXTRA_WIDGET_OPEN_ADD_INCOME, true)
            },
        )

        // 2. Button: Gasto (-)
        views.setOnClickPendingIntent(
            R.id.widget_btn_add_expense,
            createActivityPendingIntent(context, REQUEST_ADD_EXPENSE) {
                putExtra(EXTRA_WIDGET_OPEN_ADD_EXPENSE, true)
            },
        )

        // 3. Button: Transferir
        views.setOnClickPendingIntent(
            R.id.widget_btn_add_transfer,
            createActivityPendingIntent(context, REQUEST_ADD_TRANSFER) {
                putExtra(EXTRA_WIDGET_OPEN_ADD_TRANSFER, true)
            },
        )

        // 4. Bar: Compras sin confirmar -> opens PendingTransactionsSheet (confirm or discard)
        views.setOnClickPendingIntent(
            R.id.widget_pending_bar,
            createActivityPendingIntent(context, REQUEST_OPEN_PENDING) {
                putExtra(AutoDetectPreferencesManager.EXTRA_OPEN_PENDING, true)
            },
        )

        // 5. Agenda header & empty state -> opens FinanR Calendar
        val openCalendarIntent = createActivityPendingIntent(context, REQUEST_OPEN_CALENDAR) {
            putExtra(PaymentNotificationManager.EXTRA_OPEN_CALENDAR, true)
        }
        views.setOnClickPendingIntent(R.id.widget_agenda_header, openCalendarIntent)
        views.setOnClickPendingIntent(R.id.widget_agenda_empty, openCalendarIntent)

        return views
    }

    private fun createActivityPendingIntent(
        context: Context,
        requestCode: Int,
        configure: Intent.() -> Unit = {},
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            configure()
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val EXTRA_WIDGET_OPEN_ADD_INCOME = "extra_widget_open_add_income"
        const val EXTRA_WIDGET_OPEN_ADD_EXPENSE = "extra_widget_open_add_expense"
        const val EXTRA_WIDGET_OPEN_ADD_TRANSFER = "extra_widget_open_add_transfer"
        const val EXTRA_WIDGET_OPEN_SCAN_RECEIPT = "extra_widget_open_scan_receipt"

        private const val REQUEST_ADD_INCOME = 7101
        private const val REQUEST_ADD_EXPENSE = 7102
        private const val REQUEST_ADD_TRANSFER = 7103
        private const val REQUEST_OPEN_PENDING = 7104
        private const val REQUEST_OPEN_CALENDAR = 7105
        private const val REQUEST_OPEN_CALENDAR_ITEM = 7106

        /**
         * Requests an immediate refresh of all active FinanR Home Screen widgets
         * and their scrollable agenda list.
         */
        fun requestUpdate(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, FinanRWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                val intent = Intent(appContext, FinanRWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                appContext.sendBroadcast(intent)
                manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_agenda_list)
            }
        }
    }
}
