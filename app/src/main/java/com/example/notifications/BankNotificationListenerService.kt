package com.example.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.local.FinanceDatabase
import com.example.data.model.DetectedNotificationSource
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.PendingDetectionStatus
import com.example.util.BankNotificationParser
import com.example.util.DeduplicationDecision
import com.example.widget.FinanRWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Listens to incoming notifications from Google Wallet, SMS apps, Email apps, and Bank apps
 * (using Android's NotificationListenerService — no SMS permissions required).
 *
 * Detected movements are NEVER auto-saved into accounts: they are deduplicated across sources
 * (Wallet + SMS + Email for the same purchase collapse into 1 enriched record) and queued in
 * Room under "Por confirmar" for user review.
 */
class BankNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotif = sbn ?: return
        if (statusBarNotif.isOngoing) return

        val notification = statusBarNotif.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val pkg = statusBarNotif.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val prefs = AutoDetectPreferencesManager.getPreferences(applicationContext)
        if (!prefs.enabled) return

        val classifiedSource = BankNotificationParser.classifySource(
            packageName = pkg,
            ownPackageName = applicationContext.packageName,
        ) ?: return
        if (!prefs.isSourceEnabled(classifiedSource)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val effectiveBody = buildString {
            val primary = if (bigText.length >= text.length) bigText else text
            val isSummaryOnly = primary.isBlank() ||
                Regex("""(?i)^\d+\s+(?:mensajes?|messages?)""").containsMatchIn(primary.trim())

            if (classifiedSource == DetectedNotificationSource.WHATSAPP && textLines.isNotEmpty() && isSummaryOnly) {
                append(textLines.last())
            } else if (primary.isNotBlank()) {
                append(primary)
                if (classifiedSource != DetectedNotificationSource.WHATSAPP && textLines.isNotEmpty()) {
                    val newestLine = textLines.last()
                    if (!primary.contains(newestLine, ignoreCase = true)) {
                        append("\n")
                        append(newestLine)
                    }
                }
            } else if (textLines.isNotEmpty()) {
                append(textLines.last())
            }

            if (subText.isNotBlank() && !contains(subText, ignoreCase = true)) {
                if (isNotEmpty()) append(" · ")
                append(subText)
            }
        }

        val postedAt = statusBarNotif.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val parsed = BankNotificationParser.parse(
            packageName = pkg,
            title = title,
            text = text,
            bigText = effectiveBody,
            postedAtMillis = postedAt,
            ownPackageName = applicationContext.packageName,
        ) ?: return

        serviceScope.launch {
            ingestMutex.withLock {
                runCatching {
                    val dao = FinanceDatabase.getInstance(applicationContext).financeDao()
                    val windowStart = postedAt - BankNotificationParser.DEDUP_WINDOW_MILLIS
                    val recentItems = dao.getRecentDetectedTransactionsSince(windowStart)
                    val accounts = dao.getAllAccountsOnce()
                    val categories = dao.getAllCategoriesOnce()
                    val merchantRules = dao.getAllMerchantRulesOnce()

                    when (
                        val decision = BankNotificationParser.evaluateDeduplication(
                            incoming = parsed,
                            recentItems = recentItems,
                            accounts = accounts,
                            categories = categories,
                            merchantRules = merchantRules,
                        )
                    ) {
                        is DeduplicationDecision.InsertNew -> {
                            val learnedRule = BankNotificationParser.findMatchingMerchantRule(
                                merchantName = parsed.merchantName,
                                rules = merchantRules,
                            )
                            val ruleAccountId = learnedRule?.accountId?.takeIf { id -> accounts.any { it.id == id } }
                            val matchedAccId = BankNotificationParser.matchAccountId(
                                accounts = accounts,
                                cardLastFour = parsed.cardLastFour,
                                bankHint = parsed.bankHint,
                                cardTypeHint = parsed.cardTypeHint,
                            ) ?: ruleAccountId
                            val suggestedCat = learnedRule?.categoryName?.takeIf { it.isNotBlank() }
                                ?: BankNotificationParser.suggestCategoryName(
                                    merchantName = parsed.merchantName,
                                    transactionType = parsed.transactionType,
                                    categories = categories,
                                )
                            val resolvedTitle = learnedRule?.preferredTitle?.takeIf { it.isNotBlank() }
                                ?: parsed.merchantName
                            val entity = PendingDetectedTransactionEntity(
                                merchantName = resolvedTitle,
                                amount = parsed.amount,
                                transactionType = parsed.transactionType.name,
                                bankHint = parsed.bankHint,
                                cardLastFour = parsed.cardLastFour,
                                matchedAccountId = matchedAccId,
                                suggestedCategory = suggestedCat,
                                detectedSources = DetectedNotificationSource.toCsv(listOf(parsed.source)),
                                rawTitle = parsed.rawTitle,
                                rawText = parsed.rawText,
                                sourcePackage = parsed.sourcePackage,
                                detectedAtMillis = parsed.detectedAtMillis,
                                status = PendingDetectionStatus.PENDING.name,
                            )
                            dao.insertPendingDetectedTransaction(entity)

                            // Prune processed items older than 7 days to keep DB lean
                            val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
                            dao.pruneProcessedDetectedTransactions(sevenDaysAgo)

                            val pendingCount = dao.countPendingDetectedTransactions()
                            AutoDetectPreferencesManager.notifyPendingDetected(
                                context = applicationContext,
                                pendingCount = pendingCount,
                                latestMerchant = entity.merchantName,
                                latestAmount = entity.amount,
                            )
                            FinanRWidgetProvider.requestUpdate(applicationContext)
                        }

                        is DeduplicationDecision.MergeIntoExisting -> {
                            // Consolidate WhatsApp + SMS + Email into the single existing pending record
                            dao.updatePendingDetectedTransaction(decision.mergedEntity)
                        }

                        is DeduplicationDecision.IgnoreAlreadyHandled -> {
                            // User already confirmed or dismissed this purchase; ignore late duplicate
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        // Shared mutex prevents millisecond race conditions when Google Wallet & SMS arrive simultaneously
        private val ingestMutex = Mutex()
    }
}
