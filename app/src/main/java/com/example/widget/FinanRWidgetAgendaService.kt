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
 * inside the FinanR Home Screen widget.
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
    private val colorWeekdayToday = Color.parseColor("#F4F5F7")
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
                    maxItems = 40,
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
        val views = RemoteViews(context.packageName, R.layout.widget_agenda_item)
        val item = rows.getOrNull(position) ?: return views

        // Left date column (shown only on the first event of each day, Google Calendar Agenda style)
        if (item.isFirstOfDay) {
            views.setViewVisibility(R.id.agenda_date_col, View.VISIBLE)
            views.setTextViewText(R.id.agenda_day_of_week, item.weekdayShort)
            views.setTextColor(
                R.id.agenda_day_of_week,
                if (item.isToday) colorWeekdayToday else colorWeekdayMuted,
            )
            if (item.isToday) {
                views.setViewVisibility(R.id.agenda_day_number_today, View.VISIBLE)
                views.setViewVisibility(R.id.agenda_day_number_normal, View.GONE)
                views.setTextViewText(R.id.agenda_day_number_today, item.dayNumberText)
            } else {
                views.setViewVisibility(R.id.agenda_day_number_today, View.GONE)
                views.setViewVisibility(R.id.agenda_day_number_normal, View.VISIBLE)
                views.setTextViewText(R.id.agenda_day_number_normal, item.dayNumberText)
            }
            if (item.showMonthLabel) {
                views.setViewVisibility(R.id.agenda_month_short, View.VISIBLE)
                views.setTextViewText(R.id.agenda_month_short, item.monthShort)
            } else {
                views.setViewVisibility(R.id.agenda_month_short, View.GONE)
            }
        } else {
            views.setViewVisibility(R.id.agenda_date_col, View.INVISIBLE)
        }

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

        // Tap any agenda item -> open FinanR Calendar
        val fillInIntent = Intent().apply {
            putExtra(PaymentNotificationManager.EXTRA_OPEN_CALENDAR, true)
        }
        views.setOnClickFillInIntent(R.id.agenda_row_root, fillInIntent)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()

    override fun hasStableIds(): Boolean = true
}
