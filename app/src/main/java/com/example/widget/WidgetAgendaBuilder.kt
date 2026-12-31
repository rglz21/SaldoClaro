package com.example.widget

import com.example.data.model.AccountEntity
import com.example.data.model.GoalContributionEntity
import com.example.data.model.SavingsGoalEntity
import com.example.data.model.ScheduledPaymentEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.util.CalendarProjector
import com.example.util.DateMath
import com.example.util.FinanceFormatters
import com.example.util.ProjectedEventKind
import java.util.Calendar

enum class WidgetAgendaAccent {
    INCOME,
    EXPENSE,
    GOAL,
    NEUTRAL,
}

data class WidgetAgendaRow(
    val id: String,
    val dayMillis: Long,
    val weekdayShort: String,
    val dayNumberText: String,
    val monthShort: String,
    val isFirstOfDay: Boolean,
    val isToday: Boolean,
    val showMonthLabel: Boolean,
    val title: String,
    val subtitle: String,
    val amountText: String,
    val accent: WidgetAgendaAccent,
)

/**
 * Builds the flat list of upcoming agenda items (Google Calendar Agenda style)
 * for the FinanR Home Screen widget over the next [withinDays] days.
 */
object WidgetAgendaBuilder {

    private val spanishWeekdays = arrayOf("", "DOM", "LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB")
    private val spanishMonths = arrayOf(
        "ENE", "FEB", "MAR", "ABR", "MAY", "JUN",
        "JUL", "AGO", "SEP", "OCT", "NOV", "DIC",
    )

    private data class RawAgendaEntry(
        val id: String,
        val dayMillis: Long,
        val sortPriority: Int,
        val title: String,
        val subtitle: String,
        val amountText: String,
        val accent: WidgetAgendaAccent,
    )

    fun buildUpcomingAgenda(
        todayStartMillis: Long,
        accounts: List<AccountEntity>,
        scheduledPayments: List<ScheduledPaymentEntity>,
        savingsGoals: List<SavingsGoalEntity> = emptyList(),
        goalContributions: List<GoalContributionEntity> = emptyList(),
        transactions: List<TransactionEntity> = emptyList(),
        withinDays: Int = 60,
        maxItems: Int = 40,
    ): List<WidgetAgendaRow> {
        val accountMap = accounts.associateBy { it.id }
        val entries = mutableListOf<RawAgendaEntry>()

        // 1. All projected upcoming events (recurring bills, subscriptions, recurring/one-time incomes,
        //    one-time payments, credit card cutoffs & due dates, bank/lent loans, unpaid goal contributions)
        val projected = CalendarProjector.nextUpcomingEvents(
            todayStartMillis = todayStartMillis,
            accounts = accounts,
            scheduledPayments = scheduledPayments,
            withinDays = withinDays,
            savingsGoals = savingsGoals,
            goalContributions = goalContributions,
        )

        projected
            .filterNot { it.kind == ProjectedEventKind.GOAL_CONTRIBUTION && it.isGoalContributionPaid }
            .forEach { ev ->
                val accent = when {
                    ev.kind == ProjectedEventKind.GOAL_CONTRIBUTION -> WidgetAgendaAccent.GOAL
                    ev.isInflow -> WidgetAgendaAccent.INCOME
                    ev.isOutflow -> WidgetAgendaAccent.EXPENSE
                    else -> WidgetAgendaAccent.NEUTRAL
                }
                val amountText = when {
                    ev.kind == ProjectedEventKind.CARD_CUTOFF -> "Corte"
                    ev.kind == ProjectedEventKind.CARD_PAYMENT_DUE && ev.amount <= 0.004 -> "Límite"
                    ev.kind == ProjectedEventKind.GOAL_CONTRIBUTION ->
                        FinanceFormatters.currency(ev.amount)
                    ev.isInflow -> "+${FinanceFormatters.currency(ev.amount)}"
                    ev.isOutflow -> "-${FinanceFormatters.currency(ev.amount)}"
                    ev.amount > 0.004 -> FinanceFormatters.currency(ev.amount)
                    else -> ev.kind.shortBadge
                }
                entries.add(
                    RawAgendaEntry(
                        id = ev.id,
                        dayMillis = ev.dateMillis,
                        sortPriority = ev.kind.ordinal,
                        title = ev.title,
                        subtitle = ev.subtitle,
                        amountText = amountText,
                        accent = accent,
                    )
                )
            }

        // 2. Also include real transactions logged today or dated in the upcoming window
        val windowEndExclusive = todayStartMillis + (withinDays + 1) * 86_400_000L
        transactions
            .filter { it.dateMillis in todayStartMillis until windowEndExclusive }
            .sortedByDescending { it.dateMillis }
            .forEach { tx ->
                val dayMs = DateMath.startOfDay(tx.dateMillis)
                val accName = accountMap[tx.accountId]?.name ?: "Cuenta"
                val accent = when (tx.transactionType) {
                    TransactionType.INCOME -> WidgetAgendaAccent.INCOME
                    TransactionType.EXPENSE -> WidgetAgendaAccent.EXPENSE
                    TransactionType.TRANSFER -> WidgetAgendaAccent.GOAL
                }
                val amountText = when (tx.transactionType) {
                    TransactionType.INCOME -> "+${FinanceFormatters.currency(tx.amount)}"
                    TransactionType.EXPENSE -> "-${FinanceFormatters.currency(tx.amount)}"
                    TransactionType.TRANSFER -> FinanceFormatters.currency(tx.amount)
                }
                entries.add(
                    RawAgendaEntry(
                        id = "tx_${tx.id}",
                        dayMillis = dayMs,
                        sortPriority = 100,
                        title = tx.title.ifBlank { tx.categoryLabel },
                        subtitle = "Registrado · $accName",
                        amountText = amountText,
                        accent = accent,
                    )
                )
            }

        val sorted = entries
            .sortedWith(compareBy<RawAgendaEntry> { it.dayMillis }.thenBy { it.sortPriority }.thenBy { it.title })
            .take(maxItems)

        val todayCal = Calendar.getInstance().apply { timeInMillis = todayStartMillis }
        val todayMonth = todayCal.get(Calendar.MONTH)
        val todayYear = todayCal.get(Calendar.YEAR)

        var lastDayMillis = Long.MIN_VALUE
        var lastMonthKey = -1

        return sorted.map { entry ->
            val cal = Calendar.getInstance().apply { timeInMillis = entry.dayMillis }
            val dayOfWeekIdx = cal.get(Calendar.DAY_OF_WEEK).coerceIn(1, 7)
            val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
            val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
            val year = cal.get(Calendar.YEAR)
            val monthKey = year * 12 + monthIdx

            val isFirstOfDay = entry.dayMillis != lastDayMillis
            val isToday = entry.dayMillis == todayStartMillis
            val showMonth = isFirstOfDay && (
                (monthIdx != todayMonth || year != todayYear) &&
                    (monthKey != lastMonthKey || lastDayMillis == Long.MIN_VALUE)
                )

            lastDayMillis = entry.dayMillis
            lastMonthKey = monthKey

            WidgetAgendaRow(
                id = entry.id,
                dayMillis = entry.dayMillis,
                weekdayShort = if (isToday) "HOY" else spanishWeekdays[dayOfWeekIdx],
                dayNumberText = dayOfMonth.toString(),
                monthShort = spanishMonths[monthIdx],
                isFirstOfDay = isFirstOfDay,
                isToday = isToday,
                showMonthLabel = showMonth,
                title = entry.title,
                subtitle = entry.subtitle,
                amountText = entry.amountText,
                accent = entry.accent,
            )
        }
    }
}
