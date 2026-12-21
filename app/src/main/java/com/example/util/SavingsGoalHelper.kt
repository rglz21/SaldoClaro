package com.example.util

import com.example.data.model.AccountEntity
import com.example.data.model.GoalContributionEntity
import com.example.data.model.GoalContributionFrequency
import com.example.data.model.GoalFilterMode
import com.example.data.model.SavingsGoalEntity
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PlannedContributionDraft(
    val id: Long = 0L,
    val scheduledDateMillis: Long,
    val plannedAmount: Double,
    val isPaid: Boolean = false,
    val paidAmount: Double = 0.0,
    val paidDateMillis: Long? = null,
    val linkedTransactionId: Long? = null,
    val note: String = "",
)

data class SavingsGoalSummary(
    val goal: SavingsGoalEntity,
    val account: AccountEntity?,
    val contributions: List<GoalContributionEntity>,
    val paidContributions: List<GoalContributionEntity>,
    val pendingContributions: List<GoalContributionEntity>,
    val paidTotal: Double,
    val pendingTotal: Double,
    val effectiveTarget: Double,
    val remainingAmount: Double,
    val progressRatio: Double,
    val progressPercent: Int,
    val nextPendingContribution: GoalContributionEntity?,
    val overdueCount: Int,
) {
    val paidCount: Int get() = paidContributions.size
    val pendingCount: Int get() = pendingContributions.size
    val totalCount: Int get() = contributions.size
    val isGoalReached: Boolean
        get() = effectiveTarget > 0.0 && paidTotal + 0.004 >= effectiveTarget
}

object SavingsGoalHelper {

    private const val MAX_AUTO_SCHEDULE_ITEMS = 104
    private const val DEFAULT_OPEN_ENDED_COUNT = 12
    private const val NOON_OFFSET_MILLIS = 43_200_000L

    /**
     * Advances a calendar date by one goal contribution period (Semanal, Quincenal, Mensual),
     * preserving the preferred day-of-month when advancing monthly (e.g., 31 -> 28/30 -> 31).
     */
    fun advanceContributionDate(
        currentMillis: Long,
        frequency: GoalContributionFrequency,
        anchorDayOfMonth: Int? = null,
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = DateMath.startOfDay(currentMillis) + NOON_OFFSET_MILLIS
        }
        when (frequency) {
            GoalContributionFrequency.WEEKLY -> cal.add(Calendar.DAY_OF_YEAR, 7)
            GoalContributionFrequency.BIWEEKLY -> cal.add(Calendar.DAY_OF_YEAR, 14)
            GoalContributionFrequency.MONTHLY -> {
                val targetDay = anchorDayOfMonth ?: cal.get(Calendar.DAY_OF_MONTH)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.add(Calendar.MONTH, 1)
                val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                cal.set(Calendar.DAY_OF_MONTH, min(targetDay, maxDay))
            }
        }
        return DateMath.startOfDay(cal.timeInMillis) + NOON_OFFSET_MILLIS
    }

    /**
     * Suggests the amount for the next manually added contribution, honoring incremental steps
     * when [incrementAmount] > 0 (e.g. initial=1, increment=1 -> 1, 2, 3, ...).
     */
    fun suggestNextContributionAmount(
        existingAmounts: List<Double>,
        defaultContributionAmount: Double,
        incrementAmount: Double = 0.0,
    ): Double {
        val cleanDefault = defaultContributionAmount.coerceAtLeast(0.0)
        val cleanIncrement = incrementAmount.coerceAtLeast(0.0)
        if (cleanIncrement > 0.0) {
            val last = existingAmounts.lastOrNull()
            return if (last != null) {
                round2(last + cleanIncrement)
            } else if (cleanDefault > 0.0) {
                round2(cleanDefault)
            } else {
                round2(cleanIncrement)
            }
        }
        return round2(cleanDefault)
    }

    /**
     * Generates a concrete schedule of contribution dates between [startDateMillis] and [endDateMillis].
     * - If [startDateMillis] is null, starts from [todayStartMillis] (noon).
     * - If [incrementAmount] > 0, each contribution increases arithmetically by [incrementAmount]:
     *   contribution #1 = base, #2 = base + increment, #3 = base + 2 * increment, etc.
     * - If [endDateMillis] is null, generates [defaultCount] periods (or enough periods to reach [targetAmount]
     *   when [defaultContributionAmount] > 0 or [incrementAmount] > 0).
     * - If [defaultContributionAmount] <= 0, [incrementAmount] <= 0, and [targetAmount] > 0,
     *   splits [targetAmount] evenly across the generated dates.
     */
    fun generateScheduleDrafts(
        frequency: GoalContributionFrequency,
        startDateMillis: Long?,
        endDateMillis: Long?,
        targetAmount: Double,
        defaultContributionAmount: Double,
        incrementAmount: Double = 0.0,
        todayStartMillis: Long = DateMath.startOfDay(),
        defaultCount: Int = DEFAULT_OPEN_ENDED_COUNT,
    ): List<PlannedContributionDraft> {
        val startDay = DateMath.startOfDay(startDateMillis ?: todayStartMillis)
        val anchorCal = Calendar.getInstance().apply { timeInMillis = startDay }
        val anchorDayOfMonth = anchorCal.get(Calendar.DAY_OF_MONTH)

        val endDay = endDateMillis?.let { DateMath.startOfDay(it) }?.takeIf { it >= startDay }
        val cleanIncrement = incrementAmount.coerceAtLeast(0.0)
        val cleanDefault = defaultContributionAmount.coerceAtLeast(0.0)

        val dates = mutableListOf<Long>()
        var cursor = startDay + NOON_OFFSET_MILLIS

        if (endDay != null) {
            while (DateMath.startOfDay(cursor) <= endDay && dates.size < MAX_AUTO_SCHEDULE_ITEMS) {
                dates.add(cursor)
                cursor = advanceContributionDate(cursor, frequency, anchorDayOfMonth)
            }
        } else if (cleanIncrement > 0.0 && targetAmount > 0.0) {
            val baseAmount = if (cleanDefault > 0.0) round2(cleanDefault) else round2(cleanIncrement)
            var runningSum = 0.0
            var idx = 0
            while (dates.size < MAX_AUTO_SCHEDULE_ITEMS) {
                dates.add(cursor)
                runningSum += round2(baseAmount + idx * cleanIncrement)
                if (runningSum + 0.004 >= targetAmount) break
                cursor = advanceContributionDate(cursor, frequency, anchorDayOfMonth)
                idx++
            }
        } else {
            val inferredCount = if (cleanDefault > 0.0 && targetAmount > 0.0) {
                kotlin.math.ceil(targetAmount / cleanDefault).toInt()
                    .coerceIn(1, MAX_AUTO_SCHEDULE_ITEMS)
            } else {
                defaultCount.coerceIn(1, MAX_AUTO_SCHEDULE_ITEMS)
            }
            repeat(inferredCount) {
                dates.add(cursor)
                cursor = advanceContributionDate(cursor, frequency, anchorDayOfMonth)
            }
        }

        if (dates.isEmpty()) return emptyList()

        if (cleanIncrement > 0.0) {
            val baseAmount = if (cleanDefault > 0.0) round2(cleanDefault) else round2(cleanIncrement)
            return dates.mapIndexed { idx, dateMs ->
                PlannedContributionDraft(
                    scheduledDateMillis = dateMs,
                    plannedAmount = round2(baseAmount + idx * cleanIncrement),
                )
            }
        }

        val perInstallment = when {
            cleanDefault > 0.0 -> round2(cleanDefault)
            targetAmount > 0.0 -> round2(targetAmount / dates.size.toDouble())
            else -> 0.0
        }

        // If splitting an exact target evenly with no explicit per-contribution amount, adjust last item for rounding
        return dates.mapIndexed { idx, dateMs ->
            val amt = if (cleanDefault <= 0.0 && targetAmount > 0.0 && idx == dates.lastIndex) {
                val sumBefore = perInstallment * idx
                max(0.0, round2(targetAmount - sumBefore))
            } else {
                perInstallment
            }
            PlannedContributionDraft(
                scheduledDateMillis = dateMs,
                plannedAmount = amt,
            )
        }
    }

    fun buildSummary(
        goal: SavingsGoalEntity,
        account: AccountEntity?,
        contributions: List<GoalContributionEntity>,
        todayStartMillis: Long = DateMath.startOfDay(),
    ): SavingsGoalSummary {
        val sorted = contributions.sortedWith(
            compareBy<GoalContributionEntity> { it.scheduledDateMillis }.thenBy { it.id }
        )
        val paid = sorted.filter { it.isPaid }
        val pending = sorted.filter { !it.isPaid }

        val paidTotal = paid.sumOf { if (it.paidAmount > 0.0) it.paidAmount else it.plannedAmount }
        val pendingTotal = pending.sumOf { max(0.0, it.plannedAmount) }

        val scheduledTotal = paidTotal + pendingTotal
        val effectiveTarget = when {
            goal.targetAmount > 0.0 -> goal.targetAmount
            scheduledTotal > 0.0 -> scheduledTotal
            else -> 0.0
        }

        val remaining = max(0.0, effectiveTarget - paidTotal)
        val rawRatio = when {
            effectiveTarget > 0.0 -> (paidTotal / effectiveTarget).coerceIn(0.0, 1.0)
            sorted.isNotEmpty() -> (paid.size.toDouble() / sorted.size.toDouble()).coerceIn(0.0, 1.0)
            else -> 0.0
        }
        val progressPercent = (rawRatio * 100.0).roundToInt().coerceIn(0, 100)
        val nextPending = pending.firstOrNull()
        val overdueCount = if (goal.isClosed) {
            0
        } else {
            pending.count { DateMath.startOfDay(it.scheduledDateMillis) < todayStartMillis }
        }

        return SavingsGoalSummary(
            goal = goal,
            account = account,
            contributions = sorted,
            paidContributions = paid,
            pendingContributions = pending,
            paidTotal = paidTotal,
            pendingTotal = pendingTotal,
            effectiveTarget = effectiveTarget,
            remainingAmount = remaining,
            progressRatio = rawRatio,
            progressPercent = progressPercent,
            nextPendingContribution = nextPending,
            overdueCount = overdueCount,
        )
    }

    fun filterSummaries(
        summaries: List<SavingsGoalSummary>,
        filter: GoalFilterMode,
    ): List<SavingsGoalSummary> = when (filter) {
        GoalFilterMode.ALL -> summaries
        GoalFilterMode.OPEN -> summaries.filter { !it.goal.isClosed }
        GoalFilterMode.CLOSED -> summaries.filter { it.goal.isClosed }
    }

    private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}
