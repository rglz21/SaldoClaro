package com.example

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.util.DateMath
import com.example.util.MonthlyPdfReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class MonthlyPdfReportDataTest {

    @Test
    fun suggestedPdfFileName_formatsZeroPaddedMonth() {
        assertEquals("FinanR_Estado_2026_01.pdf", MonthlyPdfReportGenerator.suggestedPdfFileName(2026, Calendar.JANUARY))
        assertEquals("FinanR_Estado_2026_12.pdf", MonthlyPdfReportGenerator.suggestedPdfFileName(2026, Calendar.DECEMBER))
    }

    @Test
    fun buildMonthlyReportData_filtersOnlySelectedMonthAndAggregatesTotals() {
        val debit = AccountEntity(
            id = 1L,
            name = "Agrícola",
            type = AccountType.DEBIT.name,
            balance = 1200.0,
        )
        val credit = AccountEntity(
            id = 2L,
            name = "Visa Siman",
            type = AccountType.CREDIT.name,
            balance = 300.0,
            creditLimit = 1000.0,
        )
        val dec10 = DateMath.startOfMonth(2026, Calendar.DECEMBER) + 9L * 86_400_000L
        val dec15 = DateMath.startOfMonth(2026, Calendar.DECEMBER) + 14L * 86_400_000L
        val nov20 = DateMath.startOfMonth(2026, Calendar.NOVEMBER) + 19L * 86_400_000L

        val txs = listOf(
            TransactionEntity(
                id = 1L,
                title = "Salario",
                amount = 1000.0,
                type = TransactionType.INCOME.name,
                category = "Salario",
                accountId = 1L,
                dateMillis = dec10,
            ),
            TransactionEntity(
                id = 2L,
                title = "Super Selectos",
                amount = 150.0,
                type = TransactionType.EXPENSE.name,
                category = "Supermercado",
                accountId = 2L,
                dateMillis = dec15,
            ),
            TransactionEntity(
                id = 3L,
                title = "Café",
                amount = 50.0,
                type = TransactionType.EXPENSE.name,
                category = "Comida",
                accountId = 1L,
                dateMillis = dec15,
            ),
            // Previous month transaction must be excluded from December report
            TransactionEntity(
                id = 4L,
                title = "Gasto Noviembre",
                amount = 400.0,
                type = TransactionType.EXPENSE.name,
                category = "Compras",
                accountId = 1L,
                dateMillis = nov20,
            ),
        )

        val report = MonthlyPdfReportGenerator.buildMonthlyReportData(
            year = 2026,
            month = Calendar.DECEMBER,
            accounts = listOf(debit, credit),
            transactions = txs,
        )

        assertEquals(1000.0, report.monthIncome, 0.01)
        assertEquals(200.0, report.monthExpense, 0.01)
        assertEquals(800.0, report.netFlow, 0.01)
        assertEquals(0.80, report.savingsRate, 0.001)
        assertEquals(1200.0, report.liquidTotal, 0.01)
        assertEquals(300.0, report.creditDebtTotal, 0.01)
        assertEquals(900.0, report.netWorth, 0.01)
        assertEquals(3, report.transactionRows.size)
        assertEquals(2, report.categoryRows.size)
        assertEquals("Supermercado", report.categoryRows.first().categoryName)
        assertEquals(0.75, report.categoryRows.first().ratio, 0.001)
        assertTrue(report.monthTitle.contains("2026"))
    }
}
