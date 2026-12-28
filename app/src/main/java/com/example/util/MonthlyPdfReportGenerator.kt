package com.example.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.ui.viewmodel.CreditCardSummary
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max

data class PdfAccountRow(
    val name: String,
    val typeLabel: String,
    val balance: Double,
    val isLiability: Boolean,
    val detailNote: String,
)

data class PdfCategoryRow(
    val categoryName: String,
    val amount: Double,
    val ratio: Double,
    val count: Int,
)

data class PdfGoalRow(
    val name: String,
    val accountName: String,
    val savedAmount: Double,
    val targetAmount: Double,
    val progressRatio: Double,
    val isClosed: Boolean,
)

data class PdfTransactionRow(
    val dateLabel: String,
    val title: String,
    val accountLabel: String,
    val categoryLabel: String,
    val amount: Double,
    val type: TransactionType,
)

data class MonthlyPdfReportData(
    val year: Int,
    val month: Int, // Calendar.JANUARY .. Calendar.DECEMBER (0..11)
    val monthTitle: String,
    val generatedAtMillis: Long,
    val monthIncome: Double,
    val monthExpense: Double,
    val netFlow: Double,
    val savingsRate: Double,
    val liquidTotal: Double,
    val creditDebtTotal: Double,
    val bankLoansTotal: Double,
    val lentLoansTotal: Double,
    val netWorth: Double,
    val accountRows: List<PdfAccountRow>,
    val goalRows: List<PdfGoalRow>,
    val categoryRows: List<PdfCategoryRow>,
    val transactionRows: List<PdfTransactionRow>,
)

/**
 * Generates clean, multi-page, print-ready Monthly Financial Statement PDFs completely offline
 * using Android's native [PdfDocument] API.
 */
object MonthlyPdfReportGenerator {

    private val spanishLocale = Locale("es", "MX")

    fun suggestedPdfFileName(year: Int, month: Int): String {
        val monthNumber = (month + 1).coerceIn(1, 12)
        return String.format(Locale.US, "FinanR_Estado_%04d_%02d.pdf", year, monthNumber)
    }

    fun formatMonthTitle(year: Int, month: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month.coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val raw = SimpleDateFormat("MMMM yyyy", spanishLocale).format(cal.time)
        return raw.replaceFirstChar { it.titlecase(spanishLocale) }
    }

    fun buildMonthlyReportData(
        year: Int,
        month: Int,
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        creditCardSummaries: List<CreditCardSummary> = emptyList(),
        goalSummaries: List<SavingsGoalSummary> = emptyList(),
        generatedAtMillis: Long = System.currentTimeMillis(),
    ): MonthlyPdfReportData {
        val monthStart = DateMath.startOfMonth(year, month)
        val monthEnd = DateMath.endOfMonthExclusive(year, month)

        val accountMap = accounts.associateBy { it.id }
        val cardSummaryMap = creditCardSummaries.associateBy { it.card.id }

        val monthTxs = transactions
            .filter { it.dateMillis in monthStart until monthEnd }
            .sortedWith(compareByDescending<TransactionEntity> { it.dateMillis }.thenByDescending { it.id })

        val monthIncome = monthTxs
            .filter { tx ->
                tx.transactionType == TransactionType.INCOME ||
                    (tx.transactionType == TransactionType.TRANSFER &&
                        accountMap[tx.accountId]?.accountType == AccountType.LENT_LOAN &&
                        accountMap[tx.destinationAccountId]?.accountType?.isLiquidAsset == true)
            }
            .sumOf { it.amount }

        val monthExpense = monthTxs
            .filter { it.transactionType == TransactionType.EXPENSE }
            .sumOf { it.amount }

        val netFlow = monthIncome - monthExpense
        val savingsRate = if (monthIncome > 0.004) netFlow / monthIncome else 0.0

        val liquidTotal = accounts
            .filter { it.accountType.isLiquidAsset }
            .sumOf { it.balance }
        val creditDebtTotal = accounts
            .filter { it.accountType == AccountType.CREDIT }
            .sumOf { max(0.0, it.balance) }
        val bankLoansTotal = accounts
            .filter { it.accountType == AccountType.BANK_LOAN }
            .sumOf { max(0.0, it.balance) }
        val lentLoansTotal = accounts
            .filter { it.accountType == AccountType.LENT_LOAN }
            .sumOf { max(0.0, it.balance) }
        val netWorth = liquidTotal + lentLoansTotal - creditDebtTotal - bankLoansTotal

        val accountRows = accounts.map { acc ->
            val type = acc.accountType
            val detail = when (type) {
                AccountType.CREDIT -> {
                    val summary = cardSummaryMap[acc.id]
                    val avail = summary?.availableCredit ?: max(0.0, acc.creditLimit - max(0.0, acc.balance))
                    val due = summary?.periodAmountDue ?: 0.0
                    if (due > 0.004) {
                        "Disp. ${FinanceFormatters.currency(avail)} · Pago periodo ${FinanceFormatters.currency(due)}"
                    } else {
                        "Disponible ${FinanceFormatters.currency(avail)}"
                    }
                }
                AccountType.BANK_LOAN -> {
                    if (acc.monthlyInstallment > 0.0) {
                        "Cuota ${FinanceFormatters.currency(acc.monthlyInstallment)}/mes"
                    } else {
                        acc.institution.ifBlank { "Préstamo activo" }
                    }
                }
                AccountType.LENT_LOAN -> {
                    acc.counterpartyName.ifBlank { "Por cobrar" }
                }
                else -> acc.institution.ifBlank { type.labelEs }
            }
            PdfAccountRow(
                name = acc.name,
                typeLabel = type.shortLabelEs,
                balance = acc.balance,
                isLiability = type.isLiability,
                detailNote = detail,
            )
        }

        val goalRows = goalSummaries.map { gs ->
            PdfGoalRow(
                name = gs.goal.name,
                accountName = gs.account?.name ?: "Cuenta",
                savedAmount = gs.paidTotal,
                targetAmount = gs.effectiveTarget,
                progressRatio = gs.progressRatio,
                isClosed = gs.goal.isClosed,
            )
        }

        val categoryRows = monthTxs
            .filter { it.transactionType == TransactionType.EXPENSE }
            .groupBy { it.categoryLabel }
            .map { (catName, list) ->
                val sum = list.sumOf { it.amount }
                PdfCategoryRow(
                    categoryName = catName,
                    amount = sum,
                    ratio = if (monthExpense > 0.004) sum / monthExpense else 0.0,
                    count = list.size,
                )
            }
            .sortedByDescending { it.amount }

        val txDateFmt = SimpleDateFormat("dd MMM", spanishLocale)
        val transactionRows = monthTxs.map { tx ->
            val srcName = accountMap[tx.accountId]?.name ?: "Cuenta"
            val dstName = tx.destinationAccountId?.let { accountMap[it]?.name }
            val accLabel = if (tx.transactionType == TransactionType.TRANSFER && dstName != null) {
                "$srcName → $dstName"
            } else {
                srcName
            }
            PdfTransactionRow(
                dateLabel = txDateFmt.format(Date(tx.dateMillis)),
                title = tx.title.ifBlank { tx.categoryLabel },
                accountLabel = accLabel,
                categoryLabel = if (tx.transactionType == TransactionType.TRANSFER) "Transferencia" else tx.categoryLabel,
                amount = tx.amount,
                type = tx.transactionType,
            )
        }

        return MonthlyPdfReportData(
            year = year,
            month = month,
            monthTitle = formatMonthTitle(year, month),
            generatedAtMillis = generatedAtMillis,
            monthIncome = monthIncome,
            monthExpense = monthExpense,
            netFlow = netFlow,
            savingsRate = savingsRate,
            liquidTotal = liquidTotal,
            creditDebtTotal = creditDebtTotal,
            bankLoansTotal = bankLoansTotal,
            lentLoansTotal = lentLoansTotal,
            netWorth = netWorth,
            accountRows = accountRows,
            goalRows = goalRows,
            categoryRows = categoryRows,
            transactionRows = transactionRows,
        )
    }

    fun writeMonthlyReportToCacheFile(
        context: Context,
        data: MonthlyPdfReportData,
    ): File {
        val dir = File(context.cacheDir, "pdf_reports").apply { mkdirs() }
        // Prune older cached PDFs to keep cache tidy
        val cutoff = System.currentTimeMillis() - 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
        val outFile = File(dir, suggestedPdfFileName(data.year, data.month))
        FileOutputStream(outFile).use { stream ->
            writeMonthlyReportPdf(stream, data)
        }
        return outFile
    }

    fun writeMonthlyReportPdf(
        outputStream: OutputStream,
        data: MonthlyPdfReportData,
    ) {
        val pageWidth = 612 // 8.5 in at 72 dpi (US Letter)
        val pageHeight = 792 // 11 in at 72 dpi
        val margin = 36f
        val contentWidth = pageWidth - margin * 2f
        val bottomLimit = pageHeight - 48f

        val inkDark = Color.parseColor("#111318")
        val inkMuted = Color.parseColor("#5B616E")
        val borderColor = Color.parseColor("#D9DCE3")
        val cardFill = Color.parseColor("#F6F7F9")
        val headerBg = Color.parseColor("#111318")
        val greenInk = Color.parseColor("#15803D")
        val redInk = Color.parseColor("#B91C1C")
        val blueInk = Color.parseColor("#1D4ED8")
        val zebraFill = Color.parseColor("#F9FAFB")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 13.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = borderColor
        }

        val document = PdfDocument()
        var pageNumber = 0
        lateinit var currentPage: PdfDocument.Page
        lateinit var canvas: Canvas
        var y = 0f

        fun drawFooter(c: Canvas, pageIdx: Int) {
            val lineY = pageHeight - 34f
            c.drawLine(margin, lineY, pageWidth - margin, lineY, strokePaint)
            val footerLeft = "FinanR · Estado Financiero Mensual (${data.monthTitle})"
            val footerRight = "Página $pageIdx"
            c.drawText(footerLeft, margin, pageHeight - 20f, mutedPaint)
            val rightW = mutedPaint.measureText(footerRight)
            c.drawText(footerRight, pageWidth - margin - rightW, pageHeight - 20f, mutedPaint)
        }

        fun startNewPage(isFirst: Boolean = false) {
            if (pageNumber > 0) {
                drawFooter(canvas, pageNumber)
                document.finishPage(currentPage)
            }
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            currentPage = document.startPage(pageInfo)
            canvas = currentPage.canvas
            canvas.drawColor(Color.WHITE)

            if (isFirst) {
                // Sleek dark header banner matching FinanR brand
                val bannerRect = RectF(margin, margin, pageWidth - margin, margin + 62f)
                fillPaint.color = headerBg
                canvas.drawRoundRect(bannerRect, 10f, 10f, fillPaint)

                canvas.drawText("FinanR", margin + 16f, margin + 25f, titlePaint)
                canvas.drawText(
                    "Estado Financiero Mensual · ${data.monthTitle}",
                    margin + 16f,
                    margin + 44f,
                    subtitlePaint,
                )

                val genDateStr = "Emitido: ${FinanceFormatters.fullDate(data.generatedAtMillis)}"
                val genW = subtitlePaint.measureText(genDateStr)
                canvas.drawText(genDateStr, pageWidth - margin - 16f - genW, margin + 25f, subtitlePaint)

                val txCountStr = "${data.transactionRows.size} movimientos en el mes"
                val countW = subtitlePaint.measureText(txCountStr)
                canvas.drawText(txCountStr, pageWidth - margin - 16f - countW, margin + 44f, subtitlePaint)

                y = margin + 78f
            } else {
                canvas.drawText(
                    "FinanR · ${data.monthTitle} (continuación)",
                    margin,
                    margin + 12f,
                    mutedPaint,
                )
                canvas.drawLine(margin, margin + 18f, pageWidth - margin, margin + 18f, strokePaint)
                y = margin + 32f
            }
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > bottomLimit) {
                startNewPage(isFirst = false)
            }
        }

        fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
            if (paint.measureText(text) <= maxWidth) return text
            val ellipsis = "…"
            var end = text.length
            while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
                end--
            }
            return text.substring(0, end) + ellipsis
        }

        fun drawRightText(text: String, rightX: Float, baselineY: Float, paint: Paint) {
            val w = paint.measureText(text)
            canvas.drawText(text, rightX - w, baselineY, paint)
        }

        fun drawSectionTitle(label: String) {
            ensureSpace(28f)
            canvas.drawText(label, margin, y + 12f, sectionPaint)
            canvas.drawLine(margin, y + 17f, pageWidth - margin, y + 17f, strokePaint)
            y += 26f
        }

        // --- Page 1 Start ---
        startNewPage(isFirst = true)

        // 1. Executive KPI Grid (2 rows x 3 cards)
        val gap = 10f
        val cardW = (contentWidth - gap * 2f) / 3f
        val cardH = 48f

        fun drawKpiCard(col: Int, rowTop: Float, label: String, value: String, valueColor: Int, note: String = "") {
            val left = margin + col * (cardW + gap)
            val rect = RectF(left, rowTop, left + cardW, rowTop + cardH)
            fillPaint.color = cardFill
            canvas.drawRoundRect(rect, 7f, 7f, fillPaint)
            canvas.drawRoundRect(rect, 7f, 7f, strokePaint)
            canvas.drawText(label, left + 10f, rowTop + 14f, mutedPaint)
            kpiValuePaint.color = valueColor
            canvas.drawText(ellipsize(value, kpiValuePaint, cardW - 20f), left + 10f, rowTop + 32f, kpiValuePaint)
            if (note.isNotBlank()) {
                canvas.drawText(ellipsize(note, mutedPaint, cardW - 20f), left + 10f, rowTop + 43f, mutedPaint)
            }
        }

        ensureSpace(cardH * 2f + 22f)
        drawKpiCard(
            col = 0,
            rowTop = y,
            label = "Ingresos del mes",
            value = "+${FinanceFormatters.currency(data.monthIncome)}",
            valueColor = greenInk,
        )
        drawKpiCard(
            col = 1,
            rowTop = y,
            label = "Gastos del mes",
            value = "-${FinanceFormatters.currency(data.monthExpense)}",
            valueColor = redInk,
        )
        val netColor = when {
            data.netFlow > 0.004 -> greenInk
            data.netFlow < -0.004 -> redInk
            else -> inkDark
        }
        val netPrefix = if (data.netFlow > 0.004) "+" else ""
        val rateNote = if (data.monthIncome > 0.004) {
            "Tasa de ahorro: ${FinanceFormatters.percent(data.savingsRate)}"
        } else {
            "Sin ingresos registrados"
        }
        drawKpiCard(
            col = 2,
            rowTop = y,
            label = "Flujo neto del mes",
            value = "$netPrefix${FinanceFormatters.currency(data.netFlow)}",
            valueColor = netColor,
            note = rateNote,
        )
        y += cardH + gap

        drawKpiCard(
            col = 0,
            rowTop = y,
            label = "Saldo disponible (líquido)",
            value = FinanceFormatters.currency(data.liquidTotal),
            valueColor = inkDark,
            note = "Ahorro, débito y efectivo",
        )
        drawKpiCard(
            col = 1,
            rowTop = y,
            label = "Deuda total (TDC + Prést.)",
            value = FinanceFormatters.currency(data.creditDebtTotal + data.bankLoansTotal),
            valueColor = if (data.creditDebtTotal + data.bankLoansTotal > 0.004) redInk else inkDark,
            note = if (data.lentLoansTotal > 0.004) "Por cobrar: ${FinanceFormatters.currency(data.lentLoansTotal)}" else "Sin préstamos por cobrar",
        )
        drawKpiCard(
            col = 2,
            rowTop = y,
            label = "Patrimonio neto actual",
            value = FinanceFormatters.currency(data.netWorth),
            valueColor = if (data.netWorth >= 0.0) greenInk else redInk,
            note = "Activos menos pasivos",
        )
        y += cardH + 18f

        // 2. Category Breakdown
        drawSectionTitle("Distribución de gastos por categoría")
        if (data.categoryRows.isEmpty()) {
            ensureSpace(22f)
            canvas.drawText("No se registraron gastos durante ${data.monthTitle}.", margin, y + 12f, mutedPaint)
            y += 24f
        } else {
            val maxBarW = 150f
            val barLeft = margin + 175f
            data.categoryRows.forEach { cat ->
                ensureSpace(20f)
                val catLabel = "${cat.categoryName} (${cat.count})"
                canvas.drawText(ellipsize(catLabel, bodyPaint, 168f), margin, y + 12f, bodyPaint)

                // Track + fill bar
                val trackRect = RectF(barLeft, y + 4f, barLeft + maxBarW, y + 12f)
                fillPaint.color = Color.parseColor("#E5E7EB")
                canvas.drawRoundRect(trackRect, 3f, 3f, fillPaint)

                val fillW = (maxBarW * cat.ratio.toFloat().coerceIn(0f, 1f)).coerceAtLeast(3f)
                val barRect = RectF(barLeft, y + 4f, barLeft + fillW, y + 12f)
                fillPaint.color = inkDark
                canvas.drawRoundRect(barRect, 3f, 3f, fillPaint)

                val pctStr = FinanceFormatters.percent(cat.ratio)
                drawRightText(pctStr, pageWidth - margin - 105f, y + 12f, mutedPaint)

                monoPaint.color = redInk
                drawRightText(FinanceFormatters.currency(cat.amount), pageWidth - margin, y + 12f, monoPaint)
                y += 19f
            }
            y += 8f
        }

        // 3. Accounts & Cards Snapshot
        if (data.accountRows.isNotEmpty()) {
            drawSectionTitle("Resumen de cuentas, tarjetas y préstamos")
            data.accountRows.forEachIndexed { idx, acc ->
                ensureSpace(20f)
                if (idx % 2 == 0) {
                    fillPaint.color = zebraFill
                    canvas.drawRect(margin, y, pageWidth - margin, y + 18f, fillPaint)
                }
                canvas.drawText(ellipsize(acc.name, bodyBoldPaint, 155f), margin + 4f, y + 12.5f, bodyBoldPaint)
                canvas.drawText(ellipsize(acc.typeLabel, mutedPaint, 72f), margin + 165f, y + 12.5f, mutedPaint)
                canvas.drawText(ellipsize(acc.detailNote, mutedPaint, 185f), margin + 242f, y + 12.5f, mutedPaint)

                monoPaint.color = when {
                    acc.isLiability && acc.balance > 0.004 -> redInk
                    !acc.isLiability && acc.balance > 0.004 -> greenInk
                    else -> inkDark
                }
                val balText = if (acc.isLiability && acc.balance > 0.004) {
                    "-${FinanceFormatters.currency(acc.balance)}"
                } else {
                    FinanceFormatters.currency(acc.balance)
                }
                drawRightText(balText, pageWidth - margin - 4f, y + 12.5f, monoPaint)
                y += 18f
            }
            y += 10f
        }

        // 4. Savings Goals (if any)
        if (data.goalRows.isNotEmpty()) {
            drawSectionTitle("Metas de ahorro")
            data.goalRows.forEachIndexed { idx, goal ->
                ensureSpace(20f)
                if (idx % 2 == 0) {
                    fillPaint.color = zebraFill
                    canvas.drawRect(margin, y, pageWidth - margin, y + 18f, fillPaint)
                }
                val statusSuffix = if (goal.isClosed) " (Cerrada)" else ""
                canvas.drawText(ellipsize(goal.name + statusSuffix, bodyBoldPaint, 180f), margin + 4f, y + 12.5f, bodyBoldPaint)
                canvas.drawText(ellipsize(goal.accountName, mutedPaint, 115f), margin + 190f, y + 12.5f, mutedPaint)
                val targetText = if (goal.targetAmount > 0.004) {
                    "${FinanceFormatters.currency(goal.savedAmount)} / ${FinanceFormatters.currency(goal.targetAmount)}"
                } else {
                    FinanceFormatters.currency(goal.savedAmount)
                }
                monoPaint.color = inkDark
                drawRightText(targetText, pageWidth - margin - 52f, y + 12.5f, monoPaint)
                val pctText = if (goal.targetAmount > 0.004) FinanceFormatters.percent(goal.progressRatio) else "—"
                drawRightText(pctText, pageWidth - margin - 4f, y + 12.5f, mutedPaint)
                y += 18f
            }
            y += 10f
        }

        // 5. Full Monthly Transaction Ledger
        drawSectionTitle("Detalle de movimientos (${data.transactionRows.size})")

        fun drawTransactionTableHeader() {
            ensureSpace(22f)
            fillPaint.color = cardFill
            canvas.drawRect(margin, y, pageWidth - margin, y + 18f, fillPaint)
            canvas.drawLine(margin, y + 18f, pageWidth - margin, y + 18f, strokePaint)
            canvas.drawText("Fecha", margin + 4f, y + 12.5f, bodyBoldPaint)
            canvas.drawText("Concepto", margin + 54f, y + 12.5f, bodyBoldPaint)
            canvas.drawText("Cuenta", margin + 240f, y + 12.5f, bodyBoldPaint)
            canvas.drawText("Categoría", margin + 356f, y + 12.5f, bodyBoldPaint)
            drawRightText("Monto", pageWidth - margin - 4f, y + 12.5f, bodyBoldPaint)
            y += 20f
        }

        if (data.transactionRows.isEmpty()) {
            ensureSpace(22f)
            canvas.drawText("No hubo movimientos registrados en ${data.monthTitle}.", margin, y + 12f, mutedPaint)
            y += 20f
        } else {
            drawTransactionTableHeader()
            data.transactionRows.forEachIndexed { idx, row ->
                if (y + 18f > bottomLimit) {
                    startNewPage(isFirst = false)
                    drawTransactionTableHeader()
                }
                if (idx % 2 == 1) {
                    fillPaint.color = zebraFill
                    canvas.drawRect(margin, y, pageWidth - margin, y + 17f, fillPaint)
                }
                canvas.drawText(row.dateLabel, margin + 4f, y + 12f, mutedPaint)
                canvas.drawText(ellipsize(row.title, bodyPaint, 180f), margin + 54f, y + 12f, bodyPaint)
                canvas.drawText(ellipsize(row.accountLabel, mutedPaint, 110f), margin + 240f, y + 12f, mutedPaint)
                canvas.drawText(ellipsize(row.categoryLabel, mutedPaint, 95f), margin + 356f, y + 12f, mutedPaint)

                val (prefix, color) = when (row.type) {
                    TransactionType.INCOME -> "+" to greenInk
                    TransactionType.EXPENSE -> "-" to redInk
                    TransactionType.TRANSFER -> "" to blueInk
                }
                monoPaint.color = color
                drawRightText(
                    "$prefix${FinanceFormatters.currency(row.amount)}",
                    pageWidth - margin - 4f,
                    y + 12f,
                    monoPaint,
                )
                y += 17f
            }
        }

        drawFooter(canvas, pageNumber)
        document.finishPage(currentPage)
        try {
            document.writeTo(outputStream)
        } finally {
            document.close()
        }
    }
}
