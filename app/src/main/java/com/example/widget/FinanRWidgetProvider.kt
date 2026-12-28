package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.FinanceDatabase
import com.example.data.model.AccountType
import com.example.data.model.TransactionType
import com.example.notifications.AutoDetectPreferencesManager
import com.example.util.DateMath
import com.example.util.FinanceFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * FinanR Home Screen Widget showing live available balance, current month income & expenses,
 * pending auto-detected confirmations badge, and one-tap "+ Gasto" and "Escanear" shortcuts.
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
                val snapshot = loadSnapshot(context.applicationContext)
                appWidgetIds.forEach { widgetId ->
                    val views = buildRemoteViews(context.applicationContext, snapshot)
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private data class WidgetSnapshot(
        val liquidTotal: Double,
        val monthIncome: Double,
        val monthExpense: Double,
        val pendingCount: Int,
    )

    private suspend fun loadSnapshot(context: Context): WidgetSnapshot {
        val dao = FinanceDatabase.getInstance(context).financeDao()
        val accounts = dao.getAllAccountsOnce()
        val transactions = dao.getAllTransactionsOnce()
        val pendingCount = dao.countPendingDetectedTransactions()

        val liquidTotal = accounts
            .filter { it.accountType.isLiquidAsset }
            .sumOf { it.balance }

        val monthStart = DateMath.startOfCurrentMonth()
        val accountTypeMap = accounts.associate { it.id to it.accountType }
        val monthTxs = transactions.filter { it.dateMillis >= monthStart }

        val monthIncome = monthTxs
            .filter { tx ->
                tx.transactionType == TransactionType.INCOME ||
                    (tx.transactionType == TransactionType.TRANSFER &&
                        accountTypeMap[tx.accountId] == AccountType.LENT_LOAN &&
                        accountTypeMap[tx.destinationAccountId]?.isLiquidAsset == true)
            }
            .sumOf { it.amount }

        val monthExpense = monthTxs
            .filter { it.transactionType == TransactionType.EXPENSE }
            .sumOf { it.amount }

        return WidgetSnapshot(
            liquidTotal = liquidTotal,
            monthIncome = monthIncome,
            monthExpense = monthExpense,
            pendingCount = pendingCount,
        )
    }

    private fun buildRemoteViews(
        context: Context,
        snapshot: WidgetSnapshot,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_finanr_summary)

        views.setTextViewText(R.id.widget_balance_amount, FinanceFormatters.currency(snapshot.liquidTotal))
        views.setTextViewText(R.id.widget_month_income, "+${FinanceFormatters.currency(snapshot.monthIncome)}")
        views.setTextViewText(R.id.widget_month_expense, "-${FinanceFormatters.currency(snapshot.monthExpense)}")

        if (snapshot.pendingCount > 0) {
            val badgeLabel = if (snapshot.pendingCount == 1) {
                "1 por confirmar"
            } else {
                "${snapshot.pendingCount} por confirmar"
            }
            views.setViewVisibility(R.id.widget_pending_badge, View.VISIBLE)
            views.setTextViewText(R.id.widget_pending_badge, badgeLabel)
        } else {
            views.setViewVisibility(R.id.widget_pending_badge, View.GONE)
        }

        // Tap card -> open FinanR normally
        views.setOnClickPendingIntent(
            R.id.widget_root,
            createActivityPendingIntent(context, REQUEST_OPEN_APP),
        )

        // Tap pending badge -> open Por confirmar sheet
        views.setOnClickPendingIntent(
            R.id.widget_pending_badge,
            createActivityPendingIntent(context, REQUEST_OPEN_PENDING) {
                putExtra(AutoDetectPreferencesManager.EXTRA_OPEN_PENDING, true)
            },
        )

        // Tap "+ Gasto" -> open AddTransactionSheet directly in Expense mode
        views.setOnClickPendingIntent(
            R.id.widget_btn_add_expense,
            createActivityPendingIntent(context, REQUEST_ADD_EXPENSE) {
                putExtra(EXTRA_WIDGET_OPEN_ADD_EXPENSE, true)
            },
        )

        // Tap "Escanear" -> open AddTransactionSheet and launch scanner dialog immediately
        views.setOnClickPendingIntent(
            R.id.widget_btn_scan_receipt,
            createActivityPendingIntent(context, REQUEST_SCAN_RECEIPT) {
                putExtra(EXTRA_WIDGET_OPEN_SCAN_RECEIPT, true)
            },
        )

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
        const val EXTRA_WIDGET_OPEN_ADD_EXPENSE = "extra_widget_open_add_expense"
        const val EXTRA_WIDGET_OPEN_SCAN_RECEIPT = "extra_widget_open_scan_receipt"

        private const val REQUEST_OPEN_APP = 7101
        private const val REQUEST_OPEN_PENDING = 7102
        private const val REQUEST_ADD_EXPENSE = 7103
        private const val REQUEST_SCAN_RECEIPT = 7104

        /**
         * Requests an immediate refresh of all active FinanR Home Screen widgets.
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
            }
        }
    }
}
