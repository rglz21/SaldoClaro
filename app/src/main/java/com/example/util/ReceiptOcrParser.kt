package com.example.util

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

data class OcrTextLine(
    val text: String,
    val top: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
    val right: Int = 0,
)

data class ScannedReceiptResult(
    val amount: Double?,
    val reason: String?,
    val rawText: String = "",
) {
    val hasAnyDetection: Boolean
        get() = amount != null || !reason.isNullOrBlank()
}

/**
 * Pure-Kotlin parser that extracts the transaction amount ("monto") and expense reason/merchant
 * ("motivo del gasto") from OCR output of physical receipts/tickets and mobile screenshots
 * (banking apps, transfer confirmations, WhatsApp/SMS/email alerts, delivery & store receipts).
 */
object ReceiptOcrParser {

    private val currencyAmountRegex = Regex(
        """(?i)(?:US\$|USD|MXN|COP|PEN|CLP|CRC|HNL|NIO|GTQ|EUR|S/\.?|€|\$|Q)\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)"""
    )

    private val suffixCurrencyAmountRegex = Regex(
        """(?i)\b([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)\s*(?:USD|MXN|COP|PEN|EUR|GTQ|HNL|CRC|dolares|dólares|pesos|quetzales|colones)\b"""
    )

    private val decimalNumberRegex = Regex(
        """(?<![\d/:.-])([0-9]{1,3}(?:[.,][0-9]{3})*[.,][0-9]{2}|[0-9]{1,6}[.,][0-9]{2})(?![\d%/:.-])"""
    )

    private val dateLikeRegex = Regex(
        """\b\d{1,2}[/.-]\d{1,2}[/.-]\d{2,4}\b|\b\d{4}[/.-]\d{1,2}[/.-]\d{1,2}\b"""
    )

    private val timeLikeRegex = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?(?:\s*(?:a\.?m\.?|p\.?m\.?|am|pm))?\b""", RegexOption.IGNORE_CASE)

    private val phoneOrIdRegex = Regex("""\b\d{4}[-\s]\d{4}\b|\b\d{7,}\b""")

    private val cardMaskRegex = Regex("""(?i)(?:•{2,4}|·{2,4}|\*{2,4}|x{2,4})\s*\d{4}\b""")

    private val excludedAmountLineKeywords = listOf(
        "subtotal",
        "sub-total",
        "sub total",
        "subt.",
        "iva",
        "i.v.a",
        "impuesto",
        "tax",
        "propina",
        "tip",
        "descuento",
        "desc.",
        "discount",
        "cambio",
        "vuelto",
        "su cambio",
        "efectivo",
        "recibido",
        "entregado",
        "pagado con",
        "saldo disponible",
        "saldo actual",
        "saldo restante",
        "credito disponible",
        "limite de credito",
        "limite disponible",
        "puntos",
        "ahorrado",
        "ahorro",
        "exento",
        "gravado",
        "no sujeto",
        "comision",
    )

    // Higher weight = stronger confidence that this row holds the final transaction amount
    private val weightedTotalKeywords = listOf(
        "total a pagar" to 100,
        "total pagar" to 100,
        "gran total" to 98,
        "neto a pagar" to 98,
        "monto total" to 96,
        "importe total" to 96,
        "valor total" to 95,
        "total venta" to 94,
        "total factura" to 94,
        "total ticket" to 94,
        "total usd" to 92,
        "total $" to 92,
        "total due" to 92,
        "grand total" to 92,
        "monto transferido" to 90,
        "monto enviado" to 90,
        "monto pagado" to 90,
        "monto cobrado" to 90,
        "total pagado" to 90,
        "total:" to 88,
        "total " to 85,
        "total" to 82,
        "monto:" to 84,
        "monto " to 80,
        "monto" to 78,
        "importe:" to 82,
        "importe" to 76,
        "valor:" to 74,
        "cobro:" to 74,
        "pagaste" to 76,
        "pago realizado" to 74,
        "compra aprobada" to 74,
        "consumo por" to 74,
        "cargo por" to 74,
        "amount" to 76,
    )

    private val transactionVerbKeywords = listOf(
        "compra",
        "consumo",
        "cargo",
        "pagaste",
        "pago",
        "cobro",
        "transferencia",
        "enviaste",
        "recibiste",
        "deposito",
        "abono",
        "retiro",
        "transaccion",
        "purchase",
        "paid",
        "charged",
    )

    // Explicit reason/merchant field labels sorted by specificity
    private val labeledReasonRegexes = listOf(
        Regex("""(?i)^(?:motivo(?:\s+del?\s+(?:gasto|pago|transferencia))?|concepto(?:\s+del?\s+(?:gasto|pago|transferencia))?|descripci[oó]n|detalle|asunto)\s*[:\-]\s*(.+)$"""),
        Regex("""(?i)^(?:nombre\s+del\s+comercio|comercio|establecimiento|negocio|tienda|beneficiario|destinatario|pagado\s+a|enviado\s+a|a\s+favor\s+de|merchant|store)\s*[:\-]\s*(.+)$"""),
        Regex("""(?i)^(?:referencia)\s*[:\-]\s*(.+)$"""),
    )

    private val standaloneReasonLabels = setOf(
        "motivo",
        "motivo del gasto",
        "motivo de pago",
        "motivo de transferencia",
        "concepto",
        "concepto de pago",
        "concepto de transferencia",
        "descripcion",
        "detalle",
        "asunto",
        "comercio",
        "nombre del comercio",
        "establecimiento",
        "negocio",
        "beneficiario",
        "destinatario",
        "pagado a",
        "enviado a",
        "a favor de",
        "merchant",
    )

    private val sentenceMerchantRegexes = listOf(
        Regex("""(?i)(?:comercio|establecimiento|negocio|concepto|motivo|descripci[oó]n|beneficiario|merchant)\s*[:\-]\s*([^\n.,;|•]+?)(?:\s+(?:con\s+tarjeta|por\s+\$|por\s+USD|el\s+\d|fecha|autorizaci|tarjeta|monto|saldo)|[.,;|•\n]|$)"""),
        Regex("""(?i)\b(?:en|at)\s+(?:el\s+comercio\s+)?([A-Z0-9ÁÉÍÓÚÑ][A-Za-z0-9ÁÉÍÓÚÑáéíóúñ&'./\-\s]{2,46}?)(?:\s+(?:con\s+tarjeta|con\s+su|con\s+tu|con\s+visa|con\s+mastercard|por\s+\$|por\s+USD|el\s+\d|fecha|autorizaci|tarjeta|•|\*)|[.,;|•\n]|$)"""),
        Regex("""(?i)\b(?:a\s+favor\s+de|pagado\s+a|enviado\s+a)\s+([A-Za-z0-9ÁÉÍÓÚÑáéíóúñ&'./\-\s]{2,46}?)(?:[.,;|•\n]|$)"""),
    )

    private val nonMerchantNoiseKeywords = listOf(
        "factura",
        "consumidor final",
        "credito fiscal",
        "comprobante",
        "ticket",
        "recibo",
        "tiquete",
        "documento tributario",
        "dte",
        "codigo de generacion",
        "numero de control",
        "sello de recepcion",
        "resolucion",
        "autorizacion",
        "nit",
        "nrc",
        "dui",
        "rfc",
        "ruc",
        "giro",
        "telefono",
        "tel:",
        "tel.",
        "direccion",
        "san salvador",
        "el salvador",
        "guatemala",
        "mexico",
        "colombia",
        "fecha",
        "hora",
        "caja",
        "cajero",
        "atendio",
        "orden",
        "mesa",
        "bienvenido",
        "gracias por su compra",
        "gracias por su preferencia",
        "vuelva pronto",
        "transaccion exitosa",
        "transferencia exitosa",
        "pago exitoso",
        "operacion exitosa",
        "compra aprobada",
        "notificacion",
        "aviso de compra",
        "resumen de pago",
        "detalle de transaccion",
        "detalle de movimiento",
        "whatsapp",
        "gmail",
        "mensajes",
        "compartir",
        "descargar",
        "cerrar",
        "aceptar",
        "listo",
        "continuar",
        "volver",
        "hoy",
        "ayer",
        "cuenta origen",
        "cuenta destino",
        "numero de referencia",
        "no. de referencia",
        "sin descripcion",
        "sin motivo",
        "n/a",
        "total",
        "subtotal",
        "monto",
        "importe",
        "iva",
        "efectivo",
        "cambio",
        "vuelto",
        "tarjeta",
        "visa",
        "mastercard",
        "estado",
        "aprobada",
        "aprobado",
        "completada",
        "completado",
    )

    private val statusBarTokens = setOf("lte", "4g", "5g", "wifi", "wi-fi", "volte", "hd", "am", "pm")

    private val pureBankHeaders = listOf(
        "banco agricola",
        "banco cuscatlan",
        "banco promerica",
        "bac credomatic",
        "davivienda",
        "bancoazul",
        "banco azul",
        "banco hipotecario",
        "banco industrial",
        "bbva",
        "banamex",
        "santander",
        "banorte",
        "hsbc",
        "scotiabank",
        "bancolombia",
        "mercado pago",
        "nequi",
        "transfer365",
        "google wallet",
    )

    fun parseLines(lines: List<OcrTextLine>): ScannedReceiptResult {
        val cleanedLines = lines
            .map { it.copy(text = normalizeWhitespace(it.text)) }
            .filter { it.text.isNotEmpty() }
        if (cleanedLines.isEmpty()) {
            return ScannedReceiptResult(amount = null, reason = null, rawText = "")
        }

        val hasGeometry = cleanedLines.any { it.bottom > it.top }
        val visualRows = if (hasGeometry) {
            mergeIntoVisualRows(cleanedLines)
        } else {
            cleanedLines.map { it.text }
        }
        return parseRows(visualRows)
    }

    fun parseRawText(rawText: String): ScannedReceiptResult {
        val rows = rawText
            .lines()
            .map { normalizeWhitespace(it) }
            .filter { it.isNotEmpty() }
        return parseRows(rows)
    }

    internal fun mergeIntoVisualRows(lines: List<OcrTextLine>): List<String> {
        val sorted = lines.sortedWith(compareBy<OcrTextLine> { (it.top + it.bottom) / 2 }.thenBy { it.left })
        val avgHeight = sorted
            .map { (it.bottom - it.top).coerceAtLeast(1) }
            .average()
            .coerceAtLeast(12.0)
        val rowTolerance = (avgHeight * 0.58).coerceAtLeast(10.0)

        val groups = mutableListOf<MutableList<OcrTextLine>>()
        for (line in sorted) {
            val centerY = (line.top + line.bottom) / 2.0
            val targetGroup = groups.lastOrNull { group ->
                val groupCenterY = group.map { (it.top + it.bottom) / 2.0 }.average()
                abs(centerY - groupCenterY) <= rowTolerance
            }
            if (targetGroup != null) {
                targetGroup.add(line)
            } else {
                groups.add(mutableListOf(line))
            }
        }

        return groups.map { group ->
            group.sortedBy { it.left }.joinToString("  ") { it.text }.trim()
        }.filter { it.isNotEmpty() }
    }

    private fun parseRows(rows: List<String>): ScannedReceiptResult {
        if (rows.isEmpty()) {
            return ScannedReceiptResult(amount = null, reason = null, rawText = "")
        }
        val rawText = rows.joinToString("\n")
        val amount = extractBestAmount(rows)
        val reason = extractBestReason(rows)
        return ScannedReceiptResult(
            amount = amount?.let { round2(it) },
            reason = reason,
            rawText = rawText,
        )
    }

    // --- Amount Extraction ---

    private data class AmountCandidate(
        val value: Double,
        val priority: Int,
        val rowIndex: Int,
    )

    private fun extractBestAmount(rows: List<String>): Double? {
        val tier1Candidates = mutableListOf<AmountCandidate>()

        // Tier 1: Explicit TOTAL / MONTO / IMPORTE rows (same row OR immediately following row)
        rows.forEachIndexed { index, row ->
            val norm = normalizeText(row)
            if (isExcludedAmountLine(norm)) return@forEachIndexed

            val matchedWeight = bestTotalKeywordWeight(norm)
            if (matchedWeight > 0) {
                val sameRowAmounts = extractAmountsFromLine(row, allowBareDecimal = true)
                if (sameRowAmounts.isNotEmpty()) {
                    // On a total row like "TOTAL $12.50" or "TOTAL 12.50", the rightmost number is the total
                    val chosen = sameRowAmounts.last()
                    tier1Candidates.add(AmountCandidate(chosen, matchedWeight, index))
                } else if (index + 1 < rows.size) {
                    val nextRow = rows[index + 1]
                    val nextNorm = normalizeText(nextRow)
                    if (!isExcludedAmountLine(nextNorm)) {
                        val nextAmounts = extractAmountsFromLine(nextRow, allowBareDecimal = true)
                        if (nextAmounts.size == 1) {
                            tier1Candidates.add(AmountCandidate(nextAmounts.first(), matchedWeight - 4, index + 1))
                        }
                    }
                }
            }
        }

        if (tier1Candidates.isNotEmpty()) {
            // Highest keyword weight wins; on ties, prefer the bottom-most row (final grand total on receipts)
            return tier1Candidates
                .sortedWith(compareByDescending<AmountCandidate> { it.priority }.thenByDescending { it.rowIndex })
                .first()
                .value
        }

        // Tier 2: Transaction sentence rows (WhatsApp / SMS / Email / Banking screenshot)
        val tier2Candidates = mutableListOf<AmountCandidate>()
        rows.forEachIndexed { index, row ->
            val norm = normalizeText(row)
            if (isExcludedAmountLine(norm)) return@forEachIndexed
            if (transactionVerbKeywords.any { norm.contains(it) }) {
                val sameRow = extractAmountsFromLine(row, allowBareDecimal = false)
                sameRow.forEach { amt ->
                    tier2Candidates.add(AmountCandidate(amt, 60, index))
                }
                if (sameRow.isEmpty() && index + 1 < rows.size) {
                    val nextRow = rows[index + 1]
                    if (!isExcludedAmountLine(normalizeText(nextRow))) {
                        val nextAmts = extractAmountsFromLine(nextRow, allowBareDecimal = false)
                        if (nextAmts.size == 1) {
                            tier2Candidates.add(AmountCandidate(nextAmts.first(), 55, index + 1))
                        }
                    }
                }
            }
        }
        if (tier2Candidates.isNotEmpty()) {
            return tier2Candidates
                .sortedWith(compareByDescending<AmountCandidate> { it.priority }.thenBy { it.rowIndex })
                .first()
                .value
        }

        // Tier 3: Prominent currency-marked amounts (excluding subtotal/IVA/change/balance lines)
        val currencyAmounts = mutableListOf<Double>()
        rows.forEach { row ->
            val norm = normalizeText(row)
            if (!isExcludedAmountLine(norm)) {
                currencyAmounts.addAll(extractAmountsFromLine(row, allowBareDecimal = false))
            }
        }
        if (currencyAmounts.isNotEmpty()) {
            return currencyAmounts.maxOrNull()
        }

        // Tier 4: Bare decimal numbers (e.g., cropped receipt missing currency symbol), preferring largest
        val bareDecimals = mutableListOf<Double>()
        rows.forEach { row ->
            val norm = normalizeText(row)
            if (!isExcludedAmountLine(norm)) {
                bareDecimals.addAll(extractAmountsFromLine(row, allowBareDecimal = true))
            }
        }
        return bareDecimals.maxOrNull()
    }

    private fun isExcludedAmountLine(norm: String): Boolean {
        if (norm.contains("sub total") || norm.contains("subtotal") || norm.contains("sub-total")) {
            // Only exclude if the row does NOT also explicitly contain a final total like "total a pagar"
            if (!norm.contains("total a pagar") && !norm.contains("gran total")) return true
        }
        return excludedAmountLineKeywords.any { kw ->
            kw != "subtotal" && kw != "sub-total" && kw != "sub total" && norm.contains(kw)
        }
    }

    private fun bestTotalKeywordWeight(norm: String): Int {
        var best = 0
        for ((kw, weight) in weightedTotalKeywords) {
            val trimmedKw = kw.trim()
            if (trimmedKw == "total") {
                // Match standalone word "total" (not "subtotal" or "totalmente")
                if (Regex("""\btotal\b""").containsMatchIn(norm) && !norm.contains("subtotal")) {
                    best = max(best, weight)
                }
            } else if (norm.contains(trimmedKw)) {
                best = max(best, weight)
            }
        }
        return best
    }

    internal fun extractAmountsFromLine(line: String, allowBareDecimal: Boolean): List<Double> {
        val sanitized = line
            .replace(dateLikeRegex, " ")
            .replace(timeLikeRegex, " ")
            .replace(cardMaskRegex, " ")
            .replace(phoneOrIdRegex, " ")
            // Fix occasional OCR spacing around decimals: "$ 12 . 50" -> "$12.50"
            .replace(Regex("""(\d)\s+([.,])\s+(\d{2})\b"""), "$1$2$3")

        val results = mutableListOf<Double>()

        currencyAmountRegex.findAll(sanitized).forEach { match ->
            BankNotificationParser.parseFlexibleNumber(match.groupValues[1])
                ?.takeIf { it in 0.01..1_000_000.0 }
                ?.let { results.add(it) }
        }

        if (results.isEmpty()) {
            suffixCurrencyAmountRegex.findAll(sanitized).forEach { match ->
                BankNotificationParser.parseFlexibleNumber(match.groupValues[1])
                    ?.takeIf { it in 0.01..1_000_000.0 }
                    ?.let { results.add(it) }
            }
        }

        if (results.isEmpty() && allowBareDecimal) {
            decimalNumberRegex.findAll(sanitized).forEach { match ->
                BankNotificationParser.parseFlexibleNumber(match.groupValues[1])
                    ?.takeIf { it in 0.01..1_000_000.0 }
                    ?.let { results.add(it) }
            }
        }

        return results
    }

    // --- Reason / Motivo / Merchant Extraction ---

    private fun extractBestReason(rows: List<String>): String? {
        // Tier 1: Explicit labeled fields (same row OR label-on-one-line, value-on-next-line)
        rows.forEachIndexed { index, row ->
            // 1a. Inline "Concepto: Almuerzo oficina" / "Comercio: SUPER SELECTOS"
            for ((regexIdx, regex) in labeledReasonRegexes.withIndex()) {
                val match = regex.find(row)
                if (match != null) {
                    val isReferenceField = regexIdx == labeledReasonRegexes.lastIndex
                    val candidate = cleanReasonCandidate(match.groupValues[1], preserveActionWords = true)
                    if (isValidReason(candidate, strictAlphabetic = isReferenceField)) {
                        return candidate
                    }
                }
            }

            // 1b. Standalone label on line i ("Concepto" / "Motivo" / "Comercio"), value on line i+1
            val labelNorm = normalizeText(row.trimEnd(':', '-', ' '))
            if (labelNorm in standaloneReasonLabels && index + 1 < rows.size) {
                val nextCandidate = cleanReasonCandidate(rows[index + 1], preserveActionWords = true)
                if (isValidReason(nextCandidate, strictAlphabetic = false)) {
                    return nextCandidate
                }
            }

            // 1c. Two-column visual row: "Concepto  Pago de internet" or "Comercio  PANADERIA LA ESPIGA"
            val twoColParts = row.split(Regex("""\s{2,}""")).map { it.trim() }.filter { it.isNotEmpty() }
            if (twoColParts.size == 2) {
                val leftNorm = normalizeText(twoColParts[0].trimEnd(':', '-'))
                if (leftNorm in standaloneReasonLabels) {
                    val rightCandidate = cleanReasonCandidate(twoColParts[1], preserveActionWords = true)
                    if (isValidReason(rightCandidate, strictAlphabetic = false)) {
                        return rightCandidate
                    }
                }
            }
        }

        // Tier 2: Preposition / sentence patterns (screenshots of WhatsApp, SMS, email alerts)
        val joined = rows.joinToString("\n")
        for (regex in sentenceMerchantRegexes) {
            val match = regex.find(joined)
            if (match != null) {
                val candidate = cleanReasonCandidate(match.groupValues[1])
                if (isValidReason(candidate, strictAlphabetic = false)) {
                    return candidate
                }
            }
        }

        // Tier 3: Receipt header merchant name (first ~7 rows of a physical ticket/invoice)
        val topRows = rows.take(7)
        for (row in topRows) {
            // Skip rows that have amounts or look like phone status bar or boilerplate
            if (currencyAmountRegex.containsMatchIn(row)) continue
            if (dateLikeRegex.containsMatchIn(row)) continue
            if (isStatusBarRow(row)) continue

            val candidate = cleanReasonCandidate(row)
            if (isValidReceiptHeaderMerchant(candidate)) {
                return candidate
            }
        }

        return null
    }

    private fun cleanReasonCandidate(raw: String, preserveActionWords: Boolean = false): String {
        var s = raw
            .replace(currencyAmountRegex, " ")
            .replace(cardMaskRegex, " ")
        if (!preserveActionWords) {
            s = s.replace(
                Regex("""(?i)\b(compra|consumo|cargo|pago|aprobada|aprobado|realizada|realizado|notificaci[oó]n|aviso|alerta)\b"""),
                " ",
            )
        }
        s = s.replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', ':', '.', ',', ';', '·', '•', '|', '"', '\'')
        if (s.length > 56) {
            s = s.take(56).trim()
        }
        return s
    }

    private fun isValidReason(candidate: String, strictAlphabetic: Boolean): Boolean {
        if (candidate.length < 3) return false
        val letterCount = candidate.count { it.isLetter() }
        val digitCount = candidate.count { it.isDigit() }
        if (letterCount < 3) return false
        if (strictAlphabetic && digitCount > letterCount) return false
        if (digitCount > letterCount * 2) return false
        if (candidate.contains("@") && candidate.contains(".")) return false // email address
        if (candidate.contains("http", ignoreCase = true) || candidate.contains("www.", ignoreCase = true)) return false

        val norm = normalizeText(candidate)
        if (norm.length < 3) return false
        if (norm in standaloneReasonLabels) return false
        if (nonMerchantNoiseKeywords.any { norm == it || norm.startsWith("$it ") }) return false
        return true
    }

    private fun isValidReceiptHeaderMerchant(candidate: String): Boolean {
        if (!isValidReason(candidate, strictAlphabetic = true)) return false
        val norm = normalizeText(candidate)
        if (pureBankHeaders.any { norm == it || norm.startsWith("$it ") }) return false
        if (nonMerchantNoiseKeywords.any { norm.contains(it) }) return false
        // Avoid long address lines or full paragraphs
        val words = norm.split(" ").filter { it.isNotBlank() }
        if (words.size > 6) return false
        return true
    }

    private fun isStatusBarRow(row: String): Boolean {
        val norm = normalizeText(row)
        if (norm.isBlank()) return true
        val tokens = norm.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return true
        val allStatusLike = tokens.all { tok ->
            tok in statusBarTokens || tok.all { it.isDigit() } || tok.endsWith("%")
        }
        return allStatusLike || (timeLikeRegex.containsMatchIn(row) && row.length <= 24)
    }

    private fun normalizeWhitespace(input: String): String =
        input.replace(Regex("""\s+"""), " ").trim()

    private fun normalizeText(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9\s.:/-]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0
}
