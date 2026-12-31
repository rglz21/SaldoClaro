package com.example.widget

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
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
import kotlin.math.abs

enum class WidgetAgendaAccent {
    INCOME,
    EXPENSE,
    GOAL,
    NEUTRAL,
}

sealed class WidgetAgendaRow {
    abstract val id: String
    abstract val dayMillis: Long

    data class DaySummary(
        override val id: String,
        override val dayMillis: Long,
        val weekdayShort: String,
        val dayNumberText: String,
        val monthShort: String,
        val isToday: Boolean,
        val showMonthLabel: Boolean,
        val dayIncome: Double,
        val dayExpense: Double,
        val dayNetFlow: Double,
        val incomeText: String,
        val expenseText: String,
        val netFlowText: String,
    ) : WidgetAgendaRow()

    data class EventItem(
        override val id: String,
        override val dayMillis: Long,
        val title: String,
        val subtitle: String,
        val amountText: String,
        val accent: WidgetAgendaAccent,
    ) : WidgetAgendaRow()
}

/**
 * Builds the flat list of upcoming agenda items (Google Calendar Agenda style)
 * for the FinanR Home Screen widget over the next [withinDays] days,
 * prepending a compact 3-card daily summary (Ingresado, Gastado, Flujo neto)
 * at the start of every day that has movements.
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
        val inflowAmount: Double = 0.0,
        val outflowAmount: Double = 0.0,
    )

    fun buildUpcomingAgenda(
        todayStartMillis: Long,
        accounts: List<AccountEntity>,
        scheduledPayments: List<ScheduledPaymentEntity>,
        savingsGoals: List<SavingsGoalEntity> = emptyList(),
        goalContributions: List<GoalContributionEntity> = emptyList(),
        transactions: List<TransactionEntity> = emptyList(),
        withinDays: Int = 60,
        maxEvents: Int = 40,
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
                        inflowAmount = if (ev.isInflow) ev.amount else 0.0,
                        outflowAmount = if (ev.isOutflow) ev.amount else 0.0,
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
                val srcAcc = accountMap[tx.accountId]
                val dstAcc = tx.destinationAccountId?.let { accountMap[it] }
                val accName = srcAcc?.name ?: "Cuenta"
                val isLentRepayment = tx.transactionType == TransactionType.TRANSFER &&
                    srcAcc?.accountType == AccountType.LENT_LOAN &&
                    dstAcc?.accountType?.isLiquidAsset == true
                val accent = when {
                    tx.transactionType == TransactionType.INCOME || isLentRepayment -> WidgetAgendaAccent.INCOME
                    tx.transactionType == TransactionType.EXPENSE -> WidgetAgendaAccent.EXPENSE
                    else -> WidgetAgendaAccent.GOAL
                }
                val amountText = when (tx.transactionType) {
                    TransactionType.INCOME -> "+${FinanceFormatters.currency(tx.amount)}"
                    TransactionType.EXPENSE -> "-${FinanceFormatters.currency(tx.amount)}"
                    TransactionType.TRANSFER -> if (isLentRepayment) {
                        "+${FinanceFormatters.currency(tx.amount)}"
                    } else {
                        FinanceFormatters.currency(tx.amount)
                    }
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
                        inflowAmount = if (tx.transactionType == TransactionType.INCOME || isLentRepayment) tx.amount else 0.0,
                        outflowAmount = if (tx.transactionType == TransactionType.EXPENSE) tx.amount else 0.0,
                    )
                )
            }

        val sortedEvents = entries
            .sortedWith(compareBy<RawAgendaEntry> { it.dayMillis }.thenBy { it.sortPriority }.thenBy { it.title })
            .take(maxEvents)

        if (sortedEvents.isEmpty()) return emptyList()

        val todayCal = Calendar.getInstance().apply { timeInMillis = todayStartMillis }
        val todayMonth = todayCal.get(Calendar.MONTH)
        val todayYear = todayCal.get(Calendar.YEAR)

        val groupedByDay = linkedMapOf<Long, MutableList<RawAgendaEntry>>()
        sortedEvents.forEach { entry ->
            groupedByDay.getOrPut(entry.dayMillis) { mutableListOf() }.add(entry)
        }

        val rows = mutableListOf<WidgetAgendaRow>()
        var lastMonthKey = -1

        groupedByDay.forEach { (dayMs, dayEntries) ->
            val cal = Calendar.getInstance().apply { timeInMillis = dayMs }
            val dayOfWeekIdx = cal.get(Calendar.DAY_OF_WEEK).coerceIn(1, 7)
            val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
            val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
            val year = cal.get(Calendar.YEAR)
            val monthKey = year * 12 + monthIdx

            val isToday = dayMs == todayStartMillis
            val showMonth = (monthIdx != todayMonth || year != todayYear) &&
                (monthKey != lastMonthKey || rows.isEmpty())
            lastMonthKey = monthKey

            val dayIncome = dayEntries.sumOf { it.inflowAmount }
            val dayExpense = dayEntries.sumOf { it.outflowAmount }
            val dayNetFlow = dayIncome - dayExpense

            val netFlowText = when {
                dayNetFlow > 0.004 -> "+${FinanceFormatters.currency(dayNetFlow)}"
                dayNetFlow < -0.004 -> "-${FinanceFormatters.currency(abs(dayNetFlow))}"
                else -> FinanceFormatters.currency(0.0)
            }

            rows.add(
                WidgetAgendaRow.DaySummary(
                    id = "summary_$dayMs",
                    dayMillis = dayMs,
                    weekdayShort = if (isToday) "HOY" else spanishWeekdays[dayOfWeekIdx],
                    dayNumberText = dayOfMonth.toString(),
                    monthShort = spanishMonths[monthIdx],
                    isToday = isToday,
                    showMonthLabel = showMonth,
                    dayIncome = dayIncome,
                    dayExpense = dayExpense,
                    dayNetFlow = dayNetFlow,
                    incomeText = FinanceFormatters.currency(dayIncome),
                    expenseText = FinanceFormatters.currency(dayExpense),
                    netFlowText = netFlowText,
                )
            )

            dayEntries.forEach { entry ->
                rows.add(
                    WidgetAgendaRow.EventItem(
                        id = entry.id,
                        dayMillis = entry.dayMillis,
                        title = entry.title,
                        subtitle = entry.subtitle,
                        amountText = entry.amountText,
                        accent = entry.accent,
                    )
                )
            }
        }

        return rows
    }
}
