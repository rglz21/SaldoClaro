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
}
