package com.example.util

import com.example.data.model.AccountEntity
import com.example.data.model.InstallmentPlanEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

/**
 * Represents an exact credit card billing cycle [startMillis, endInclusiveMillis]
 * (and exclusive upper bound [endExclusiveMillis] for half-open range queries).
 */
data class BillingCycleRange(
    val startMillis: Long,
    val endInclusiveMillis: Long,
    val endExclusiveMillis: Long,
    val labelEs: String,
)

/**
 * Full real-time metrics for a credit card's active billing cycle, available credit,
 * MSI quota contribution, and linked backup account liquidity coverage.
 */
data class CreditCardCycleMetrics(
    val cycleRange: BillingCycleRange,
    val totalDebt: Double,
    val availableCredit: Double,
    val utilizationRatio: Double,
    val cycleRegularExpenses: Double,
    val cycleMsiInstallments: Double,
    val previousRevolvingBalance: Double,
    val cyclePayments: Double,
    val periodAmountDue: Double,
    val revolvingBalance: Double,
    val totalMsiRemaining: Double,
    val monthlyMsiAmount: Double,
    val linkedBackupAccount: AccountEntity?,
    /**
     * Real-time liquidity difference: linkedAccount.balance - periodAmountDue.
     * >= 0 means sufficient liquidity (surplus after paying); < 0 means deficit (shortfall).
     * Null when no backup account is linked.
     */
    val liquidityDifference: Double?,
) {
    val hasSufficientLiquidity: Boolean
        get() = (liquidityDifference ?: 0.0) >= -0.004
}

object CreditCardCycleCalculator {
    private const val DAY_MILLIS = 86_400_000L

    /**
     * Computes the active billing cycle range for [cutoffDay] (1..31) around [nowMillis].
     * Example: cutoffDay = 10 and today = Jan 25 -> 11 Ene – 10 Feb.
     * Example: cutoffDay = 10 and today = Feb 5  -> 11 Ene – 10 Feb.
     * Example: cutoffDay = 10 and today = Feb 11 -> 11 Feb – 10 Mar.
     */
    fun currentBillingCycle(
        cutoffDay: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): BillingCycleRange {
        val clampedDay = cutoffDay.coerceIn(1, 31)
        val today = calendarStartOfDay(nowMillis)
        val year = today.get(Calendar.YEAR)
        val month = today.get(Calendar.MONTH)

        val cutoffThisMonth = calendarForMonthDay(year, month, clampedDay)

        val cycleEnd: Calendar
        val previousCutoff: Calendar
        if (today.timeInMillis <= cutoffThisMonth.timeInMillis) {
            cycleEnd = cutoffThisMonth
            previousCutoff = calendarForMonthDayOffset(year, month, -1, clampedDay)
        } else {
            previousCutoff = cutoffThisMonth
            cycleEnd = calendarForMonthDayOffset(year, month, +1, clampedDay)
        }

        val cycleStart = (previousCutoff.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val cycleEndExclusive = (cycleEnd.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
        }

        val startLabel = formatDayShortMonth(cycleStart)
        val endLabel = formatDayShortMonth(cycleEnd)
        return BillingCycleRange(
            startMillis = cycleStart.timeInMillis,
            endInclusiveMillis = cycleEnd.timeInMillis,
            endExclusiveMillis = cycleEndExclusive.timeInMillis,
            labelEs = "$startLabel – $endLabel",
        )
    }

    /**
     * Computes billing-cycle consumption, MSI quota contribution, available credit,
     * and linked backup account liquidity coverage for a single credit card.
     *
     * Rules:
     * - Available credit = max(0, creditLimit - totalDebt). Because MSI purchases add their full
     *   purchase amount to card.balance, the total MSI amount reduces available credit immediately.
     * - Period payment due includes non-MSI expenses in the cycle + unpaid monthly MSI quotas
     *   (NOT the full MSI purchase amount) + any prior unpaid revolving balance - cycle payments.
     * - Payments to the card (transfers where destinationAccountId == card.id) reduce both
     *   card.balance (restoring available credit) and the current period's amount due.
     */
    fun calculate(
        card: AccountEntity,
        allAccounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        allInstallmentPlans: List<InstallmentPlanEntity>,
        nowMillis: Long = System.currentTimeMillis(),
    ): CreditCardCycleMetrics {
        val cycle = currentBillingCycle(card.cutoffDay, nowMillis)
        val totalDebt = max(0.0, card.balance)
        val availableCredit = max(0.0, card.creditLimit - totalDebt)
        val utilizationRatio = if (card.creditLimit > 0.0) {
            (totalDebt / card.creditLimit).coerceIn(0.0, 1.5)
        } else 0.0

        val cardPlansAll = allInstallmentPlans.filter { it.creditCardAccountId == card.id }
        val activePlans = cardPlansAll.filter { !it.isCompleted }
        val monthlyMsiAmount = activePlans.sumOf { min(it.monthlyAmount, it.remainingAmount) }
        val totalMsiRemaining = activePlans.sumOf { it.remainingAmount }
        val revolvingBalance = max(0.0, totalDebt - totalMsiRemaining)

        val cycleTxs = transactions.filter { tx ->
            tx.dateMillis >= cycle.startMillis && tx.dateMillis < cycle.endExclusiveMillis
        }

        // Regular (non-MSI) card purchases made during the current billing cycle
        val cycleRegularExpenses = cycleTxs
            .filter { tx ->
                tx.accountId == card.id &&
                    tx.transactionType == TransactionType.EXPENSE &&
                    tx.installmentPlanId == null
            }
            .sumOf { it.amount }

        // Payments made to this card during the current billing cycle
        val cycleMsiPaymentByPlanId = mutableMapOf<Long, Double>()
        var cycleMsiPaymentsTotal = 0.0
        var cycleGeneralPaymentsTotal = 0.0

        cycleTxs.forEach { tx ->
            val isPaymentToCard =
                (tx.transactionType == TransactionType.TRANSFER && tx.destinationAccountId == card.id) ||
                    (tx.transactionType == TransactionType.INCOME && tx.accountId == card.id)
            if (isPaymentToCard) {
                val pid = tx.installmentPlanId
                if (pid != null) {
                    cycleMsiPaymentsTotal += tx.amount
                    cycleMsiPaymentByPlanId[pid] = (cycleMsiPaymentByPlanId[pid] ?: 0.0) + tx.amount
                } else {
                    cycleGeneralPaymentsTotal += tx.amount
                }
            }
        }
        val cyclePaymentsTotal = cycleGeneralPaymentsTotal + cycleMsiPaymentsTotal

        // MSI monthly quotas attributable to this billing cycle
        var cycleMsiGross = 0.0
        var cycleMsiUnpaid = 0.0
        val processedPlanIds = mutableSetOf<Long>()

        activePlans
            .filter { it.startDateMillis < cycle.endExclusiveMillis }
            .forEach { plan ->
                processedPlanIds.add(plan.id)
                val paidThisCycle = cycleMsiPaymentByPlanId[plan.id] ?: 0.0
                val quotaBeforeCyclePay = min(plan.monthlyAmount, plan.remainingAmount + paidThisCycle)
                cycleMsiGross += quotaBeforeCyclePay
                cycleMsiUnpaid += max(0.0, quotaBeforeCyclePay - paidThisCycle)
            }

        // Include MSI plans that were fully paid off during this exact billing cycle in the gross breakdown
        cycleMsiPaymentByPlanId.forEach { (planId, paidAmount) ->
            if (planId !in processedPlanIds) {
                cycleMsiGross += paidAmount
            }
        }

        // If the user paid via a general transfer (instead of "Pagar mes") beyond regular/prior balance,
        // apply that excess payment against this cycle's unpaid MSI quotas.
        val excessGeneralOverRegular = max(0.0, cycleGeneralPaymentsTotal - cycleRegularExpenses)
        val msiCoveredByBalanceReduction = max(0.0, totalMsiRemaining - totalDebt)
        val generalPaymentAppliedToMsi = min(excessGeneralOverRegular, msiCoveredByBalanceReduction)
        val netUnpaidMsiThisCycle = max(0.0, cycleMsiUnpaid - generalPaymentAppliedToMsi)

        val periodAmountDue = min(
            totalDebt,
            max(0.0, revolvingBalance + netUnpaidMsiThisCycle),
        )

        val previousRevolvingBalance = max(
            0.0,
            revolvingBalance + cycleGeneralPaymentsTotal - cycleRegularExpenses - generalPaymentAppliedToMsi,
        )

        val linkedBackup = card.linkedAccountId?.let { linkedId ->
            allAccounts.firstOrNull { it.id == linkedId && it.accountType.isLiquidAsset }
        }
        val liquidityDifference = linkedBackup?.let { it.balance - periodAmountDue }

        return CreditCardCycleMetrics(
            cycleRange = cycle,
            totalDebt = totalDebt,
            availableCredit = availableCredit,
            utilizationRatio = utilizationRatio,
            cycleRegularExpenses = cycleRegularExpenses,
            cycleMsiInstallments = cycleMsiGross,
            previousRevolvingBalance = previousRevolvingBalance,
            cyclePayments = cyclePaymentsTotal,
            periodAmountDue = periodAmountDue,
            revolvingBalance = revolvingBalance,
            totalMsiRemaining = totalMsiRemaining,
            monthlyMsiAmount = monthlyMsiAmount,
            linkedBackupAccount = linkedBackup,
            liquidityDifference = liquidityDifference,
        )
    }

    private fun calendarStartOfDay(millis: Long): Calendar {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun calendarForMonthDay(year: Int, monthZeroBased: Int, desiredDay: Int): Calendar {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            set(Calendar.DAY_OF_MONTH, desiredDay.coerceIn(1, maxDay))
        }
    }

    private fun calendarForMonthDayOffset(
        year: Int,
        monthZeroBased: Int,
        monthDelta: Int,
        desiredDay: Int,
    ): Calendar {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, monthDelta)
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            set(Calendar.DAY_OF_MONTH, desiredDay.coerceIn(1, maxDay))
        }
    }

    private fun formatDayShortMonth(cal: Calendar): String {
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = FinanceFormatters.shortMonth(cal.get(Calendar.MONTH))
        return "$day $month"
    }
}
