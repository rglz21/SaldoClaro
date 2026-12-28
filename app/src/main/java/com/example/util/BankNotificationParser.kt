package com.example.util

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.CategoryEntity
import com.example.data.model.DetectedNotificationSource
import com.example.data.model.MerchantRuleEntity
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.PendingDetectionStatus
import com.example.data.model.TransactionType
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class ParsedDetectedTransaction(
    val merchantName: String,
    val amount: Double,
    val transactionType: TransactionType,
    val bankHint: String,
    val cardLastFour: String,
    val cardTypeHint: String, // "crédito", "débito", or ""
    val source: DetectedNotificationSource,
    val rawTitle: String,
    val rawText: String,
    val sourcePackage: String,
    val detectedAtMillis: Long,
)

sealed class DeduplicationDecision {
    data object InsertNew : DeduplicationDecision()
    data class MergeIntoExisting(val mergedEntity: PendingDetectedTransactionEntity) : DeduplicationDecision()
    data class IgnoreAlreadyHandled(val existingId: Long) : DeduplicationDecision()
}

/**
 * Parses incoming Android notifications from Google Wallet, SMS apps, Email apps, and Bank apps
 * into structured candidate transactions, matches user accounts/categories, and deduplicates
 * across sources (e.g. when Wallet + SMS + Email all arrive for the same single purchase).
 */
object BankNotificationParser {

    const val DEDUP_WINDOW_MILLIS = 30L * 60L * 1000L // 30 minutes across Wallet / SMS / Email
    private const val CROSS_SOURCE_FALLBACK_WINDOW_MILLIS = 20L * 60L * 1000L // 20 minutes cross-source fallback
    private const val SAME_PACKAGE_REPOST_WINDOW_MILLIS = 2L * 60L * 1000L // 2 minutes repost guard

    private val whatsappPackages = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
    )

    private val smsPackages = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.miui.mms",
        "com.oneplus.mms",
        "com.sonyericsson.conversations",
        "com.textra",
        "com.simplemobiletools.smsmessenger",
        "com.htc.sense.mms",
        "com.motorola.messaging",
    )

    private val emailPackages = setOf(
        "com.google.android.gm",
        "com.google.android.gm.lite",
        "com.microsoft.office.outlook",
        "com.samsung.android.email.provider",
        "com.yahoo.mobile.client.android.mail",
        "me.proton.android.mail",
        "com.fsck.k9",
        "com.bluemail.mail",
        "com.readdle.spark",
        "com.my.mail",
        "com.zoho.mail",
    )

    private val ignoredPackages = setOf(
        "android",
        "com.android.systemui",
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.samsung.android.spay",
        "com.samsung.android.samsungpay.gear",
        "org.telegram.messenger",
        "com.facebook.orca",
        "com.facebook.katana",
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.google.android.youtube",
        "com.spotify.music",
        "com.android.vending",
        "com.google.android.gms",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.calendar",
        "com.google.android.calendar",
    )

    private val ignoredNoisePatterns = listOf(
        "codigo de verificacion",
        "codigo de seguridad",
        "clave dinamica",
        "token de seguridad",
        "verification code",
        "one-time password",
        "otp",
        "iniciaste sesion",
        "inicio de sesion",
        "nuevo inicio de sesion",
        "estado de cuenta disponible",
        "ya esta disponible tu estado de cuenta",
        "promocion",
        "aprovecha",
        "descuento exclusivo",
        "te ofrecemos",
        "solicita tu prestamo",
        "preaprobado",
        "tarjeta agregada",
        "lista para pagar sin contacto",
        "boarding pass",
        "pase de abordar",
        "saldo insuficiente",
        "transaccion rechazada",
        "compra rechazada",
        "compra declinada",
        "pago rechazado",
        "declined",
        "rejected",
    )

    private val expenseKeywords = listOf(
        "compra",
        "consumo",
        "cargo",
        "pagaste",
        "pago realizado",
        "pago con tarjeta",
        "pago aprobado",
        "pago sin contacto",
        "cobro",
        "retiro",
        "debito",
        "autorizacion",
        "aprobada",
        "aprobado",
        "transaccion",
        "pos ",
        "purchase",
        "charged",
        "spent",
        "you paid",
        "payment of",
        "paid ",
        "debit",
        "withdrew",
    )

    private val incomeKeywords = listOf(
        "deposito",
        "abono",
        "recibiste",
        "te transfirieron",
        "acreditacion",
        "pago recibido",
        "ingreso",
        "reembolso",
        "devolucion",
        "transferencia recibida",
        "received",
        "deposited",
        "credited",
        "refund",
    )

    private val transferOutKeywords = listOf(
        "transferencia enviada",
        "transferencia realizada",
        "transferencia exitosa",
        "transferiste",
        "enviaste",
        "transfer365",
        "spei enviado",
        "sinpe enviado",
    )

    private val knownBanks = listOf(
        "Banco Agrícola" to listOf("banco agricola", "agricola"),
        "Banco Cuscatlán" to listOf("banco cuscatlan", "cuscatlan"),
        "Banco Promerica" to listOf("banco promerica", "promerica"),
        "BAC Credomatic" to listOf("bac credomatic", "credomatic", "bac "),
        "Davivienda" to listOf("davivienda"),
        "Bancoazul" to listOf("bancoazul", "banco azul"),
        "Banco Hipotecario" to listOf("banco hipotecario", "hipotecario"),
        "Banco Industrial" to listOf("banco industrial"),
        "Banco de América Central" to listOf("america central"),
        "BBVA" to listOf("bbva", "bancomer"),
        "Banamex" to listOf("banamex", "citibanamex"),
        "Santander" to listOf("santander"),
        "Banorte" to listOf("banorte"),
        "HSBC" to listOf("hsbc"),
        "Scotiabank" to listOf("scotiabank"),
        "Nu" to listOf("nu mexico", "nubank", "tarjeta nu", "nu colombia"),
        "Mercado Pago" to listOf("mercado pago", "mercadopago"),
        "Bancolombia" to listOf("bancolombia"),
        "Nequi" to listOf("nequi"),
        "BCP" to listOf("bcp"),
        "Interbank" to listOf("interbank"),
        "Visa" to listOf("visa"),
        "Mastercard" to listOf("mastercard"),
        "American Express" to listOf("american express", "amex"),
    )

    private val amountWithCurrencyRegex = Regex(
        """(?i)(?:US\$|USD|MXN|COP|PEN|CLP|CRC|HNL|NIO|GTQ|EUR|€|\$|Q)\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)"""
    )

    private val amountAfterCurrencyWordRegex = Regex(
        """(?i)([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+(?:[.,][0-9]{1,2})?)\s*(?:USD|MXN|COP|EUR|dolares|dólares|pesos)"""
    )

    private val amountAfterVerbRegex = Regex(
        """(?i)(?:por|de|monto(?:\s+de)?|valor(?:\s+de)?)\s+(?:US\$|USD|\$|Q|€)?\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})|[0-9]+[.,][0-9]{2})"""
    )

    private val lastFourRegex = Regex(
        """(?i)(?:•{2,4}|·{2,4}|\*{2,4}|x{2,4}|terminad[ao]\s+en|terminaci[oó]n|ending\s+in|tarjeta(?:\s+de\s+(?:cr[eé]dito|d[eé]bito))?\s*(?:no\.?|#|n[uú]m\.?)?)\s*[-–]?\s*(\d{4})\b"""
    )

    private val merchantExtractionPatterns = listOf(
        Regex("""(?i)(?:comercio|establecimiento|negocio|merchant)\s*[:\-]\s*([^\n.,;|•]+?)(?:\s+(?:con|por|el|fecha|autorizaci|tarjeta|monto|saldo)|[.,;|•\n]|$)"""),
        Regex("""(?i)\b(?:en|at)\s+(?:el\s+comercio\s+)?([A-Z0-9ÁÉÍÓÚÑ][A-Za-z0-9ÁÉÍÓÚÑáéíóúñ&'./\-\s]{2,42}?)(?:\s+(?:con\s+tarjeta|con\s+su|con\s+tu|con\s+visa|con\s+mastercard|por\s+\$|por\s+USD|el\s+\d|fecha|autorizaci|tarjeta|•|\*)|[.,;|•\n]|$)"""),
        Regex("""(?i)\ba\s+favor\s+de\s+([A-Za-z0-9ÁÉÍÓÚÑáéíóúñ&'./\-\s]{2,42}?)(?:[.,;|•\n]|$)"""),
    )

    private val whatsappFormalIndicators = listOf(
        "tarjeta",
        "cuenta",
        "autorizacion",
        "comercio",
        "establecimiento",
        "referencia",
        "comprobante",
        "operacion",
        "compra aprobada",
        "compra realizada",
        "consumo aprobado",
        "consumo realizado",
        "cargo realizado",
        "cargo aprobado",
        "pago aprobado",
        "pago realizado",
        "transaccion aprobada",
        "transaccion realizada",
        "retiro realizado",
        "deposito recibido",
        "transferencia realizada",
        "transferencia recibida",
        "transferencia exitosa",
        "notificacion de compra",
        "notificacion de consumo",
        "alerta de compra",
        "aviso de compra",
        "aviso de consumo",
        "cobro realizado",
        "cobro aprobado",
        "movimiento en tu cuenta",
        "movimiento en tu tarjeta",
        "recibo de pago",
        "banco",
        "bank",
        "alertas",
    )

    private val whatsappTitleCountSuffixRegex = Regex("""\s*\(\d+\s+(?:mensajes?|messages?)\)\s*$""", RegexOption.IGNORE_CASE)

    fun classifySource(packageName: String, ownPackageName: String = ""): DetectedNotificationSource? {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        if (pkg.isEmpty()) return null
        if (ownPackageName.isNotEmpty() && pkg == ownPackageName.lowercase(Locale.ROOT)) return null
        if (pkg in ignoredPackages) return null

        return when {
            pkg in whatsappPackages -> DetectedNotificationSource.WHATSAPP
            pkg in smsPackages || pkg.contains(".messaging") || pkg.endsWith(".mms") || pkg.contains(".sms") ->
                DetectedNotificationSource.SMS
            pkg in emailPackages || pkg.contains(".mail") || pkg.contains(".email") ->
                DetectedNotificationSource.EMAIL
            else -> null
        }
    }

    fun parse(
        packageName: String,
        title: String,
        text: String,
        bigText: String = "",
        postedAtMillis: Long = System.currentTimeMillis(),
        ownPackageName: String = "",
    ): ParsedDetectedTransaction? {
        val source = classifySource(packageName, ownPackageName) ?: return null
        val cleanTitle = title.trim().replace(whatsappTitleCountSuffixRegex, "").trim()
        val body = (if (bigText.trim().length > text.trim().length) bigText else text).trim()
        val combined = listOf(cleanTitle, body).filter { it.isNotEmpty() }.joinToString(" · ")
        if (combined.length < 4) return null

        val normalizedCombined = normalizeText(combined)
        if (ignoredNoisePatterns.any { normalizedCombined.contains(it) }) {
            return null
        }

        val amount = extractAmount(combined) ?: return null
        if (amount <= 0.0 || amount > 10_000_000.0) return null

        val hasIncomeKeyword = incomeKeywords.any { normalizedCombined.contains(it) }
        val hasExpenseKeyword = expenseKeywords.any { normalizedCombined.contains(it) }
        val hasTransferKeyword = transferOutKeywords.any { normalizedCombined.contains(it) }

        if (!hasIncomeKeyword && !hasExpenseKeyword && !hasTransferKeyword) {
            // Require clear financial transaction intent across WhatsApp, SMS, and Email
            return null
        }

        val cardLastFour = extractLastFour(combined)
        val bankHint = extractBankHint(combined, cleanTitle, source)

        // For WhatsApp, prevent casual personal chats (e.g. "compra $5 de pan") from triggering false positives:
        // require either a recognized bank/card sender, last-4 digits, or formal bank/charge terminology.
        if (source == DetectedNotificationSource.WHATSAPP) {
            val hasKnownBank = knownBanks.any { (_, keys) -> keys.any { normalizedCombined.contains(it) } }
            val hasFormalIndicator = whatsappFormalIndicators.any { normalizedCombined.contains(it) }
            if (!hasKnownBank && cardLastFour.isBlank() && !hasFormalIndicator) {
                return null
            }
        }

        val txType = when {
            hasIncomeKeyword && !hasExpenseKeyword && !hasTransferKeyword -> TransactionType.INCOME
            hasTransferKeyword && !hasExpenseKeyword -> TransactionType.TRANSFER
            else -> TransactionType.EXPENSE
        }

        val cardTypeHint = extractCardTypeHint(normalizedCombined)
        val merchantName = extractMerchantName(
            title = cleanTitle,
            body = body,
            source = source,
            bankHint = bankHint,
            txType = txType,
        )

        return ParsedDetectedTransaction(
            merchantName = merchantName,
            amount = round2(amount),
            transactionType = txType,
            bankHint = bankHint,
            cardLastFour = cardLastFour,
            cardTypeHint = cardTypeHint,
            source = source,
            rawTitle = cleanTitle.take(180),
            rawText = body.take(400),
            sourcePackage = packageName,
            detectedAtMillis = postedAtMillis,
        )
    }

    /**
     * Checks whether [incoming] represents the same real-world purchase/movement as any recent
     * [PendingDetectedTransactionEntity] (e.g., Google Wallet + SMS + Email arriving for 1 purchase).
     *
     * - If an existing PENDING item matches, returns [DeduplicationDecision.MergeIntoExisting] with
     *   enriched merchant, card digits, bank hint, account match, and combined sources.
     * - If an existing CONFIRMED or DISMISSED item matches, returns [DeduplicationDecision.IgnoreAlreadyHandled]
     *   so a late email/SMS never resurrects a purchase the user already confirmed or discarded.
     * - Otherwise returns [DeduplicationDecision.InsertNew].
     */
    fun evaluateDeduplication(
        incoming: ParsedDetectedTransaction,
        recentItems: List<PendingDetectedTransactionEntity>,
        accounts: List<AccountEntity> = emptyList(),
        categories: List<CategoryEntity> = emptyList(),
        merchantRules: List<MerchantRuleEntity> = emptyList(),
    ): DeduplicationDecision {
        val candidates = recentItems.filter { existing ->
            val timeDiff = abs(existing.detectedAtMillis - incoming.detectedAtMillis)
            val amountMatches = abs(existing.amount - incoming.amount) <= 0.01
            val typeCompatible = existing.parsedTransactionType == incoming.transactionType ||
                (existing.parsedTransactionType == TransactionType.EXPENSE && incoming.transactionType == TransactionType.TRANSFER) ||
                (existing.parsedTransactionType == TransactionType.TRANSFER && incoming.transactionType == TransactionType.EXPENSE)

            amountMatches && typeCompatible && timeDiff <= DEDUP_WINDOW_MILLIS
        }

        val matched = candidates.firstOrNull { existing ->
            isSamePurchase(existing, incoming)
        } ?: return DeduplicationDecision.InsertNew

        val combinedSources = DetectedNotificationSource.toCsv(matched.parsedSources + incoming.source)

        if (matched.parsedStatus != PendingDetectionStatus.PENDING) {
            return DeduplicationDecision.IgnoreAlreadyHandled(matched.id)
        }

        val mergedMerchant = chooseBetterMerchant(matched.merchantName, incoming.merchantName)
        val mergedLastFour = matched.cardLastFour.ifBlank { incoming.cardLastFour }
        val mergedBankHint = chooseBetterBankHint(matched.bankHint, incoming.bankHint, incoming.cardTypeHint)
        val matchedRule = findMatchingMerchantRule(mergedMerchant, merchantRules)
            ?: findMatchingMerchantRule(incoming.merchantName, merchantRules)
        val ruleAccountId = matchedRule?.accountId?.takeIf { id -> accounts.any { it.id == id } }
        val mergedAccountId = matched.matchedAccountId
            ?: matchAccountId(
                accounts = accounts,
                cardLastFour = mergedLastFour,
                bankHint = mergedBankHint,
                cardTypeHint = incoming.cardTypeHint,
            )
            ?: ruleAccountId
        val mergedCategory = matchedRule?.categoryName?.takeIf { it.isNotBlank() }
            ?: matched.suggestedCategory.ifBlank {
                suggestCategoryName(mergedMerchant, incoming.transactionType, categories)
            }
        val finalTitle = matchedRule?.preferredTitle?.takeIf { it.isNotBlank() } ?: mergedMerchant

        val enriched = matched.copy(
            merchantName = finalTitle,
            bankHint = mergedBankHint,
            cardLastFour = mergedLastFour,
            matchedAccountId = mergedAccountId,
            suggestedCategory = mergedCategory,
            detectedSources = combinedSources,
            rawText = if (incoming.rawText.length > matched.rawText.length) incoming.rawText else matched.rawText,
        )
        return DeduplicationDecision.MergeIntoExisting(enriched)
    }

    /**
     * Builds a stable normalized lookup key for a merchant name, returning null for
     * generic fallback labels like "Compra detectada" so we never learn noisy rules.
     */
    fun normalizeMerchantRuleKey(merchantName: String): String? {
        val trimmed = merchantName.trim()
        if (trimmed.length < 3 || isGenericMerchant(trimmed)) return null
        val normalized = normalizeText(trimmed)
        if (normalized.length < 3) return null
        return normalized
    }

    /**
     * Finds the best user-learned rule matching [merchantName] (exact normalized key first,
     * then high-confidence merchant similarity >= 0.70, preferring more frequently used rules).
     */
    fun findMatchingMerchantRule(
        merchantName: String,
        rules: List<MerchantRuleEntity>,
    ): MerchantRuleEntity? {
        if (rules.isEmpty()) return null
        val key = normalizeMerchantRuleKey(merchantName) ?: return null
        val exact = rules.firstOrNull { it.normalizedKey == key }
        if (exact != null) return exact

        return rules
            .map { rule ->
                val simKey = merchantSimilarity(key, rule.normalizedKey)
                val simDisplay = merchantSimilarity(merchantName, rule.displayMerchant)
                val simTitle = merchantSimilarity(merchantName, rule.preferredTitle)
                rule to maxOf(simKey, simDisplay, simTitle)
            }
            .filter { (_, score) -> score >= 0.70 }
            .sortedWith(
                compareByDescending<Pair<MerchantRuleEntity, Double>> { it.second }
                    .thenByDescending { it.first.useCount }
                    .thenByDescending { it.first.updatedAtMillis }
            )
            .firstOrNull()
            ?.first
    }

    private fun isSamePurchase(
        existing: PendingDetectedTransactionEntity,
        incoming: ParsedDetectedTransaction,
    ): Boolean {
        val timeDiff = abs(existing.detectedAtMillis - incoming.detectedAtMillis)

        // 1. Android often re-posts or updates the same notification from the same package within seconds
        if (existing.sourcePackage == incoming.sourcePackage && timeDiff <= SAME_PACKAGE_REPOST_WINDOW_MILLIS) {
            val sameText = normalizeText(existing.rawText) == normalizeText(incoming.rawText) &&
                normalizeText(existing.rawTitle) == normalizeText(incoming.rawTitle)
            if (sameText) return true
        }

        // 2. If both specify a card last-4 and they are different cards, treat as distinct transactions
        if (existing.cardLastFour.isNotBlank() &&
            incoming.cardLastFour.isNotBlank() &&
            existing.cardLastFour != incoming.cardLastFour
        ) {
            return false
        }

        // 3. Same card last-4 + same amount within 30 minutes -> strong match across Wallet/SMS/Email
        if (existing.cardLastFour.isNotBlank() && existing.cardLastFour == incoming.cardLastFour) {
            return true
        }

        // 4. Merchant similarity (e.g. "LAVANDERIA BURBUJAS" vs "BURBUJAS SV")
        val merchantSim = merchantSimilarity(existing.merchantName, incoming.merchantName)
        if (merchantSim >= 0.45) {
            return true
        }

        // 5. Cross-source fallback (Wallet + SMS + Email arriving for the same purchase):
        //    even if one channel omits digits or abbreviates the merchant name, exact same amount
        //    across distinct sources within 20 minutes (with non-conflicting cards) is the same purchase.
        val existingSources = existing.parsedSources
        val isCrossSource = incoming.source !in existingSources
        if (isCrossSource && timeDiff <= CROSS_SOURCE_FALLBACK_WINDOW_MILLIS) {
            return true
        }

        return false
    }

    fun matchAccountId(
        accounts: List<AccountEntity>,
        cardLastFour: String,
        bankHint: String,
        cardTypeHint: String = "",
    ): Long? {
        if (accounts.isEmpty()) return null

        // 1. Exact last-4 digits match (highest confidence)
        if (cardLastFour.length == 4) {
            val exactDigits = accounts.firstOrNull { it.lastFourDigits.trim() == cardLastFour }
            if (exactDigits != null) return exactDigits.id
        }

        // 2. Bank / institution / account name match
        val normHint = normalizeText(bankHint)
        if (normHint.isNotBlank()) {
            val hintTokens = normHint.split(" ").filter { it.length >= 3 && it !in stopWords }
            val scored = accounts.mapNotNull { acc ->
                val accText = normalizeText("${acc.name} ${acc.institution}")
                var score = 0
                if (accText.contains(normHint) || normHint.contains(normalizeText(acc.institution).ifBlank { "___" })) {
                    score += 5
                }
                hintTokens.forEach { tok ->
                    if (accText.contains(tok)) score += 2
                }
                if (score > 0) {
                    if (cardTypeHint == "crédito" && acc.accountType == AccountType.CREDIT) score += 2
                    if (cardTypeHint == "débito" && acc.accountType == AccountType.DEBIT) score += 2
                    acc to score
                } else null
            }
            val best = scored.maxByOrNull { it.second }
            if (best != null && best.second >= 2) {
                return best.first.id
            }
        }

        // 3. Fallback by card type hint alone if user has a single matching card
        if (cardTypeHint == "crédito") {
            val cards = accounts.filter { it.accountType == AccountType.CREDIT }
            if (cards.size == 1) return cards.first().id
        } else if (cardTypeHint == "débito") {
            val debits = accounts.filter { it.accountType == AccountType.DEBIT }
            if (debits.size == 1) return debits.first().id
        }

        return null
    }

    fun suggestCategoryName(
        merchantName: String,
        transactionType: TransactionType,
        categories: List<CategoryEntity>,
    ): String {
        val wantIncome = transactionType == TransactionType.INCOME
        val eligible = categories.filter { it.isIncome == wantIncome }.ifEmpty { categories }
        if (eligible.isEmpty()) return if (wantIncome) "Otros Ingresos" else "Compras"

        val norm = normalizeText(merchantName)
        val keywordToCategoryHints = if (wantIncome) {
            listOf(
                listOf("nomina", "salario", "sueldo", "planilla") to listOf("salario", "nomina", "sueldo"),
                listOf("reembolso", "devolucion", "refund") to listOf("otros", "reembolso"),
            )
        } else {
            listOf(
                listOf("super", "walmart", "selectos", "despensa", "cosecha", "mercado", "soriana", "chedraui", "costco", "pricesmart") to
                    listOf("supermercado", "mercado", "despensa", "comida", "alimentacion"),
                listOf("panaderia", "cafe", "coffee", "starbucks", "restaurante", "pizza", "burger", "pollo", "pupuseria", "tacos", "sushi", "comida", "mc", "kfc", "wendy", "subway") to
                    listOf("comida", "restaurante", "alimentacion", "cafe"),
                listOf("uber", "didi", "indriver", "gasolina", "gasolinera", "texaco", "puma", "uno ", "shell", "pemex", "estacionamiento", "peaje", "bus") to
                    listOf("transporte", "gasolina", "movilidad", "auto"),
                listOf("farmacia", "clinica", "hospital", "laboratorio", "medico", "doctor", "dental", "salud", "similares", "san nicolas") to
                    listOf("salud", "farmacia", "medico"),
                listOf("netflix", "spotify", "disney", "hbo", "youtube", "apple", "google one", "amazon prime", "icloud", "chatgpt") to
                    listOf("suscripcion", "entretenimiento", "streaming"),
                listOf("ferreteria", "lavanderia", "tintoreria", "agua", "luz", "energia", "internet", "claro", "tigo", "movistar", "telcel", "telmex", "hogar") to
                    listOf("hogar", "servicios", "casa"),
                listOf("cine", "cinemark", "cinepolis", "boletos", "bar ", "concierto") to
                    listOf("entretenimiento", "ocio"),
            )
        }

        for ((merchantKeys, catHints) in keywordToCategoryHints) {
            if (merchantKeys.any { norm.contains(it) }) {
                val matchedCat = eligible.firstOrNull { cat ->
                    val normCat = normalizeText(cat.name)
                    catHints.any { hint -> normCat.contains(hint) }
                }
                if (matchedCat != null) return matchedCat.name
            }
        }

        return eligible.firstOrNull { normalizeText(it.name).contains("compra") }?.name
            ?: eligible.first().name
    }

    fun formatBankSubtitle(
        bankHint: String,
        cardLastFour: String,
        matchedAccount: AccountEntity? = null,
    ): String {
        val parts = mutableListOf<String>()
        if (matchedAccount != null) {
            parts.add(matchedAccount.name)
        } else if (bankHint.isNotBlank()) {
            parts.add(bankHint)
        }
        val digits = cardLastFour.ifBlank { matchedAccount?.lastFourDigits.orEmpty() }
        if (digits.isNotBlank() && !parts.joinToString(" ").contains(digits)) {
            parts.add("··$digits")
        }
        return parts.joinToString(" ").ifBlank { "Cuenta por asignar" }
    }

    // --- Extraction helpers ---

    internal fun extractAmount(text: String): Double? {
        val match = amountWithCurrencyRegex.find(text)
            ?: amountAfterCurrencyWordRegex.find(text)
            ?: amountAfterVerbRegex.find(text)
            ?: return null
        return parseFlexibleNumber(match.groupValues[1])
    }

    internal fun parseFlexibleNumber(raw: String): Double? {
        val cleaned = raw.trim().replace(" ", "")
        if (cleaned.isEmpty()) return null
        val lastDot = cleaned.lastIndexOf('.')
        val lastComma = cleaned.lastIndexOf(',')

        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                if (lastDot > lastComma) {
                    // 1,234.56 -> comma is thousands
                    cleaned.replace(",", "")
                } else {
                    // 1.234,56 -> dot is thousands, comma is decimal
                    cleaned.replace(".", "").replace(",", ".")
                }
            }
            lastComma >= 0 -> {
                val digitsAfter = cleaned.length - lastComma - 1
                if (digitsAfter == 2 || digitsAfter == 1) {
                    cleaned.replace(",", ".")
                } else {
                    cleaned.replace(",", "")
                }
            }
            else -> cleaned
        }
        return normalized.toDoubleOrNull()
    }

    private fun extractLastFour(text: String): String {
        val match = lastFourRegex.find(text) ?: return ""
        return match.groupValues[1]
    }

    private fun extractCardTypeHint(normalizedText: String): String = when {
        normalizedText.contains("credito") || normalizedText.contains("credit") -> "crédito"
        normalizedText.contains("debito") || normalizedText.contains("debit") -> "débito"
        else -> ""
    }

    private fun extractBankHint(combined: String, title: String, source: DetectedNotificationSource): String {
        val norm = normalizeText(combined)
        val bankName = knownBanks.firstOrNull { (_, keywords) ->
            keywords.any { norm.contains(it) }
        }?.first.orEmpty()

        val cardType = extractCardTypeHint(norm)
        return when {
            bankName.isNotBlank() && cardType.isNotBlank() &&
                !bankName.equals("Visa", ignoreCase = true) &&
                !bankName.equals("Mastercard", ignoreCase = true) -> "$bankName, $cardType"
            bankName.isNotBlank() -> bankName
            (source == DetectedNotificationSource.SMS || source == DetectedNotificationSource.WHATSAPP) &&
                title.isNotBlank() &&
                title.length <= 28 &&
                !title.equals("WhatsApp", ignoreCase = true) &&
                !title.any { it.isDigit() } ->
                title
            cardType.isNotBlank() -> "Tarjeta de $cardType"
            else -> ""
        }
    }

    private fun extractMerchantName(
        title: String,
        body: String,
        source: DetectedNotificationSource,
        bankHint: String,
        txType: TransactionType,
    ): String {
        // 1. Try explicit patterns ("en LAVANDERIA BURBUJAS", "Comercio: PANADERIA LA ESPIGA", "at STARBUCKS")
        val combined = "$title\n$body"
        for (pattern in merchantExtractionPatterns) {
            val match = pattern.find(combined)
            if (match != null) {
                val candidate = cleanMerchantCandidate(match.groupValues[1], bankHint)
                if (candidate.length >= 2 && !isGenericMerchant(candidate)) {
                    return candidate
                }
            }
        }

        // 2. Fallback: try title if it isn't just the bank name, WhatsApp, or "Notificación de compra"
        if (title.isNotBlank() && source != DetectedNotificationSource.WHATSAPP) {
            val cleanedTitle = cleanMerchantCandidate(title, bankHint)
            if (cleanedTitle.length >= 2 && !isGenericMerchant(cleanedTitle)) {
                return cleanedTitle
            }
        }

        return when (txType) {
            TransactionType.INCOME -> if (bankHint.isNotBlank()) "Ingreso · $bankHint" else "Ingreso detectado"
            TransactionType.TRANSFER -> if (bankHint.isNotBlank()) "Transferencia · $bankHint" else "Transferencia detectada"
            TransactionType.EXPENSE -> if (bankHint.isNotBlank()) "Compra · $bankHint" else "Compra detectada"
        }
    }

    private fun cleanMerchantCandidate(raw: String, bankHint: String): String {
        var s = raw
            .replace(amountWithCurrencyRegex, " ")
            .replace(lastFourRegex, " ")
            .replace(Regex("""(?i)\b(compra|consumo|cargo|pago|aprobada|aprobado|notificaci[oó]n|aviso|alerta|realizada|realizado|sin contacto|con tarjeta|whatsapp|gmail)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', ':', '.', ',', ';', '·', '•', '|')

        if (bankHint.isNotBlank()) {
            val pureBank = bankHint.substringBefore(",").trim()
            if (s.equals(pureBank, ignoreCase = true)) return ""
        }
        if (s.length > 48) s = s.take(48).trim()
        return s
    }

    private fun isGenericMerchant(name: String): Boolean {
        val rawLower = name.trim().lowercase(Locale.ROOT)
        if (rawLower.startsWith("compra ·") ||
            rawLower.startsWith("ingreso ·") ||
            rawLower.startsWith("transferencia ·")
        ) {
            return true
        }
        val norm = normalizeText(name)
        if (norm.length < 3) return true
        val genericExact = setOf(
            "compra detectada",
            "compra",
            "ingreso detectado",
            "ingreso",
            "transferencia detectada",
            "transferencia",
            "notificacion",
            "alerta",
            "aviso",
            "banco",
            "whatsapp",
            "gmail",
            "mensajes",
            "tarjeta",
        )
        return norm in genericExact ||
            norm.startsWith("compra banco") ||
            norm.startsWith("ingreso banco") ||
            norm.startsWith("transferencia banco") ||
            norm.startsWith("compra tarjeta") ||
            norm.startsWith("ingreso tarjeta")
    }

    private fun chooseBetterMerchant(existing: String, incoming: String): String {
        val existingGeneric = isGenericMerchant(existing)
        val incomingGeneric = isGenericMerchant(incoming)
        return when {
            existingGeneric && !incomingGeneric -> incoming
            !existingGeneric && incomingGeneric -> existing
            incoming.length > existing.length && incoming.length <= 44 -> incoming
            else -> existing
        }
    }

    private fun chooseBetterBankHint(existing: String, incoming: String, cardTypeHint: String): String {
        if (existing.isBlank()) return incoming
        if (incoming.isBlank()) return existing
        val existingGeneric = existing.startsWith("Tarjeta", ignoreCase = true) ||
            existing.equals("Visa", ignoreCase = true) ||
            existing.equals("Mastercard", ignoreCase = true)
        val incomingGeneric = incoming.startsWith("Tarjeta", ignoreCase = true) ||
            incoming.equals("Visa", ignoreCase = true) ||
            incoming.equals("Mastercard", ignoreCase = true)
        return when {
            existingGeneric && !incomingGeneric -> incoming
            !existing.contains(",") && incoming.contains(",") -> incoming
            !existing.contains("crédito", ignoreCase = true) && !existing.contains("débito", ignoreCase = true) && cardTypeHint.isNotBlank() ->
                "$existing, $cardTypeHint"
            else -> existing
        }
    }

    internal fun merchantSimilarity(a: String, b: String): Double {
        val na = normalizeText(a)
        val nb = normalizeText(b)
        if (na.isBlank() || nb.isBlank()) return 0.0
        if (na == nb) return 1.0
        if (na.length >= 4 && nb.contains(na)) return 0.85
        if (nb.length >= 4 && na.contains(nb)) return 0.85

        val tokensA = na.split(" ").filter { it.length >= 3 && it !in stopWords }.toSet()
        val tokensB = nb.split(" ").filter { it.length >= 3 && it !in stopWords }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0

        val intersection = tokensA.intersect(tokensB).size
        val denom = min(tokensA.size, tokensB.size).coerceAtLeast(1)
        return intersection.toDouble() / denom.toDouble()
    }

    private val stopWords = setOf(
        "banco", "tarjeta", "compra", "pago", "de", "del", "la", "las", "los", "el", "en",
        "por", "con", "para", "una", "uno", "suc", "sucursal", "sv", "mx", "sa", "cv", "ltda",
    )

    internal fun normalizeText(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}
