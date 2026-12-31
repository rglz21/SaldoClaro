package com.example.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.example.R
import com.example.data.local.FinanceDatabase
import com.example.notifications.PaymentNotificationManager
import com.example.util.DateMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * RemoteViewsService backing the scrollable Google Calendar-style Agenda ListView
 * inside the FinanR Home Screen widget, with a 3-tile daily summary header
 * (Ingresado, Gastado, Flujo neto) at the start of every day.
 */
class FinanRWidgetAgendaService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return FinanRWidgetAgendaFactory(applicationContext)
    }
}

private class FinanRWidgetAgendaFactory(
    private val context: Context,
) : RemoteViewsService.RemoteViewsFactory {

    private var rows: List<WidgetAgendaRow> = emptyList()

    private val colorIncome = Color.parseColor("#22C55E")
    private val colorExpense = Color.parseColor("#EF4444")
    private val colorGoal = Color.parseColor("#60A5FA")
    private val colorNeutral = Color.parseColor("#9AA0AE")
    private val colorPrimaryText = Color.parseColor("#F4F5F7")
    private val colorWeekdayMuted = Color.parseColor("#8A919E")

    override fun onCreate() {
        // Data is loaded in onDataSetChanged()
    }

    override fun onDataSetChanged() {
        runCatching {
            val dao = FinanceDatabase.getInstance(context).financeDao()
            rows = runBlocking(Dispatchers.IO) {
                val accounts = dao.getAllAccountsOnce()
                val scheduled = dao.getAllScheduledPaymentsOnce()
                val goals = dao.getAllSavingsGoalsOnce()
                val contributions = dao.getAllGoalContributionsOnce()
                val transactions = dao.getAllTransactionsOnce()

                WidgetAgendaBuilder.buildUpcomingAgenda(
                    todayStartMillis = DateMath.startOfDay(),
                    accounts = accounts,
                    scheduledPayments = scheduled,
                    savingsGoals = goals,
                    goalContributions = contributions,
                    transactions = transactions,
                    withinDays = 60,
                    maxEvents = 40,
                )
            }
        }.onFailure {
            rows = emptyList()
        }
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val item = rows.getOrNull(position)
            ?: return RemoteViews(context.packageName, R.layout.widget_agenda_item)

        val fillInIntent = Intent().apply {
            putExtra(PaymentNotificationManager.EXTRA_OPEN_CALENDAR, true)
        }

        return when (item) {
            is WidgetAgendaRow.DaySummary -> buildDaySummaryViews(item, fillInIntent)
            is WidgetAgendaRow.EventItem -> buildEventItemViews(item, fillInIntent)
        }
    }

    private fun buildDaySummaryViews(
        item: WidgetAgendaRow.DaySummary,
        fillInIntent: Intent,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_agenda_day_summary)

        views.setTextViewText(R.id.agenda_summary_day_of_week, item.weekdayShort)
        views.setTextColor(
            R.id.agenda_summary_day_of_week,
            if (item.isToday) colorPrimaryText else colorWeekdayMuted,
        )
        if (item.isToday) {
            views.setViewVisibility(R.id.agenda_summary_day_today, View.VISIBLE)
            views.setViewVisibility(R.id.agenda_summary_day_normal, View.GONE)
            views.setTextViewText(R.id.agenda_summary_day_today, item.dayNumberText)
        } else {
            views.setViewVisibility(R.id.agenda_summary_day_today, View.GONE)
            views.setViewVisibility(R.id.agenda_summary_day_normal, View.VISIBLE)
            views.setTextViewText(R.id.agenda_summary_day_normal, item.dayNumberText)
        }
        if (item.showMonthLabel) {
            views.setViewVisibility(R.id.agenda_summary_month_short, View.VISIBLE)
            views.setTextViewText(R.id.agenda_summary_month_short, item.monthShort)
        } else {
            views.setViewVisibility(R.id.agenda_summary_month_short, View.GONE)
        }

        // Ingresado
        views.setTextViewText(R.id.agenda_summary_income, item.incomeText)
        views.setTextColor(
            R.id.agenda_summary_income,
            if (item.dayIncome > 0.004) colorIncome else colorPrimaryText,
        )

        // Gastado
        views.setTextViewText(R.id.agenda_summary_expense, item.expenseText)
        views.setTextColor(
            R.id.agenda_summary_expense,
            if (item.dayExpense > 0.004) colorExpense else colorPrimaryText,
        )

        // Flujo neto
        views.setTextViewText(R.id.agenda_summary_net, item.netFlowText)
        views.setTextColor(
            R.id.agenda_summary_net,
            when {
                item.dayNetFlow > 0.004 -> colorIncome
                item.dayNetFlow < -0.004 -> colorExpense
                else -> colorPrimaryText
            },
        )

        views.setOnClickFillInIntent(R.id.agenda_summary_root, fillInIntent)
        return views
    }

    private fun buildEventItemViews(
        item: WidgetAgendaRow.EventItem,
        fillInIntent: Intent,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_agenda_item)

        // Date column is shown on the DaySummary header row above; keep aligned & clean here
        views.setViewVisibility(R.id.agenda_date_col, View.INVISIBLE)

        // Semantic left stripe
        views.setViewVisibility(
            R.id.agenda_stripe_income,
            if (item.accent == WidgetAgendaAccent.INCOME) View.VISIBLE else View.GONE,
        )
        views.setViewVisibility(
            R.id.agenda_stripe_expense,
            if (item.accent == WidgetAgendaAccent.EXPENSE) View.VISIBLE else View.GONE,
        )
        views.setViewVisibility(
            R.id.agenda_stripe_goal,
            if (item.accent == WidgetAgendaAccent.GOAL) View.VISIBLE else View.GONE,
        )
        views.setViewVisibility(
            R.id.agenda_stripe_neutral,
            if (item.accent == WidgetAgendaAccent.NEUTRAL) View.VISIBLE else View.GONE,
        )

        // Event card text & amount
        views.setTextViewText(R.id.agenda_event_title, item.title)
        views.setTextViewText(R.id.agenda_event_subtitle, item.subtitle)
        views.setTextViewText(R.id.agenda_event_amount, item.amountText)
        views.setTextColor(
            R.id.agenda_event_amount,
            when (item.accent) {
                WidgetAgendaAccent.INCOME -> colorIncome
                WidgetAgendaAccent.EXPENSE -> colorExpense
                WidgetAgendaAccent.GOAL -> colorGoal
                WidgetAgendaAccent.NEUTRAL -> colorNeutral
            },
        )

        views.setOnClickFillInIntent(R.id.agenda_row_root, fillInIntent)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 2

    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()

    override fun hasStableIds(): Boolean = true
}
