package com.example

import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.CategoryEntity
import com.example.data.model.DetectedNotificationSource
import com.example.data.model.MerchantRuleEntity
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.PendingDetectionStatus
import com.example.data.model.TransactionType
import com.example.util.BankNotificationParser
import com.example.util.DeduplicationDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankNotificationParserTest {

    private val sampleAccounts = listOf(
        AccountEntity(
            id = 1L,
            name = "Cuscatlán Débito",
            type = AccountType.DEBIT.name,
            institution = "Banco Cuscatlán",
            lastFourDigits = "5678",
        ),
        AccountEntity(
            id = 2L,
            name = "Agrícola Crédito",
            type = AccountType.CREDIT.name,
            institution = "Banco Agrícola",
            lastFourDigits = "1234",
        ),
    )

    private val sampleCategories = listOf(
        CategoryEntity(id = 1L, name = "Comida", isIncome = false),
        CategoryEntity(id = 2L, name = "Hogar y Servicios", isIncome = false),
        CategoryEntity(id = 3L, name = "Compras", isIncome = false),
        CategoryEntity(id = 4L, name = "Salario", isIncome = true),
    )

    @Test
    fun parsesWhatsAppSmsAndEmailNotificationsAccurately() {
        val whatsapp = BankNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "Banco Agrícola (2 mensajes)",
            text = "Compra aprobada por $12.50 en SUPER SELECTOS con tarjeta de crédito terminada en 1234.",
            postedAtMillis = 1_700_000_000_000L,
        )
        assertNotNull(whatsapp)
        assertEquals(DetectedNotificationSource.WHATSAPP, whatsapp!!.source)
        assertEquals(12.50, whatsapp.amount, 0.001)
        assertTrue(whatsapp.merchantName.contains("SUPER SELECTOS", ignoreCase = true))
        assertEquals("1234", whatsapp.cardLastFour)
        assertTrue(whatsapp.bankHint.contains("Banco Agrícola"))
        assertEquals(TransactionType.EXPENSE, whatsapp.transactionType)

        val whatsappBusiness = BankNotificationParser.parse(
            packageName = "com.whatsapp.w4b",
            title = "Banco Cuscatlán",
            text = "Consumo realizado por $9.50 en LAVANDERIA BURBUJAS con tarjeta débito ****5678",
            postedAtMillis = 1_700_000_002_000L,
        )
        assertNotNull(whatsappBusiness)
        assertEquals(DetectedNotificationSource.WHATSAPP, whatsappBusiness!!.source)
        assertEquals(9.50, whatsappBusiness.amount, 0.001)
        assertEquals("5678", whatsappBusiness.cardLastFour)

        val sms = BankNotificationParser.parse(
            packageName = "com.google.android.apps.messaging",
            title = "Banco Agrícola",
            text = "Compra aprobada por $6.40 en PANADERIA LA ESPIGA con tarjeta de crédito terminada en 1234.",
            postedAtMillis = 1_700_000_005_000L,
        )
        assertNotNull(sms)
        assertEquals(DetectedNotificationSource.SMS, sms!!.source)
        assertEquals(6.40, sms.amount, 0.001)
        assertTrue(sms.merchantName.contains("PANADERIA LA ESPIGA", ignoreCase = true))
        assertEquals("1234", sms.cardLastFour)
        assertTrue(sms.bankHint.contains("Banco Agrícola"))

        val email = BankNotificationParser.parse(
            packageName = "com.google.android.gm",
            title = "Banco Promerica · Notificación de consumo",
            text = "Se ha realizado una compra por USD 18.75 en FERRETERIA EL MARTILLO.",
            postedAtMillis = 1_700_000_010_000L,
        )
        assertNotNull(email)
        assertEquals(DetectedNotificationSource.EMAIL, email!!.source)
        assertEquals(18.75, email.amount, 0.001)
        assertTrue(email.merchantName.contains("FERRETERIA EL MARTILLO", ignoreCase = true))
        assertTrue(email.bankHint.contains("Promerica"))
    }

    @Test
    fun ignoresGoogleWalletDirectBankAppsAndCasualPersonalWhatsAppChats() {
        val googleWallet = BankNotificationParser.parse(
            packageName = "com.google.android.apps.walletnfcrel",
            title = "LAVANDERIA BURBUJAS",
            text = "Pagaste $9.50 · Visa •••• 5678",
        )
        assertNull(googleWallet)

        val bankPush = BankNotificationParser.parse(
            packageName = "com.bancoagricola.bancamovil",
            title = "Banco Agrícola",
            text = "Compra aprobada por $25.00 en SUPER SELECTOS con tarjeta ****1234",
        )
        assertNull(bankPush)

        val personalChat1 = BankNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "Juan Pérez",
            text = "Hey compra $5 de pan porfa antes de venir",
        )
        assertNull(personalChat1)

        val personalChat2 = BankNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "Mamá",
            text = "Ya pagaste los $15 del almuerzo?",
        )
        assertNull(personalChat2)
    }

    @Test
    fun deduplicatesWhatsAppSmsAndEmailForSamePurchaseIntoSingleEnrichedRecord() {
        val t0 = 1_700_000_000_000L

        // 1. WhatsApp alert arrives first (has merchant & amount & formal wording, no card digits yet)
        val whatsapp = BankNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "Alertas",
            text = "Compra aprobada por $9.50 en LAVANDERIA BURBUJAS",
            postedAtMillis = t0,
        )!!
        val d1 = BankNotificationParser.evaluateDeduplication(whatsapp, emptyList(), sampleAccounts, sampleCategories)
        assertTrue(d1 is DeduplicationDecision.InsertNew)

        val savedPending = PendingDetectedTransactionEntity(
            id = 10L,
            merchantName = whatsapp.merchantName,
            amount = whatsapp.amount,
            transactionType = whatsapp.transactionType.name,
            bankHint = whatsapp.bankHint,
            cardLastFour = whatsapp.cardLastFour,
            matchedAccountId = null,
            suggestedCategory = "Hogar y Servicios",
            detectedSources = DetectedNotificationSource.toCsv(listOf(whatsapp.source)),
            rawTitle = whatsapp.rawTitle,
            rawText = whatsapp.rawText,
            sourcePackage = whatsapp.sourcePackage,
            detectedAtMillis = whatsapp.detectedAtMillis,
            status = PendingDetectionStatus.PENDING.name,
        )

        // 2. SMS arrives 8 seconds later (adds bank name + card last 4 digits -> merges & matches account!)
        val sms = BankNotificationParser.parse(
            packageName = "com.google.android.apps.messaging",
            title = "Banco Cuscatlán",
            text = "Compra aprobada por $9.50 en LAVANDERIA BURBUJAS con tarjeta débito terminada en 5678",
            postedAtMillis = t0 + 8_000L,
        )!!
        val d2 = BankNotificationParser.evaluateDeduplication(sms, listOf(savedPending), sampleAccounts, sampleCategories)
        assertTrue(d2 is DeduplicationDecision.MergeIntoExisting)
        val mergedAfterSms = (d2 as DeduplicationDecision.MergeIntoExisting).mergedEntity
        assertEquals("5678", mergedAfterSms.cardLastFour)
        assertEquals(1L, mergedAfterSms.matchedAccountId)
        assertEquals(
            listOf(DetectedNotificationSource.WHATSAPP, DetectedNotificationSource.SMS),
            mergedAfterSms.parsedSources,
        )

        // 3. Gmail arrives 4 minutes later -> merges into the SAME single record, zero duplicates!
        val email = BankNotificationParser.parse(
            packageName = "com.google.android.gm",
            title = "Aviso de compra Banco Cuscatlán",
            text = "Consumo por USD 9.50 en LAVANDERIA BURBUJAS con tarjeta ****5678",
            postedAtMillis = t0 + 4L * 60_000L,
        )!!
        val d3 = BankNotificationParser.evaluateDeduplication(email, listOf(mergedAfterSms), sampleAccounts, sampleCategories)
        assertTrue(d3 is DeduplicationDecision.MergeIntoExisting)
        val mergedAfterEmail = (d3 as DeduplicationDecision.MergeIntoExisting).mergedEntity
        assertEquals(
            listOf(
                DetectedNotificationSource.WHATSAPP,
                DetectedNotificationSource.SMS,
                DetectedNotificationSource.EMAIL,
            ),
            mergedAfterEmail.parsedSources,
        )
    }

    @Test
    fun ignoresLateEmailIfPurchaseWasAlreadyConfirmedOrDismissed() {
        val t0 = 1_700_000_000_000L
        val alreadyConfirmed = PendingDetectedTransactionEntity(
            id = 20L,
            merchantName = "PANADERIA LA ESPIGA",
            amount = 6.40,
            transactionType = TransactionType.EXPENSE.name,
            bankHint = "Banco Agrícola, crédito",
            cardLastFour = "1234",
            detectedSources = DetectedNotificationSource.WHATSAPP.name,
            detectedAtMillis = t0,
            status = PendingDetectionStatus.CONFIRMED.name,
        )

        val lateEmail = BankNotificationParser.parse(
            packageName = "com.google.android.gm",
            title = "Banco Agrícola",
            text = "Notificación de compra por $6.40 en PANADERIA LA ESPIGA tarjeta ****1234",
            postedAtMillis = t0 + 5L * 60_000L,
        )!!

        val decision = BankNotificationParser.evaluateDeduplication(
            incoming = lateEmail,
            recentItems = listOf(alreadyConfirmed),
            accounts = sampleAccounts,
            categories = sampleCategories,
        )
        assertTrue(decision is DeduplicationDecision.IgnoreAlreadyHandled)
    }

    @Test
    fun keepsDistinctPurchasesSeparateWhenCardDigitsDiffer() {
        val t0 = 1_700_000_000_000L
        val firstCardPurchase = PendingDetectedTransactionEntity(
            id = 30L,
            merchantName = "SUPER LA COSECHA",
            amount = 15.00,
            transactionType = TransactionType.EXPENSE.name,
            cardLastFour = "1234",
            detectedSources = DetectedNotificationSource.WHATSAPP.name,
            detectedAtMillis = t0,
            status = PendingDetectionStatus.PENDING.name,
        )

        val secondCardPurchase = BankNotificationParser.parse(
            packageName = "com.google.android.apps.messaging",
            title = "Banco Cuscatlán",
            text = "Compra aprobada por $15.00 en SUPER LA COSECHA con tarjeta terminada en 5678",
            postedAtMillis = t0 + 60_000L,
        )!!

        val decision = BankNotificationParser.evaluateDeduplication(
            incoming = secondCardPurchase,
            recentItems = listOf(firstCardPurchase),
            accounts = sampleAccounts,
            categories = sampleCategories,
        )
        assertTrue(decision is DeduplicationDecision.InsertNew)
    }

    @Test
    fun filtersOutOtpDeclinedAndPromoNotificationsAndDetectsIncome() {
        val otp = BankNotificationParser.parse(
            packageName = "com.google.android.apps.messaging",
            title = "Banco Agrícola",
            text = "Tu código de verificación OTP es 482910 para tu compra por $50.00",
        )
        assertNull(otp)

        val declined = BankNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "Banco Cuscatlán",
            text = "Compra rechazada por $40.00 en TIENDA X por saldo insuficiente.",
        )
        assertNull(declined)

        val income = BankNotificationParser.parse(
            packageName = "com.google.android.gm",
            title = "Banco Agrícola",
            text = "Recibiste un depósito de $350.00 en tu cuenta.",
        )
        assertNotNull(income)
        assertEquals(TransactionType.INCOME, income!!.transactionType)
        assertEquals(350.0, income.amount, 0.001)
    }

    @Test
    fun deduplicatesCrossSourceEvenWhenEmailAbbreviatesMerchantName() {
        val t0 = 1_700_000_000_000L
        val whatsappSaved = PendingDetectedTransactionEntity(
            id = 40L,
            merchantName = "Starbucks",
            amount = 5.25,
            transactionType = TransactionType.EXPENSE.name,
            bankHint = "Banco Cuscatlán",
            cardLastFour = "",
            detectedSources = DetectedNotificationSource.WHATSAPP.name,
            detectedAtMillis = t0,
            status = PendingDetectionStatus.PENDING.name,
        )

        val email = BankNotificationParser.parse(
            packageName = "com.google.android.gm",
            title = "Banco Cuscatlán · Aviso de consumo",
            text = "Compra aprobada por $5.25 en SBUX COFFEE #402 SV",
            postedAtMillis = t0 + 12L * 60_000L, // 12 minutes later
        )!!

        val decision = BankNotificationParser.evaluateDeduplication(
            incoming = email,
            recentItems = listOf(whatsappSaved),
            accounts = sampleAccounts,
            categories = sampleCategories,
        )
        assertTrue(decision is DeduplicationDecision.MergeIntoExisting)
        val merged = (decision as DeduplicationDecision.MergeIntoExisting).mergedEntity
        assertEquals(
            listOf(DetectedNotificationSource.WHATSAPP, DetectedNotificationSource.EMAIL),
            merged.parsedSources,
        )
    }

    @Test
    fun learnedMerchantRuleMatchesExactAndFuzzyMerchantsAndSkipsGenericLabels() {
        assertNull(BankNotificationParser.normalizeMerchantRuleKey("Compra detectada"))
        assertNull(BankNotificationParser.normalizeMerchantRuleKey("Compra · Banco Agrícola"))
        assertEquals("super selectos", BankNotificationParser.normalizeMerchantRuleKey("SUPER SELECTOS"))

        val rules = listOf(
            MerchantRuleEntity(
                normalizedKey = "super selectos",
                displayMerchant = "SUPER SELECTOS",
                preferredTitle = "Supermercado Selectos",
                accountId = 2L,
                categoryName = "Supermercado",
                useCount = 4,
            ),
            MerchantRuleEntity(
                normalizedKey = "lavanderia burbujas",
                displayMerchant = "LAVANDERIA BURBUJAS",
                preferredTitle = "Lavandería",
                accountId = 1L,
                categoryName = "Hogar y Servicios",
                useCount = 2,
            ),
        )

        val exactMatch = BankNotificationParser.findMatchingMerchantRule("SUPER SELECTOS", rules)
        assertNotNull(exactMatch)
        assertEquals("Supermercado Selectos", exactMatch!!.preferredTitle)
        assertEquals(2L, exactMatch.accountId)

        val fuzzyMatch = BankNotificationParser.findMatchingMerchantRule("SUPER SELECTOS MERLIOT SV", rules)
        assertNotNull(fuzzyMatch)
        assertEquals("Supermercado", fuzzyMatch!!.categoryName)

        val unrelated = BankNotificationParser.findMatchingMerchantRule("FARMACIA SAN NICOLAS", rules)
        assertNull(unrelated)
    }
}
