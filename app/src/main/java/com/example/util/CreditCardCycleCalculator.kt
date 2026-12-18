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
    val yearLabel: String = "",
)

/**
 * Represents an MSI monthly installment charge falling within a specific billing period.
 */
data class CreditCardPeriodMsiCharge(
    val planId: Long,
    val description: String,
    val installmentNumber: Int,
    val totalMonths: Int,
    val amount: Double,
    val purchaseDateMillis: Long,
)

/**
 * Summary of a single billing cycle (current or historical) for a credit card,
 * including its exact payment due date, payment attribution up to that deadline,
 * and the list of transactions belonging to that period.
 */
data class CreditCardPeriodHistoryItem(
    val cycleRange: BillingCycleRange,
    val paymentDueDateMillis: Long,
    val paymentDueDateLabelEs: String,
    val isCurrentPeriod: Boolean,
    val isPastDueDate: Boolean,
    val regularExpenses: Double,
    val msiInstallments: Double,
    val billedAmount: Double,
    val paidAmount: Double,
    val regularExpenseTransactions: List<TransactionEntity> = emptyList(),
    val msiCharges: List<CreditCardPeriodMsiCharge> = emptyList(),
    val paymentTransactions: List<TransactionEntity> = emptyList(),
) {
    val movementCount: Int
        get() = regularExpenseTransactions.size + msiCharges.size + paymentTransactions.size

    val netPending: Double
        get() = max(0.0, billedAmount - paidAmount)

    val isFullyPaid: Boolean
        get() = billedAmount > 0.004 && paidAmount >= billedAmount - 0.004

    val isPartiallyPaid: Boolean
        get() = billedAmount > 0.004 && paidAmount > 0.004 && paidAmount < billedAmount - 0.004

    val isUnpaid: Boolean
        get() = billedAmount > 0.004 && paidAmount <= 0.004

    val hasActivity: Boolean
        get() = billedAmount > 0.004 || paidAmount > 0.004 || movementCount > 0
}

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
        val startYear = cycleStart.get(Calendar.YEAR)
        val endYear = cycleEnd.get(Calendar.YEAR)
        val yearLabel = if (startYear == endYear) "$endYear" else "$startYear–$endYear"
        return BillingCycleRange(
            startMillis = cycleStart.timeInMillis,
            endInclusiveMillis = cycleEnd.timeInMillis,
            endExclusiveMillis = cycleEndExclusive.timeInMillis,
            labelEs = "$startLabel – $endLabel",
            yearLabel = yearLabel,
        )
    }

    /**
     * Generates the billing history for the last [limit] billing cycles (default 10),
     * ordered from the current/most recent cycle backwards in time.
     *
     * Payment status rule:
     * - Each cycle [start, cutoff] has a payment deadline at the first occurrence of
     *   [card.paymentDueDay] strictly after the cycle's cutoff date (e.g., consumption
     *   25 Oct – 24 Nov with paymentDueDay = 3 has payment deadline 3 Dic).
     * - Payments made on or before that payment deadline count toward paying that period
     *   (marked Pagado, Pago parcial, or No pagado / Por pagar).
     * - Payments made strictly after the payment deadline do not retroactively mark the
     *   past period as paid on time; they are attributed to the following period window.
     */
    fun calculatePeriodHistory(
        card: AccountEntity,
        transactions: List<TransactionEntity>,
        allInstallmentPlans: List<InstallmentPlanEntity>,
        limit: Int = 10,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<CreditCardPeriodHistoryItem> {
        val safeLimit = limit.coerceIn(1, 24)
        val clampedCutoff = card.cutoffDay.coerceIn(1, 31)
        val clampedDueDay = card.paymentDueDay.coerceIn(1, 31)
        val todayStartMillis = calendarStartOfDay(nowMillis).timeInMillis

        val currentCycle = currentBillingCycle(clampedCutoff, nowMillis)
        val currentEndCal = calendarStartOfDay(currentCycle.endInclusiveMillis)
        val anchorEndYear = currentEndCal.get(Calendar.YEAR)
        val anchorEndMonth = currentEndCal.get(Calendar.MONTH)

        val cardPlans = allInstallmentPlans.filter { it.creditCardAccountId == card.id }
        val planStartYearMonths = cardPlans.associate { plan ->
            val startCycle = currentBillingCycle(clampedCutoff, plan.startDateMillis)
            val startEndCal = calendarStartOfDay(startCycle.endInclusiveMillis)
            plan.id to (startEndCal.get(Calendar.YEAR) * 12 + startEndCal.get(Calendar.MONTH))
        }

        // Pre-build cycle windows (index 0 = current/most recent, index safeLimit-1 = oldest)
        data class CycleBucket(
            val offset: Int,
            val range: BillingCycleRange,
            val paymentDueDateMillis: Long,
            val paymentDueDateExclusiveMillis: Long,
            val paymentDueDateLabelEs: String,
            val prevPaymentDueDateExclusiveMillis: Long,
            val regularExpenseTxs: List<TransactionEntity>,
            val regularExpenses: Double,
            val msiCharges: List<CreditCardPeriodMsiCharge>,
            val msiInstallments: Double,
            val billedAmount: Double,
            val paymentTxs: MutableList<TransactionEntity> = mutableListOf(),
            var paidAmount: Double = 0.0,
        )

        val buckets = (0 until safeLimit).map { offset ->
            val cycleEnd = calendarForMonthDayOffset(anchorEndYear, anchorEndMonth, -offset, clampedCutoff)
            val previousCutoff = calendarForMonthDayOffset(anchorEndYear, anchorEndMonth, -offset - 1, clampedCutoff)
            val cycleStart = (previousCutoff.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, 1)
            }
            val cycleEndExclusive = (cycleEnd.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, 1)
            }

            val paymentDueCal = paymentDueDateAfterCutoff(cycleEnd, clampedDueDay)
            val paymentDueExclusiveCal = (paymentDueCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, 1)
            }
            val prevPaymentDueCal = paymentDueDateAfterCutoff(previousCutoff, clampedDueDay)
            val prevPaymentDueExclusiveCal = (prevPaymentDueCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, 1)
            }

            val startYear = cycleStart.get(Calendar.YEAR)
            val endYear = cycleEnd.get(Calendar.YEAR)
            val range = BillingCycleRange(
                startMillis = cycleStart.timeInMillis,
                endInclusiveMillis = cycleEnd.timeInMillis,
                endExclusiveMillis = cycleEndExclusive.timeInMillis,
                labelEs = "${formatDayShortMonth(cycleStart)} – ${formatDayShortMonth(cycleEnd)}",
                yearLabel = if (startYear == endYear) "$endYear" else "$startYear–$endYear",
            )

            val regularExpenseTxs = transactions
                .filter { tx ->
                    tx.accountId == card.id &&
                        tx.transactionType == TransactionType.EXPENSE &&
                        tx.installmentPlanId == null &&
                        tx.dateMillis >= range.startMillis &&
                        tx.dateMillis < range.endExclusiveMillis
                }
                .sortedByDescending { it.dateMillis }
            val regularExpenses = regularExpenseTxs.sumOf { it.amount }

            val periodEndYearMonth = cycleEnd.get(Calendar.YEAR) * 12 + cycleEnd.get(Calendar.MONTH)
            val msiCharges = mutableListOf<CreditCardPeriodMsiCharge>()
            cardPlans.forEach { plan ->
                val planStartYm = planStartYearMonths[plan.id] ?: return@forEach
                val monthIndex = periodEndYearMonth - planStartYm
                if (monthIndex in 0 until plan.totalMonths) {
                    val quota = if (monthIndex == plan.totalMonths - 1) {
                        max(0.0, plan.totalAmount - plan.monthlyAmount * (plan.totalMonths - 1))
                    } else {
                        plan.monthlyAmount
                    }
                    if (quota > 0.004) {
                        msiCharges.add(
                            CreditCardPeriodMsiCharge(
                                planId = plan.id,
                                description = plan.description,
                                installmentNumber = monthIndex + 1,
                                totalMonths = plan.totalMonths,
                                amount = quota,
                                purchaseDateMillis = plan.startDateMillis,
                            )
                        )
                    }
                }
            }
            val msiInstallments = msiCharges.sumOf { it.amount }

            CycleBucket(
                offset = offset,
                range = range,
                paymentDueDateMillis = paymentDueCal.timeInMillis,
                paymentDueDateExclusiveMillis = paymentDueExclusiveCal.timeInMillis,
                paymentDueDateLabelEs = formatDayShortMonth(paymentDueCal),
                prevPaymentDueDateExclusiveMillis = prevPaymentDueExclusiveCal.timeInMillis,
                regularExpenseTxs = regularExpenseTxs,
                regularExpenses = regularExpenses,
                msiCharges = msiCharges,
                msiInstallments = msiInstallments,
                billedAmount = regularExpenses + msiInstallments,
            )
        }

        // Collect all payments/refunds credited to this card ordered chronologically (oldest -> newest)
        val allCardPayments = transactions
            .filter { tx ->
                (tx.transactionType == TransactionType.TRANSFER && tx.destinationAccountId == card.id) ||
                    (tx.transactionType == TransactionType.INCOME && tx.accountId == card.id)
            }
            .sortedBy { it.dateMillis }

        // Attribute each payment to its corresponding billing period using the payment due deadline,
        // walking oldest -> newest so each payment is counted once and never double-counted.
        val consumedPaymentIndices = mutableSetOf<Int>()
        for (i in buckets.lastIndex downTo 0) {
            val bucket = buckets[i]
            val nextBucket = if (i > 0) buckets[i - 1] else null
            val windowStart = min(bucket.range.startMillis, bucket.prevPaymentDueDateExclusiveMillis)
            val windowEndExclusive = bucket.paymentDueDateExclusiveMillis

            allCardPayments.forEachIndexed { idx, payment ->
                if (idx in consumedPaymentIndices) return@forEachIndexed
                if (payment.dateMillis < windowStart || payment.dateMillis >= windowEndExclusive) {
                    return@forEachIndexed
                }

                // If payment falls inside the overlap days where the next cycle already started
                // (after this cycle's cutoff, on/before this cycle's due date), and this cycle
                // either has nothing billed or is already fully paid while the next cycle has charges,
                // defer the payment so the next cycle receives it as an early payment.
                val inNextCycleOverlap = nextBucket != null && payment.dateMillis >= nextBucket.range.startMillis
                val thisCycleAlreadyCovered = bucket.billedAmount <= 0.004 ||
                    bucket.paidAmount >= bucket.billedAmount - 0.004
                if (inNextCycleOverlap && thisCycleAlreadyCovered && nextBucket != null && nextBucket.billedAmount > 0.004) {
                    return@forEachIndexed
                }

                bucket.paymentTxs.add(payment)
                bucket.paidAmount += payment.amount
                consumedPaymentIndices.add(idx)
            }
        }

        return buckets.map { bucket ->
            CreditCardPeriodHistoryItem(
                cycleRange = bucket.range,
                paymentDueDateMillis = bucket.paymentDueDateMillis,
                paymentDueDateLabelEs = bucket.paymentDueDateLabelEs,
                isCurrentPeriod = bucket.offset == 0,
                isPastDueDate = todayStartMillis > bucket.paymentDueDateMillis,
                regularExpenses = bucket.regularExpenses,
                msiInstallments = bucket.msiInstallments,
                billedAmount = bucket.billedAmount,
                paidAmount = bucket.paidAmount,
                regularExpenseTransactions = bucket.regularExpenseTxs,
                msiCharges = bucket.msiCharges,
                paymentTransactions = bucket.paymentTxs.sortedByDescending { it.dateMillis },
            )
        }
    }

    /**
     * Returns the first occurrence of [paymentDueDay] strictly after [cutoffDateCal].
     * Example: cutoff = 24 Nov, paymentDueDay = 3  -> 3 Dic.
     * Example: cutoff = 10 Feb, paymentDueDay = 25 -> 25 Feb.
     */
    private fun paymentDueDateAfterCutoff(cutoffDateCal: Calendar, paymentDueDay: Int): Calendar {
        val year = cutoffDateCal.get(Calendar.YEAR)
        val month = cutoffDateCal.get(Calendar.MONTH)
        val sameMonthCandidate = calendarForMonthDay(year, month, paymentDueDay)
        return if (sameMonthCandidate.timeInMillis > cutoffDateCal.timeInMillis) {
            sameMonthCandidate
        } else {
            calendarForMonthDayOffset(year, month, +1, paymentDueDay)
        }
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
