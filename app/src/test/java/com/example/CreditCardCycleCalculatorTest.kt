package com.example

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.InstallmentPlanEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.util.CreditCardCycleCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CreditCardCycleCalculatorTest {

    private fun dateMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int = 12): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun billingCycleRange_matchesExactDatesBeforeAndAfterCutoff() {
        // cutoffDay = 10, today = Jan 25 -> 11 Ene – 10 Feb
        val jan25 = dateMillis(2026, Calendar.JANUARY, 25)
        val rangeAfterCutoff = CreditCardCycleCalculator.currentBillingCycle(cutoffDay = 10, nowMillis = jan25)
        assertEquals("11 Ene – 10 Feb", rangeAfterCutoff.labelEs)

        // cutoffDay = 10, today = Feb 5 -> still 11 Ene – 10 Feb
        val feb5 = dateMillis(2026, Calendar.FEBRUARY, 5)
        val rangeBeforeCutoff = CreditCardCycleCalculator.currentBillingCycle(cutoffDay = 10, nowMillis = feb5)
        assertEquals("11 Ene – 10 Feb", rangeBeforeCutoff.labelEs)

        // cutoffDay = 10, today = Feb 11 -> next cycle 11 Feb – 10 Mar
        val feb11 = dateMillis(2026, Calendar.FEBRUARY, 11)
        val rangeNextCycle = CreditCardCycleCalculator.currentBillingCycle(cutoffDay = 10, nowMillis = feb11)
        assertEquals("11 Feb – 10 Mar", rangeNextCycle.labelEs)

        // Short month clamping: cutoffDay = 31 on Feb 15, 2026 -> 1 Feb – 28 Feb
        val feb15 = dateMillis(2026, Calendar.FEBRUARY, 15)
        val rangeFeb31 = CreditCardCycleCalculator.currentBillingCycle(cutoffDay = 31, nowMillis = feb15)
        assertEquals("1 Feb – 28 Feb", rangeFeb31.labelEs)
    }

    @Test
    fun regularConsumptionAndPayments_updatePeriodDueAndAvailableCredit() {
        val now = dateMillis(2026, Calendar.JANUARY, 25)
        val backup = AccountEntity(
            id = 1L,
            name = "Ahorro Principal",
            type = AccountType.SAVINGS.name,
            balance = 850.0,
        )
        val card = AccountEntity(
            id = 2L,
            name = "Visa Gold",
            type = AccountType.CREDIT.name,
            balance = 500.0,
            creditLimit = 800.0,
            cutoffDay = 10,
            paymentDueDay = 25,
            linkedAccountId = backup.id,
        )
        val spend = TransactionEntity(
            id = 10L,
            title = "Supermercado",
            amount = 500.0,
            type = TransactionType.EXPENSE.name,
            category = "Comida",
            accountId = card.id,
            dateMillis = dateMillis(2026, Calendar.JANUARY, 15),
        )

        val beforePayment = CreditCardCycleCalculator.calculate(
            card = card,
            allAccounts = listOf(backup, card),
            transactions = listOf(spend),
            allInstallmentPlans = emptyList(),
            nowMillis = now,
        )

        assertEquals("11 Ene – 10 Feb", beforePayment.cycleRange.labelEs)
        assertEquals(500.0, beforePayment.cycleRegularExpenses, 0.001)
        assertEquals(500.0, beforePayment.periodAmountDue, 0.001)
        assertEquals(300.0, beforePayment.availableCredit, 0.001)
        assertTrue(beforePayment.hasSufficientLiquidity)
        assertNotNull(beforePayment.liquidityDifference)
        assertEquals(350.0, beforePayment.liquidityDifference!!, 0.001)

        // Register partial payment of $200 from backup to card
        val backupAfterPartial = backup.copy(balance = 650.0)
        val cardAfterPartial = card.copy(balance = 300.0)
        val partialPay = TransactionEntity(
            id = 11L,
            title = "Abono tarjeta",
            amount = 200.0,
            type = TransactionType.TRANSFER.name,
            category = "Pago de Tarjeta",
            accountId = backup.id,
            destinationAccountId = card.id,
            dateMillis = dateMillis(2026, Calendar.JANUARY, 20),
        )

        val afterPartial = CreditCardCycleCalculator.calculate(
            card = cardAfterPartial,
            allAccounts = listOf(backupAfterPartial, cardAfterPartial),
            transactions = listOf(spend, partialPay),
            allInstallmentPlans = emptyList(),
            nowMillis = now,
        )

        assertEquals(200.0, afterPartial.cyclePayments, 0.001)
        assertEquals(300.0, afterPartial.periodAmountDue, 0.001)
        assertEquals(500.0, afterPartial.availableCredit, 0.001)
        assertTrue(afterPartial.hasSufficientLiquidity)
        assertEquals(350.0, afterPartial.liquidityDifference!!, 0.001)

        // Register remaining payment of $300 -> $0 period due and $800 available credit restored
        val backupAfterFull = backup.copy(balance = 350.0)
        val cardAfterFull = card.copy(balance = 0.0)
        val fullPay = TransactionEntity(
            id = 12L,
            title = "Liquidación periodo",
            amount = 300.0,
            type = TransactionType.TRANSFER.name,
            category = "Pago de Tarjeta",
            accountId = backup.id,
            destinationAccountId = card.id,
            dateMillis = dateMillis(2026, Calendar.JANUARY, 24),
        )

        val afterFull = CreditCardCycleCalculator.calculate(
            card = cardAfterFull,
            allAccounts = listOf(backupAfterFull, cardAfterFull),
            transactions = listOf(spend, partialPay, fullPay),
            allInstallmentPlans = emptyList(),
            nowMillis = now,
        )

        assertEquals(500.0, afterFull.cyclePayments, 0.001)
        assertEquals(0.0, afterFull.periodAmountDue, 0.001)
        assertEquals(800.0, afterFull.availableCredit, 0.001)
        assertTrue(afterFull.hasSufficientLiquidity)
        assertEquals(350.0, afterFull.liquidityDifference!!, 0.001)
    }

    @Test
    fun msiRule_fullPurchaseReducesAvailableCredit_onlyMonthlyQuotaAddsToPeriodDue() {
        val now = dateMillis(2026, Calendar.JANUARY, 25)
        val backup = AccountEntity(
            id = 1L,
            name = "Cuenta Corriente",
            type = AccountType.DEBIT.name,
            balance = 200.0,
        )
        // Limit $800; $600 MSI (6 months = $100/mo) + $150 regular spend -> total card balance = $750
        val card = AccountEntity(
            id = 2L,
            name = "Mastercard",
            type = AccountType.CREDIT.name,
            balance = 750.0,
            creditLimit = 800.0,
            cutoffDay = 10,
            paymentDueDay = 25,
            linkedAccountId = backup.id,
        )
        val msiPlan = InstallmentPlanEntity(
            id = 100L,
            creditCardAccountId = card.id,
            description = "Laptop",
            totalAmount = 600.0,
            totalMonths = 6,
            paidMonths = 0,
            monthlyAmount = 100.0,
            startDateMillis = dateMillis(2026, Calendar.JANUARY, 12),
        )
        val msiPurchaseTx = TransactionEntity(
            id = 20L,
            title = "Laptop (6 MSI)",
            amount = 600.0,
            type = TransactionType.EXPENSE.name,
            category = "Compras",
            accountId = card.id,
            dateMillis = dateMillis(2026, Calendar.JANUARY, 12),
            installmentPlanId = msiPlan.id,
        )
        val regularSpendTx = TransactionEntity(
            id = 21L,
            title = "Gasolina",
            amount = 150.0,
            type = TransactionType.EXPENSE.name,
            category = "Transporte",
            accountId = card.id,
            dateMillis = dateMillis(2026, Calendar.JANUARY, 18),
        )

        val metrics = CreditCardCycleCalculator.calculate(
            card = card,
            allAccounts = listOf(backup, card),
            transactions = listOf(msiPurchaseTx, regularSpendTx),
            allInstallmentPlans = listOf(msiPlan),
            nowMillis = now,
        )

        // Full $600 MSI + $150 regular = $750 committed -> only $50 available credit
        assertEquals(50.0, metrics.availableCredit, 0.001)
        // Period due = $150 regular + $100 MSI quota = $250 (NOT $750!)
        assertEquals(150.0, metrics.cycleRegularExpenses, 0.001)
        assertEquals(100.0, metrics.cycleMsiInstallments, 0.001)
        assertEquals(250.0, metrics.periodAmountDue, 0.001)
        // Backup has $200 vs $250 required -> deficit of -$50 (Red)
        assertFalse(metrics.hasSufficientLiquidity)
        assertEquals(-50.0, metrics.liquidityDifference!!, 0.001)

        // Pay the $100 MSI monthly quota
        val msiPlanPaid1 = msiPlan.copy(paidMonths = 1)
        val cardAfterMsiPay = card.copy(balance = 650.0)
        val backupAfterMsiPay = backup.copy(balance = 100.0)
        val msiQuotaPayTx = TransactionEntity(
            id = 22L,
            title = "MSI 1/6: Laptop",
            amount = 100.0,
            type = TransactionType.TRANSFER.name,
            category = "Pago MSI",
            accountId = backup.id,
            destinationAccountId = card.id,
            dateMillis = dateMillis(2026, Calendar.JANUARY, 22),
            installmentPlanId = msiPlan.id,
        )

        val afterMsiPay = CreditCardCycleCalculator.calculate(
            card = cardAfterMsiPay,
            allAccounts = listOf(backupAfterMsiPay, cardAfterMsiPay),
            transactions = listOf(msiPurchaseTx, regularSpendTx, msiQuotaPayTx),
            allInstallmentPlans = listOf(msiPlanPaid1),
            nowMillis = now,
        )

        // Available credit restored by $100 -> $150; period due reduced by $100 -> $150
        assertEquals(150.0, afterMsiPay.availableCredit, 0.001)
        assertEquals(150.0, afterMsiPay.periodAmountDue, 0.001)
        assertEquals(100.0, afterMsiPay.cyclePayments, 0.001)
    }

    @Test
    fun unlinkedCreditCard_hasNullLiquidityMetrics() {
        val now = dateMillis(2026, Calendar.JANUARY, 25)
        val card = AccountEntity(
            id = 2L,
            name = "Amex",
            type = AccountType.CREDIT.name,
            balance = 200.0,
            creditLimit = 1000.0,
            cutoffDay = 15,
            linkedAccountId = null,
        )

        val metrics = CreditCardCycleCalculator.calculate(
            card = card,
            allAccounts = listOf(card),
            transactions = emptyList(),
            allInstallmentPlans = emptyList(),
            nowMillis = now,
        )

        assertNull(metrics.linkedBackupAccount)
        assertNull(metrics.liquidityDifference)
        assertEquals(200.0, metrics.periodAmountDue, 0.001)
        assertEquals(800.0, metrics.availableCredit, 0.001)
    }

    @Test
    fun periodHistory_returnsTenPeriodsWithBilledAndPaidTotals() {
        // Reference date: Dec 17, 2026 with cutoffDay = 15 -> current cycle: 16 Dic – 15 Ene (2026–2027)
        val now = dateMillis(2026, Calendar.DECEMBER, 17)
        val card = AccountEntity(
            id = 2L,
            name = "Visa",
            type = AccountType.CREDIT.name,
            balance = 250.0,
            creditLimit = 1000.0,
            cutoffDay = 15,
        )
        val msiPlan = InstallmentPlanEntity(
            id = 200L,
            creditCardAccountId = card.id,
            description = "TV 3 MSI",
            totalAmount = 300.0,
            totalMonths = 3,
            paidMonths = 1,
            monthlyAmount = 100.0,
            // Started Nov 20, 2026 -> falls in cycle 16 Nov – 15 Dic (offset 1), so quotas fall in Nov-Dic, Dic-Ene, Ene-Feb
            startDateMillis = dateMillis(2026, Calendar.NOVEMBER, 20),
        )
        val txs = listOf(
            // Current period (16 Dic – 15 Ene): $150 regular expense + $50 partial payment
            TransactionEntity(
                id = 1L,
                title = "Cena",
                amount = 150.0,
                type = TransactionType.EXPENSE.name,
                category = "Comida",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.DECEMBER, 16),
            ),
            TransactionEntity(
                id = 2L,
                title = "Abono",
                amount = 50.0,
                type = TransactionType.TRANSFER.name,
                category = "Pago",
                accountId = 1L,
                destinationAccountId = card.id,
                dateMillis = dateMillis(2026, Calendar.DECEMBER, 17),
            ),
            // Previous period (16 Nov – 15 Dic): $200 regular expense + $300 MSI purchase (excluded from regular, $100 quota added) + $300 full payment
            TransactionEntity(
                id = 3L,
                title = "Ropa",
                amount = 200.0,
                type = TransactionType.EXPENSE.name,
                category = "Compras",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.NOVEMBER, 25),
            ),
            TransactionEntity(
                id = 4L,
                title = "TV 3 MSI",
                amount = 300.0,
                type = TransactionType.EXPENSE.name,
                category = "Compras",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.NOVEMBER, 20),
                installmentPlanId = msiPlan.id,
            ),
            TransactionEntity(
                id = 5L,
                title = "Pago periodo Nov-Dic",
                amount = 300.0,
                type = TransactionType.TRANSFER.name,
                category = "Pago",
                accountId = 1L,
                destinationAccountId = card.id,
                dateMillis = dateMillis(2026, Calendar.DECEMBER, 5),
            ),
        )

        val history = CreditCardCycleCalculator.calculatePeriodHistory(
            card = card,
            transactions = txs,
            allInstallmentPlans = listOf(msiPlan),
            limit = 10,
            nowMillis = now,
        )

        assertEquals(10, history.size)

        // Period 0 (current): 16 Dic – 15 Ene -> $150 regular + $100 MSI = $250 billed, $50 paid
        assertTrue(history[0].isCurrentPeriod)
        assertEquals("16 Dic – 15 Ene", history[0].cycleRange.labelEs)
        assertEquals("2026–2027", history[0].cycleRange.yearLabel)
        assertEquals("5 Feb", history[0].paymentDueDateLabelEs)
        assertEquals(150.0, history[0].regularExpenses, 0.001)
        assertEquals(100.0, history[0].msiInstallments, 0.001)
        assertEquals(250.0, history[0].billedAmount, 0.001)
        assertEquals(50.0, history[0].paidAmount, 0.001)
        assertEquals(1, history[0].regularExpenseTransactions.size)
        assertEquals(1, history[0].msiCharges.size)
        assertEquals(1, history[0].paymentTransactions.size)

        // Period 1 (previous): 16 Nov – 15 Dic, due 5 Ene -> $200 regular + $100 MSI = $300 billed, $300 paid on 5 Dic -> fully paid
        assertFalse(history[1].isCurrentPeriod)
        assertEquals("16 Nov – 15 Dic", history[1].cycleRange.labelEs)
        assertEquals("5 Ene", history[1].paymentDueDateLabelEs)
        assertEquals(200.0, history[1].regularExpenses, 0.001)
        assertEquals(100.0, history[1].msiInstallments, 0.001)
        assertEquals(300.0, history[1].billedAmount, 0.001)
        assertEquals(300.0, history[1].paidAmount, 0.001)
        assertTrue(history[1].isFullyPaid)
        assertEquals(1, history[1].regularExpenseTransactions.size)
        assertEquals(1, history[1].msiCharges.size)
        assertEquals(1, history[1].paymentTransactions.size)

        // Period 2 (16 Oct – 15 Nov): before MSI started -> $0 billed, $0 paid
        assertEquals("16 Oct – 15 Nov", history[2].cycleRange.labelEs)
        assertEquals(0.0, history[2].billedAmount, 0.001)
        assertEquals(0.0, history[2].paidAmount, 0.001)
        assertFalse(history[2].hasActivity)
    }

    @Test
    fun periodHistory_usesPaymentDueDateDeadlineForPaidPartialAndUnpaidStatus() {
        // Cutoff = 24, Payment Due = 3 of next month (exact user example: 25 to 24, due on 3rd of next month)
        // Today = Dec 17, 2026:
        // - Period 0 (current): 25 Nov – 24 Dic (due 3 Ene)
        // - Period 1: 25 Oct – 24 Nov (due 3 Dic -> past due!)
        // - Period 2: 25 Sep – 24 Oct (due 3 Nov -> past due!)
        // - Period 3: 25 Ago – 24 Sep (due 3 Oct -> past due!)
        val now = dateMillis(2026, Calendar.DECEMBER, 17)
        val card = AccountEntity(
            id = 5L,
            name = "Visa 24/3",
            type = AccountType.CREDIT.name,
            balance = 200.0,
            creditLimit = 2000.0,
            cutoffDay = 24,
            paymentDueDay = 3,
        )

        val txs = listOf(
            // Period 1 (25 Oct – 24 Nov, due 3 Dic): $400 spent on Nov 10, PAID $400 ON DEC 3 (exact due date!)
            TransactionEntity(
                id = 101L,
                title = "Compra Nov",
                amount = 400.0,
                type = TransactionType.EXPENSE.name,
                category = "Compras",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.NOVEMBER, 10),
            ),
            TransactionEntity(
                id = 102L,
                title = "Pago a tiempo 3 Dic",
                amount = 400.0,
                type = TransactionType.TRANSFER.name,
                category = "Pago",
                accountId = 1L,
                destinationAccountId = card.id,
                dateMillis = dateMillis(2026, Calendar.DECEMBER, 3, hour = 20),
            ),
            // Period 2 (25 Sep – 24 Oct, due 3 Nov): $300 spent on Oct 5, PARTIAL payment $120 on Nov 1
            TransactionEntity(
                id = 103L,
                title = "Compra Oct",
                amount = 300.0,
                type = TransactionType.EXPENSE.name,
                category = "Comida",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.OCTOBER, 5),
            ),
            TransactionEntity(
                id = 104L,
                title = "Pago parcial 1 Nov",
                amount = 120.0,
                type = TransactionType.TRANSFER.name,
                category = "Pago",
                accountId = 1L,
                destinationAccountId = card.id,
                dateMillis = dateMillis(2026, Calendar.NOVEMBER, 1),
            ),
            // Period 3 (25 Ago – 24 Sep, due 3 Oct): $250 spent on Sep 12, NO payment before 3 Oct (unpaid!)
            TransactionEntity(
                id = 105L,
                title = "Compra Sep",
                amount = 250.0,
                type = TransactionType.EXPENSE.name,
                category = "Transporte",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.SEPTEMBER, 12),
            ),
            // Period 0 (25 Nov – 24 Dic, due 3 Ene): $90 spent on Dec 10, no payment yet
            TransactionEntity(
                id = 106L,
                title = "Compra Dic",
                amount = 90.0,
                type = TransactionType.EXPENSE.name,
                category = "Comida",
                accountId = card.id,
                dateMillis = dateMillis(2026, Calendar.DECEMBER, 10),
            ),
        )

        val history = CreditCardCycleCalculator.calculatePeriodHistory(
            card = card,
            transactions = txs,
            allInstallmentPlans = emptyList(),
            limit = 10,
            nowMillis = now,
        )

        // Period 0 (25 Nov – 24 Dic, due 3 Ene): must NOT absorb Dec 3 payment that paid Period 1!
        assertEquals("25 Nov – 24 Dic", history[0].cycleRange.labelEs)
        assertEquals("3 Ene", history[0].paymentDueDateLabelEs)
        assertEquals(90.0, history[0].billedAmount, 0.001)
        assertEquals(0.0, history[0].paidAmount, 0.001)
        assertEquals(listOf(106L), history[0].regularExpenseTransactions.map { it.id })
        assertTrue(history[0].paymentTransactions.isEmpty())

        // Period 1 (25 Oct – 24 Nov, due 3 Dic): paid on exact due date 3 Dic -> Pagado!
        assertEquals("25 Oct – 24 Nov", history[1].cycleRange.labelEs)
        assertEquals("3 Dic", history[1].paymentDueDateLabelEs)
        assertEquals(400.0, history[1].billedAmount, 0.001)
        assertEquals(400.0, history[1].paidAmount, 0.001)
        assertTrue(history[1].isFullyPaid)
        assertEquals(listOf(101L), history[1].regularExpenseTransactions.map { it.id })
        assertEquals(listOf(102L), history[1].paymentTransactions.map { it.id })

        // Period 2 (25 Sep – 24 Oct, due 3 Nov): paid $120 of $300 on Nov 1 -> Pago parcial!
        assertEquals("25 Sep – 24 Oct", history[2].cycleRange.labelEs)
        assertEquals("3 Nov", history[2].paymentDueDateLabelEs)
        assertEquals(300.0, history[2].billedAmount, 0.001)
        assertEquals(120.0, history[2].paidAmount, 0.001)
        assertTrue(history[2].isPartiallyPaid)
        assertEquals(listOf(103L), history[2].regularExpenseTransactions.map { it.id })
        assertEquals(listOf(104L), history[2].paymentTransactions.map { it.id })

        // Period 3 (25 Ago – 24 Sep, due 3 Oct): $0 paid by 3 Oct -> No pagado!
        assertEquals("25 Ago – 24 Sep", history[3].cycleRange.labelEs)
        assertEquals("3 Oct", history[3].paymentDueDateLabelEs)
        assertEquals(250.0, history[3].billedAmount, 0.001)
        assertEquals(0.0, history[3].paidAmount, 0.001)
        assertTrue(history[3].isUnpaid)
        assertTrue(history[3].isPastDueDate)
        assertEquals(listOf(105L), history[3].regularExpenseTransactions.map { it.id })
        assertTrue(history[3].paymentTransactions.isEmpty())
    }
}
