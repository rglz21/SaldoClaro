package com.example

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.GoalContributionEntity
import com.example.data.model.RecurrenceFrequency
import com.example.data.model.RecurringKind
import com.example.data.model.SavingsGoalEntity
import com.example.data.model.ScheduledPaymentEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.util.DateMath
import com.example.widget.WidgetAgendaAccent
import com.example.widget.WidgetAgendaBuilder
import com.example.widget.WidgetAgendaRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class WidgetAgendaBuilderTest {

    @Test
    fun buildsGroupedAgendaWithPerDaySummaryCardsCrossMonthLabelsAndSemanticAccents() {
        // Dec 31, 2026
        val dec31 = DateMath.startOfMonth(2026, Calendar.DECEMBER) + 30L * 86_400_000L
        val jan02 = dec31 + 2L * 86_400_000L

        val debit = AccountEntity(
            id = 1L,
            name = "Agrícola",
            type = AccountType.DEBIT.name,
            balance = 500.0,
        )

        val scheduled = listOf(
            ScheduledPaymentEntity(
                id = 1L,
                name = "Diezmo",
                kind = RecurringKind.RECURRING_BILL.name,
                amount = 100.23,
                accountId = 1L,
                category = "Otros",
                frequency = RecurrenceFrequency.MONTHLY.name,
                nextDueDateMillis = dec31,
                isActive = true,
            ),
            ScheduledPaymentEntity(
                id = 2L,
                name = "Bono Fin de Año",
                kind = RecurringKind.ONE_TIME_INCOME.name,
                amount = 450.0,
                accountId = 1L,
                category = "Salario",
                frequency = RecurrenceFrequency.ONCE.name,
                nextDueDateMillis = dec31,
                isActive = true,
            ),
            ScheduledPaymentEntity(
                id = 3L,
                name = "Internet",
                kind = RecurringKind.SUBSCRIPTION.name,
                amount = 35.0,
                accountId = 1L,
                category = "Servicios",
                frequency = RecurrenceFrequency.MONTHLY.name,
                nextDueDateMillis = jan02,
                isActive = true,
            ),
        )

        val goal = SavingsGoalEntity(
            id = 10L,
            name = "Fondo Viaje",
            targetAmount = 1000.0,
            accountId = 1L,
        )
        val contribs = listOf(
            GoalContributionEntity(
                id = 101L,
                goalId = 10L,
                scheduledDateMillis = jan02,
                plannedAmount = 50.0,
                isPaid = false,
            ),
            GoalContributionEntity(
                id = 102L,
                goalId = 10L,
                scheduledDateMillis = dec31,
                plannedAmount = 50.0,
                isPaid = true,
                paidAmount = 50.0,
            ),
        )

        val txs = listOf(
            TransactionEntity(
                id = 99L,
                title = "Cashback",
                amount = 3.52,
                type = TransactionType.INCOME.name,
                category = "Otros",
                accountId = 1L,
                dateMillis = dec31 + 3_600_000L,
            ),
        )

        val rows = WidgetAgendaBuilder.buildUpcomingAgenda(
            todayStartMillis = dec31,
            accounts = listOf(debit),
            scheduledPayments = scheduled,
            savingsGoals = listOf(goal),
            goalContributions = contribs,
            transactions = txs,
            withinDays = 10,
        )

        // Expect 7 rows total:
        // [0] DaySummary Dec 31 (income 453.52, expense 100.23, net +353.29)
        // [1..3] 3 events on Dec 31 (Bono, Diezmo, Cashback; paid goal excluded)
        // [4] DaySummary Jan 2 (income 0.0, expense 35.0, net -35.0)
        // [5..6] 2 events on Jan 2 (Internet, Fondo Viaje)
        assertEquals(7, rows.size)

        val decSummary = rows[0] as WidgetAgendaRow.DaySummary
        assertTrue(decSummary.isToday)
        assertEquals("HOY", decSummary.weekdayShort)
        assertEquals("31", decSummary.dayNumberText)
        assertEquals(453.52, decSummary.dayIncome, 0.01)
        assertEquals(100.23, decSummary.dayExpense, 0.01)
        assertEquals(353.29, decSummary.dayNetFlow, 0.01)
        assertTrue(decSummary.netFlowText.startsWith("+"))

        val firstDecEvent = rows[1] as WidgetAgendaRow.EventItem
        assertEquals(WidgetAgendaAccent.INCOME, firstDecEvent.accent)
        assertTrue(firstDecEvent.amountText.startsWith("+"))

        val secondDecEvent = rows[2] as WidgetAgendaRow.EventItem
        assertEquals(WidgetAgendaAccent.EXPENSE, secondDecEvent.accent)
        assertTrue(secondDecEvent.amountText.startsWith("-"))

        val janSummary = rows[4] as WidgetAgendaRow.DaySummary
        assertFalse(janSummary.isToday)
        assertTrue(janSummary.showMonthLabel)
        assertEquals("ENE", janSummary.monthShort)
        assertEquals("2", janSummary.dayNumberText)
        assertEquals(0.0, janSummary.dayIncome, 0.01)
        assertEquals(35.0, janSummary.dayExpense, 0.01)
        assertEquals(-35.0, janSummary.dayNetFlow, 0.01)
        assertTrue(janSummary.netFlowText.startsWith("-"))

        val janGoalEvent = rows[6] as WidgetAgendaRow.EventItem
        assertEquals(WidgetAgendaAccent.GOAL, janGoalEvent.accent)
        assertTrue(janGoalEvent.title.contains("Fondo Viaje"))
    }
}
