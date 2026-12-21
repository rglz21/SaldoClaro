package com.example

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.GoalContributionEntity
import com.example.data.model.GoalContributionFrequency
import com.example.data.model.GoalFilterMode
import com.example.data.model.SavingsGoalEntity
import com.example.util.CalendarProjector
import com.example.util.DateMath
import com.example.util.ProjectedEventKind
import com.example.util.SavingsGoalHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SavingsGoalHelperTest {

    private fun dateMillis(year: Int, monthZeroBased: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun weeklyScheduleBetweenStartAndEndGeneratesExactDatesAndSplitsTarget() {
        val start = dateMillis(2026, Calendar.JANUARY, 1)
        val end = dateMillis(2026, Calendar.JANUARY, 22)

        val drafts = SavingsGoalHelper.generateScheduleDrafts(
            frequency = GoalContributionFrequency.WEEKLY,
            startDateMillis = start,
            endDateMillis = end,
            targetAmount = 1000.0,
            defaultContributionAmount = 0.0,
        )

        assertEquals(4, drafts.size) // Jan 1, 8, 15, 22
        assertEquals(1000.0, drafts.sumOf { it.plannedAmount }, 0.01)
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.JANUARY, 1)), DateMath.startOfDay(drafts[0].scheduledDateMillis))
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.JANUARY, 8)), DateMath.startOfDay(drafts[1].scheduledDateMillis))
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.JANUARY, 15)), DateMath.startOfDay(drafts[2].scheduledDateMillis))
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.JANUARY, 22)), DateMath.startOfDay(drafts[3].scheduledDateMillis))
    }

    @Test
    fun biweeklyScheduleWithoutEndDateInfersInstallmentCountFromTargetAndDefault() {
        val start = dateMillis(2026, Calendar.FEBRUARY, 1)

        val drafts = SavingsGoalHelper.generateScheduleDrafts(
            frequency = GoalContributionFrequency.BIWEEKLY,
            startDateMillis = start,
            endDateMillis = null,
            targetAmount = 1500.0,
            defaultContributionAmount = 500.0,
        )

        assertEquals(3, drafts.size)
        assertTrue(drafts.all { it.plannedAmount == 500.0 })
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.FEBRUARY, 15)), DateMath.startOfDay(drafts[1].scheduledDateMillis))
    }

    @Test
    fun monthlyScheduleClampsEndOfMonthProperly() {
        val start = dateMillis(2026, Calendar.JANUARY, 31)
        val end = dateMillis(2026, Calendar.MARCH, 31)

        val drafts = SavingsGoalHelper.generateScheduleDrafts(
            frequency = GoalContributionFrequency.MONTHLY,
            startDateMillis = start,
            endDateMillis = end,
            targetAmount = 0.0,
            defaultContributionAmount = 300.0,
        )

        assertEquals(3, drafts.size)
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.JANUARY, 31)), DateMath.startOfDay(drafts[0].scheduledDateMillis))
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.FEBRUARY, 28)), DateMath.startOfDay(drafts[1].scheduledDateMillis))
        assertEquals(DateMath.startOfDay(dateMillis(2026, Calendar.MARCH, 31)), DateMath.startOfDay(drafts[2].scheduledDateMillis))
    }

    @Test
    fun variableContributionsProgressAndFilteringWorkCorrectly() {
        val savingsAccount = AccountEntity(id = 10L, name = "Ahorro Principal", type = AccountType.SAVINGS.name, balance = 2500.0)
        val openGoal = SavingsGoalEntity(
            id = 1L,
            name = "Fondo Emergencia",
            targetAmount = 1000.0,
            accountId = savingsAccount.id,
            frequency = GoalContributionFrequency.BIWEEKLY.name,
            isVariableAmount = true,
            isClosed = false,
        )
        val closedGoal = SavingsGoalEntity(
            id = 2L,
            name = "Laptop",
            targetAmount = 800.0,
            accountId = savingsAccount.id,
            frequency = GoalContributionFrequency.MONTHLY.name,
            isClosed = true,
            closedAtMillis = dateMillis(2026, Calendar.JANUARY, 10),
        )

        val contributions = listOf(
            GoalContributionEntity(
                id = 101L,
                goalId = 1L,
                scheduledDateMillis = dateMillis(2026, Calendar.MARCH, 1),
                plannedAmount = 300.0,
                isPaid = true,
                paidAmount = 350.0, // variable higher payment
                paidDateMillis = dateMillis(2026, Calendar.MARCH, 1),
            ),
            GoalContributionEntity(
                id = 102L,
                goalId = 1L,
                scheduledDateMillis = dateMillis(2026, Calendar.MARCH, 15),
                plannedAmount = 250.0,
                isPaid = false,
            ),
            GoalContributionEntity(
                id = 103L,
                goalId = 1L,
                scheduledDateMillis = dateMillis(2026, Calendar.MARCH, 29),
                plannedAmount = 400.0,
                isPaid = false,
            ),
        )

        val openSummary = SavingsGoalHelper.buildSummary(
            goal = openGoal,
            account = savingsAccount,
            contributions = contributions,
            todayStartMillis = DateMath.startOfDay(dateMillis(2026, Calendar.MARCH, 20)),
        )
        val closedSummary = SavingsGoalHelper.buildSummary(
            goal = closedGoal,
            account = savingsAccount,
            contributions = emptyList(),
        )

        assertEquals(1, openSummary.paidCount)
        assertEquals(2, openSummary.pendingCount)
        assertEquals(350.0, openSummary.paidTotal, 0.01)
        assertEquals(650.0, openSummary.pendingTotal, 0.01)
        assertEquals(650.0, openSummary.remainingAmount, 0.01)
        assertEquals(35, openSummary.progressPercent)
        assertEquals(1, openSummary.overdueCount) // March 15 is before March 20
        assertFalse(openSummary.isGoalReached)

        val all = listOf(openSummary, closedSummary)
        assertEquals(2, SavingsGoalHelper.filterSummaries(all, GoalFilterMode.ALL).size)
        assertEquals(1, SavingsGoalHelper.filterSummaries(all, GoalFilterMode.OPEN).size)
        assertEquals(1, SavingsGoalHelper.filterSummaries(all, GoalFilterMode.CLOSED).size)
        assertEquals(openGoal.id, SavingsGoalHelper.filterSummaries(all, GoalFilterMode.OPEN).first().goal.id)
        assertEquals(closedGoal.id, SavingsGoalHelper.filterSummaries(all, GoalFilterMode.CLOSED).first().goal.id)
    }

    @Test
    fun calendarProjectorShowsOpenGoalContributionDatesAndHidesClosedGoals() {
        val account = AccountEntity(id = 10L, name = "Cuenta Ahorro", type = AccountType.SAVINGS.name, balance = 1200.0)
        val openGoal = SavingsGoalEntity(id = 1L, name = "Viaje", targetAmount = 1000.0, accountId = 10L, isClosed = false)
        val closedGoal = SavingsGoalEntity(id = 2L, name = "Cerrada", targetAmount = 500.0, accountId = 10L, isClosed = true)

        val c1Date = dateMillis(2026, Calendar.APRIL, 10)
        val c2Date = dateMillis(2026, Calendar.APRIL, 24)
        val closedDate = dateMillis(2026, Calendar.APRIL, 15)

        val contributions = listOf(
            GoalContributionEntity(id = 1L, goalId = 1L, scheduledDateMillis = c1Date, plannedAmount = 200.0, isPaid = false),
            GoalContributionEntity(id = 2L, goalId = 1L, scheduledDateMillis = c2Date, plannedAmount = 350.0, isPaid = false),
            GoalContributionEntity(id = 3L, goalId = 2L, scheduledDateMillis = closedDate, plannedAmount = 250.0, isPaid = false),
        )

        val projected = CalendarProjector.projectMonth(
            year = 2026,
            month = Calendar.APRIL,
            accounts = listOf(account),
            scheduledPayments = emptyList(),
            todayStartMillis = DateMath.startOfDay(dateMillis(2026, Calendar.APRIL, 1)),
            savingsGoals = listOf(openGoal, closedGoal),
            goalContributions = contributions,
        )

        val day10Events = projected[DateMath.startOfDay(c1Date)].orEmpty()
        val day24Events = projected[DateMath.startOfDay(c2Date)].orEmpty()
        val day15Events = projected[DateMath.startOfDay(closedDate)].orEmpty()

        assertEquals(1, day10Events.size)
        assertEquals(ProjectedEventKind.GOAL_CONTRIBUTION, day10Events.first().kind)
        assertEquals(200.0, day10Events.first().amount, 0.01)
        assertEquals(1L, day10Events.first().goalId)

        assertEquals(1, day24Events.size)
        assertEquals(350.0, day24Events.first().amount, 0.01)

        assertTrue(day15Events.isEmpty())
    }

    @Test
    fun incrementalContributionsIncreaseByStepEachPeriod() {
        val start = dateMillis(2026, Calendar.JANUARY, 1)
        val end = dateMillis(2026, Calendar.JANUARY, 22)

        val drafts = SavingsGoalHelper.generateScheduleDrafts(
            frequency = GoalContributionFrequency.WEEKLY,
            startDateMillis = start,
            endDateMillis = end,
            targetAmount = 0.0,
            defaultContributionAmount = 1.0,
            incrementAmount = 1.0,
        )

        assertEquals(4, drafts.size) // Jan 1, 8, 15, 22
        assertEquals(1.0, drafts[0].plannedAmount, 0.001)
        assertEquals(2.0, drafts[1].plannedAmount, 0.001)
        assertEquals(3.0, drafts[2].plannedAmount, 0.001)
        assertEquals(4.0, drafts[3].plannedAmount, 0.001)
        assertEquals(10.0, drafts.sumOf { it.plannedAmount }, 0.001)
    }

    @Test
    fun incrementalContributionsWithoutEndDateStopWhenTargetReached() {
        val start = dateMillis(2026, Calendar.FEBRUARY, 1)

        val drafts = SavingsGoalHelper.generateScheduleDrafts(
            frequency = GoalContributionFrequency.WEEKLY,
            startDateMillis = start,
            endDateMillis = null,
            targetAmount = 10.0,
            defaultContributionAmount = 1.0,
            incrementAmount = 1.0,
        )

        assertEquals(4, drafts.size) // 1 + 2 + 3 + 4 = 10
        assertEquals(listOf(1.0, 2.0, 3.0, 4.0), drafts.map { it.plannedAmount })
    }

    @Test
    fun incrementalContributionsDefaultToIncrementWhenInitialIsZeroAndSuggestNextWorks() {
        val start = dateMillis(2026, Calendar.MARCH, 1)
        val end = dateMillis(2026, Calendar.MARCH, 15)

        val drafts = SavingsGoalHelper.generateScheduleDrafts(
            frequency = GoalContributionFrequency.WEEKLY,
            startDateMillis = start,
            endDateMillis = end,
            targetAmount = 0.0,
            defaultContributionAmount = 0.0,
            incrementAmount = 5.0,
        )

        assertEquals(listOf(5.0, 10.0, 15.0), drafts.map { it.plannedAmount })

        val nextSuggested = SavingsGoalHelper.suggestNextContributionAmount(
            existingAmounts = drafts.map { it.plannedAmount },
            defaultContributionAmount = 0.0,
            incrementAmount = 5.0,
        )
        assertEquals(20.0, nextSuggested, 0.001)
    }
}
