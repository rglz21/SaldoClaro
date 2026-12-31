package com.example

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.GoalContributionEntity
import com.example.data.model.RecurrenceFrequency
import com.example.data.model.RecurringKind
import com.example.data.model.SavingsGoalEntity
import com.example.data.model.ScheduledPaymentEntity
import com.example.util.DateMath
import com.example.widget.WidgetAgendaAccent
import com.example.widget.WidgetAgendaBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class WidgetAgendaBuilderTest {

    @Test
    fun buildsGroupedAgendaWithTodayBadgeCrossMonthLabelsAndSemanticAccents() {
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

        val rows = WidgetAgendaBuilder.buildUpcomingAgenda(
            todayStartMillis = dec31,
            accounts = listOf(debit),
            scheduledPayments = scheduled,
            savingsGoals = listOf(goal),
            goalContributions = contribs,
            withinDays = 10,
        )

        // Expect 4 rows: 2 on Dec 31 (paid goal excluded), 2 on Jan 2 (Internet + unpaid goal)
        assertEquals(4, rows.size)

        // First row on Dec 31 -> Today, isFirstOfDay = true
        assertTrue(rows[0].isToday)
        assertTrue(rows[0].isFirstOfDay)
        assertEquals("HOY", rows[0].weekdayShort)
        assertEquals("31", rows[0].dayNumberText)
        assertEquals(WidgetAgendaAccent.INCOME, rows[0].accent)
        assertTrue(rows[0].amountText.startsWith("+"))

        // Second row on Dec 31 -> grouped under same day, isFirstOfDay = false
        assertTrue(rows[1].isToday)
        assertFalse(rows[1].isFirstOfDay)
        assertEquals(WidgetAgendaAccent.EXPENSE, rows[1].accent)
        assertTrue(rows[1].amountText.startsWith("-"))

        // Third row on Jan 2 -> new day in new month -> showMonthLabel = true ("ENE")
        assertFalse(rows[2].isToday)
        assertTrue(rows[2].isFirstOfDay)
        assertTrue(rows[2].showMonthLabel)
        assertEquals("ENE", rows[2].monthShort)
        assertEquals("2", rows[2].dayNumberText)

        // Fourth row on Jan 2 -> Goal contribution grouped under Jan 2
        assertFalse(rows[3].isFirstOfDay)
        assertEquals(WidgetAgendaAccent.GOAL, rows[3].accent)
        assertTrue(rows[3].title.contains("Fondo Viaje"))
    }
}
