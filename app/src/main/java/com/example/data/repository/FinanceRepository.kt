package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.backup.FinanceBackupSnapshot
import com.example.data.local.FinanceDatabase
import com.example.data.local.InitialDataSeeder
import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.CategoryEntity
import com.example.data.model.GoalContributionEntity
import com.example.data.model.GoalContributionFundingMode
import com.example.data.model.InstallmentPlanEntity
import com.example.data.model.MerchantRuleEntity
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.PendingDetectionStatus
import com.example.data.model.SavingsGoalEntity
import com.example.data.model.ScheduledPaymentEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.notifications.PaymentNotificationManager
import com.example.util.BankNotificationParser
import com.example.util.DateMath
import com.example.util.PlannedContributionDraft
import kotlinx.coroutines.flow.Flow
import kotlin.math.max

class FinanceRepository(private val database: FinanceDatabase) {
    private val dao = database.financeDao()

    val accounts: Flow<List<AccountEntity>> = dao.observeAccounts()
    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val installmentPlans: Flow<List<InstallmentPlanEntity>> = dao.observeInstallmentPlans()
    val scheduledPayments: Flow<List<ScheduledPaymentEntity>> = dao.observeScheduledPayments()
    val categories: Flow<List<CategoryEntity>> = dao.observeCategories()
    val savingsGoals: Flow<List<SavingsGoalEntity>> = dao.observeSavingsGoals()
    val goalContributions: Flow<List<GoalContributionEntity>> = dao.observeGoalContributions()
    val pendingDetectedTransactions: Flow<List<PendingDetectedTransactionEntity>> =
        dao.observePendingDetectedTransactions()
    val merchantRules: Flow<List<MerchantRuleEntity>> = dao.observeMerchantRules()

    suspend fun ensureSeeded(context: Context) {
        InitialDataSeeder.seedIfNeeded(context, database)
    }

    suspend fun saveAccount(account: AccountEntity): Long {
        return dao.insertAccount(account)
    }

    suspend fun updateAccount(account: AccountEntity) {
        dao.updateAccount(account)
    }

    suspend fun saveLoanWithDisbursement(
        loan: AccountEntity,
        applyDisbursementNow: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
    ): Long {
        return database.withTransaction {
            val loanId = dao.insertAccount(loan)
            val linkedId = loan.linkedAccountId
            val amount = if (loan.originalPrincipal > 0.0) loan.originalPrincipal else loan.balance

            if (applyDisbursementNow && linkedId != null && amount > 0.0) {
                val linkedAccount = dao.getAccountById(linkedId)
                if (linkedAccount != null) {
                    when (loan.accountType) {
                        AccountType.BANK_LOAN -> {
                            val newLinkedBalance = computeTransferDestinationBalance(
                                currentBalance = linkedAccount.balance,
                                accountType = linkedAccount.accountType,
                                amount = amount,
                            )
                            dao.updateAccount(linkedAccount.copy(balance = newLinkedBalance))
                            dao.insertTransaction(
                                TransactionEntity(
                                    title = "Desembolso · ${loan.name}",
                                    amount = amount,
                                    type = TransactionType.TRANSFER.name,
                                    category = "Desembolso de Préstamo",
                                    accountId = loanId,
                                    destinationAccountId = linkedAccount.id,
                                    dateMillis = dateMillis,
                                    note = "Desembolso de préstamo bancario en ${linkedAccount.name}",
                                )
                            )
                        }

                        AccountType.LENT_LOAN -> {
                            val newLinkedBalance = computeTransferSourceBalance(
                                currentBalance = linkedAccount.balance,
                                accountType = linkedAccount.accountType,
                                amount = amount,
                            )
                            dao.updateAccount(linkedAccount.copy(balance = newLinkedBalance))
                            dao.insertTransaction(
                                TransactionEntity(
                                    title = "Desembolso · ${loan.name}",
                                    amount = amount,
                                    type = TransactionType.TRANSFER.name,
                                    category = "Desembolso de Préstamo",
                                    accountId = linkedAccount.id,
                                    destinationAccountId = loanId,
                                    dateMillis = dateMillis,
                                    note = buildString {
                                        append("Préstamo realizado desde ${linkedAccount.name}")
                                        if (loan.counterpartyName.isNotBlank()) {
                                            append(" a ${loan.counterpartyName}")
                                        }
                                    },
                                )
                            )
                        }

                        else -> Unit
                    }
                }
            }
            loanId
        }
    }

    suspend fun deleteAccount(accountId: Long) {
        database.withTransaction {
            dao.deleteScheduledForAccount(accountId)
            dao.deleteInstallmentsForAccount(accountId)
            dao.deleteTransactionsForAccount(accountId)
            dao.deleteAccountById(accountId)
        }
    }

    suspend fun recordIncomeOrExpense(
        title: String,
        amount: Double,
        type: TransactionType,
        categoryName: String,
        accountId: Long,
        dateMillis: Long,
        note: String,
    ) {
        require(amount > 0.0) { "El monto debe ser mayor a cero" }
        database.withTransaction {
            val account = dao.getAccountById(accountId)
                ?: error("Cuenta no encontrada")
            val updatedBalance = computeNewBalanceForSingle(
                currentBalance = account.balance,
                accountType = account.accountType,
                transactionType = type,
                amount = amount,
            )
            dao.updateAccount(account.copy(balance = updatedBalance))
            dao.insertTransaction(
                TransactionEntity(
                    title = title.trim(),
                    amount = amount,
                    type = type.name,
                    category = categoryName.trim().ifEmpty { "Otros" },
                    accountId = accountId,
                    dateMillis = dateMillis,
                    note = note.trim(),
                )
            )
        }
    }

    suspend fun recordTransfer(
        title: String,
        amount: Double,
        fromAccountId: Long,
        toAccountId: Long,
        dateMillis: Long,
        note: String,
        categoryOverride: String? = null,
    ) {
        require(amount > 0.0) { "El monto debe ser mayor a cero" }
        require(fromAccountId != toAccountId) { "Selecciona dos cuentas diferentes" }
        database.withTransaction {
            val source = dao.getAccountById(fromAccountId)
                ?: error("Cuenta de origen no encontrada")
            val destination = dao.getAccountById(toAccountId)
                ?: error("Cuenta de destino no encontrada")

            val newSourceBalance = computeTransferSourceBalance(source.balance, source.accountType, amount)
            val newDestBalance = computeTransferDestinationBalance(destination.balance, destination.accountType, amount)

            dao.updateAccount(source.copy(balance = newSourceBalance))
            dao.updateAccount(destination.copy(balance = newDestBalance))

            val resolvedCategory = categoryOverride ?: when {
                destination.accountType == AccountType.CREDIT -> "Pago de Tarjeta"
                destination.accountType == AccountType.BANK_LOAN -> "Pago de Préstamo"
                source.accountType == AccountType.LENT_LOAN -> "Cobro de Préstamo"
                else -> "Transferencia"
            }

            dao.insertTransaction(
                TransactionEntity(
                    title = title.trim().ifEmpty { "${source.name} → ${destination.name}" },
                    amount = amount,
                    type = TransactionType.TRANSFER.name,
                    category = resolvedCategory,
                    accountId = fromAccountId,
                    destinationAccountId = toAccountId,
                    dateMillis = dateMillis,
                    note = note.trim(),
                )
            )
        }
    }

    suspend fun recordInstallmentPurchase(
        creditCardId: Long,
        description: String,
        totalAmount: Double,
        totalMonths: Int,
        categoryName: String,
        startDateMillis: Long,
        note: String,
    ) {
        require(totalAmount > 0.0) { "El monto debe ser mayor a cero" }
        require(totalMonths >= 2) { "Los meses sin intereses deben ser al menos 2" }
        database.withTransaction {
            val card = dao.getAccountById(creditCardId)
                ?: error("Tarjeta de crédito no encontrada")
            require(card.accountType == AccountType.CREDIT) {
                "Las compras a meses sin intereses requieren una tarjeta de crédito"
            }

            val resolvedCategory = categoryName.trim().ifEmpty { "Compras" }
            val monthlyAmount = totalAmount / totalMonths.toDouble()
            val planId = dao.insertInstallmentPlan(
                InstallmentPlanEntity(
                    creditCardAccountId = creditCardId,
                    description = description.trim(),
                    totalAmount = totalAmount,
                    totalMonths = totalMonths,
                    paidMonths = 0,
                    monthlyAmount = monthlyAmount,
                    category = resolvedCategory,
                    startDateMillis = startDateMillis,
                )
            )
            dao.updateAccount(card.copy(balance = card.balance + totalAmount))

            dao.insertTransaction(
                TransactionEntity(
                    title = "${description.trim()} (${totalMonths} MSI)",
                    amount = totalAmount,
                    type = TransactionType.EXPENSE.name,
                    category = resolvedCategory,
                    accountId = creditCardId,
                    dateMillis = startDateMillis,
                    note = note.trim().ifEmpty { "Compra a $totalMonths meses sin intereses" },
                    installmentPlanId = planId,
                )
            )
        }
    }

    suspend fun payInstallmentMonth(
        planId: Long,
        fromAccountId: Long,
        dateMillis: Long = System.currentTimeMillis(),
    ) {
        database.withTransaction {
            val plan = dao.getInstallmentPlanById(planId) ?: error("Plan MSI no encontrado")
            if (plan.isCompleted) return@withTransaction
            val source = dao.getAccountById(fromAccountId) ?: error("Cuenta de pago no encontrada")
            val card = dao.getAccountById(plan.creditCardAccountId) ?: error("Tarjeta no encontrada")

            val payAmount = plan.monthlyAmount.coerceAtMost(plan.remainingAmount)
            val newSourceBalance = computeTransferSourceBalance(source.balance, source.accountType, payAmount)
            val newCardBalance = max(0.0, card.balance - payAmount)

            dao.updateAccount(source.copy(balance = newSourceBalance))
            dao.updateAccount(card.copy(balance = newCardBalance))

            val nextPaidMonths = (plan.paidMonths + 1).coerceAtMost(plan.totalMonths)
            dao.updateInstallmentPlan(plan.copy(paidMonths = nextPaidMonths))

            dao.insertTransaction(
                TransactionEntity(
                    title = "Cuota $nextPaidMonths/${plan.totalMonths} · ${plan.description}",
                    amount = payAmount,
                    type = TransactionType.TRANSFER.name,
                    category = "Pago de Tarjeta",
                    accountId = fromAccountId,
                    destinationAccountId = card.id,
                    dateMillis = dateMillis,
                    note = "Pago de mensualidad MSI a ${card.name}",
                    installmentPlanId = plan.id,
                )
            )
        }
    }

    suspend fun cleanupOrphanedInstallmentPlans(): Int {
        return dao.deleteOrphanedInstallmentPlans()
    }

    suspend fun deleteInstallmentPlan(planId: Long) {
        database.withTransaction {
            val linkedTxs = dao.getTransactionsByInstallmentPlanId(planId)
            // Revert monthly TRANSFER payments first, then the original EXPENSE purchase,
            // so credit card balances never clamp prematurely at 0.0.
            val orderedTxs = linkedTxs.sortedBy { if (it.transactionType == TransactionType.TRANSFER) 0 else 1 }
            orderedTxs.forEach { tx ->
                revertTransactionBalancesOnly(tx)
                dao.deleteTransactionById(tx.id)
            }
            dao.deleteInstallmentPlanById(planId)
        }
    }

    suspend fun deleteTransactionWithRollback(transactionId: Long) {
        database.withTransaction {
            val tx = dao.getTransactionById(transactionId) ?: return@withTransaction
            val planId = tx.installmentPlanId
            if (planId != null && tx.transactionType == TransactionType.EXPENSE) {
                // Deleting the original MSI purchase removes the entire installment plan and any linked payments.
                val linkedTxs = dao.getTransactionsByInstallmentPlanId(planId)
                val orderedTxs = linkedTxs.sortedBy { if (it.transactionType == TransactionType.TRANSFER) 0 else 1 }
                orderedTxs.forEach { linked ->
                    revertTransactionBalancesOnly(linked)
                    dao.deleteTransactionById(linked.id)
                }
                if (linkedTxs.none { it.id == tx.id }) {
                    revertTransactionBalancesOnly(tx)
                    dao.deleteTransactionById(tx.id)
                }
                dao.deleteInstallmentPlanById(planId)
                return@withTransaction
            }

            revertTransactionBalancesOnly(tx)
            dao.deleteTransactionById(transactionId)

            if (planId != null && tx.transactionType == TransactionType.TRANSFER) {
                // Deleting a monthly MSI quota payment rolls back paidMonths on the plan.
                val plan = dao.getInstallmentPlanById(planId)
                if (plan != null && plan.paidMonths > 0) {
                    dao.updateInstallmentPlan(plan.copy(paidMonths = max(0, plan.paidMonths - 1)))
                }
            }
        }
    }

    suspend fun updateIncomeOrExpense(
        transactionId: Long,
        title: String,
        amount: Double,
        type: TransactionType,
        categoryName: String,
        accountId: Long,
        dateMillis: Long,
        note: String,
    ) {
        require(amount > 0.0) { "El monto debe ser mayor a cero" }
        require(type == TransactionType.INCOME || type == TransactionType.EXPENSE) {
            "Tipo de movimiento inválido"
        }
        database.withTransaction {
            val oldTx = dao.getTransactionById(transactionId) ?: error("Movimiento no encontrado")
            val pendingBalances = mutableMapOf<Long, Pair<AccountEntity, Double>>()

            // Clean up any old MSI link cleanly before applying the edited movement
            handleOldMsiOnModeChange(oldTx, newIsMsiPurchase = false, keepPlanId = null, pendingBalances = pendingBalances)
            applyBalanceRevertRaw(oldTx, pendingBalances)

            val targetAcc = loadPendingAccount(accountId, pendingBalances) ?: error("Cuenta no encontrada")
            val currentBal = pendingBalances[accountId]?.second ?: targetAcc.balance
            val newBal = currentBal + singleDelta(targetAcc.accountType, type, amount)
            pendingBalances[accountId] = targetAcc to newBal

            flushPendingBalances(pendingBalances)

            dao.updateTransaction(
                oldTx.copy(
                    title = title.trim(),
                    amount = amount,
                    type = type.name,
                    category = categoryName.trim().ifEmpty { "Otros" },
                    accountId = accountId,
                    destinationAccountId = null,
                    dateMillis = dateMillis,
                    note = note.trim(),
                    installmentPlanId = null,
                )
            )
        }
    }

    suspend fun updateTransfer(
        transactionId: Long,
        title: String,
        amount: Double,
        fromAccountId: Long,
        toAccountId: Long,
        dateMillis: Long,
        note: String,
    ) {
        require(amount > 0.0) { "El monto debe ser mayor a cero" }
        require(fromAccountId != toAccountId) { "Selecciona dos cuentas diferentes" }
        database.withTransaction {
            val oldTx = dao.getTransactionById(transactionId) ?: error("Movimiento no encontrado")
            val pendingBalances = mutableMapOf<Long, Pair<AccountEntity, Double>>()

            val existingPlan = oldTx.installmentPlanId?.let { dao.getInstallmentPlanById(it) }
            val keepPlanId = if (
                oldTx.transactionType == TransactionType.TRANSFER &&
                existingPlan != null &&
                existingPlan.creditCardAccountId == toAccountId
            ) {
                existingPlan.id
            } else {
                null
            }

            handleOldMsiOnModeChange(oldTx, newIsMsiPurchase = false, keepPlanId = keepPlanId, pendingBalances = pendingBalances)
            applyBalanceRevertRaw(oldTx, pendingBalances)

            val source = loadPendingAccount(fromAccountId, pendingBalances) ?: error("Cuenta de origen no encontrada")
            val dest = loadPendingAccount(toAccountId, pendingBalances) ?: error("Cuenta de destino no encontrada")

            val srcBal = pendingBalances[fromAccountId]?.second ?: source.balance
            pendingBalances[fromAccountId] = source to (srcBal + transferSourceDelta(source.accountType, amount))

            val dstBal = pendingBalances[toAccountId]?.second ?: dest.balance
            pendingBalances[toAccountId] = dest to (dstBal + transferDestinationDelta(dest.accountType, amount))

            flushPendingBalances(pendingBalances)

            val resolvedCategory = when {
                oldTx.transactionType == TransactionType.TRANSFER &&
                    oldTx.categoryLabel.equals("Desembolso de Préstamo", ignoreCase = true) ->
                    "Desembolso de Préstamo"
                dest.accountType == AccountType.CREDIT -> "Pago de Tarjeta"
                dest.accountType == AccountType.BANK_LOAN -> "Pago de Préstamo"
                source.accountType == AccountType.LENT_LOAN -> "Cobro de Préstamo"
                else -> "Transferencia"
            }

            dao.updateTransaction(
                oldTx.copy(
                    title = title.trim().ifEmpty { "${source.name} → ${dest.name}" },
                    amount = amount,
                    type = TransactionType.TRANSFER.name,
                    category = resolvedCategory,
                    accountId = fromAccountId,
                    destinationAccountId = toAccountId,
                    dateMillis = dateMillis,
                    note = note.trim(),
                    installmentPlanId = keepPlanId,
                )
            )
        }
    }

    suspend fun updateInstallmentPurchase(
        transactionId: Long,
        creditCardId: Long,
        description: String,
        totalAmount: Double,
        totalMonths: Int,
        categoryName: String,
        startDateMillis: Long,
        note: String,
    ) {
        require(totalAmount > 0.0) { "El monto debe ser mayor a cero" }
        require(totalMonths >= 2) { "Los meses sin intereses deben ser al menos 2" }
        database.withTransaction {
            val oldTx = dao.getTransactionById(transactionId) ?: error("Movimiento no encontrado")
            val pendingBalances = mutableMapOf<Long, Pair<AccountEntity, Double>>()

            val card = loadPendingAccount(creditCardId, pendingBalances)
                ?: error("Tarjeta de crédito no encontrada")
            require(card.accountType == AccountType.CREDIT) {
                "Las compras a meses sin intereses requieren una tarjeta de crédito"
            }

            val oldPlan = oldTx.installmentPlanId?.let { dao.getInstallmentPlanById(it) }
            val isUpdatingExistingMsi = oldPlan != null && oldTx.transactionType == TransactionType.EXPENSE

            if (!isUpdatingExistingMsi) {
                handleOldMsiOnModeChange(oldTx, newIsMsiPurchase = true, keepPlanId = null, pendingBalances = pendingBalances)
            }
            applyBalanceRevertRaw(oldTx, pendingBalances)

            val cardBal = pendingBalances[creditCardId]?.second ?: card.balance
            pendingBalances[creditCardId] = card to (cardBal + singleDelta(card.accountType, TransactionType.EXPENSE, totalAmount))
            flushPendingBalances(pendingBalances)

            val cleanDesc = description.trim()
            val resolvedCategory = categoryName.trim().ifEmpty { "Compras" }
            val monthlyAmount = totalAmount / totalMonths.toDouble()

            val finalPlanId = if (isUpdatingExistingMsi && oldPlan != null) {
                dao.updateInstallmentPlan(
                    oldPlan.copy(
                        creditCardAccountId = creditCardId,
                        description = cleanDesc,
                        totalAmount = totalAmount,
                        totalMonths = totalMonths,
                        paidMonths = oldPlan.paidMonths.coerceAtMost(totalMonths),
                        monthlyAmount = monthlyAmount,
                        category = resolvedCategory,
                        startDateMillis = startDateMillis,
                    )
                )
                oldPlan.id
            } else {
                dao.insertInstallmentPlan(
                    InstallmentPlanEntity(
                        creditCardAccountId = creditCardId,
                        description = cleanDesc,
                        totalAmount = totalAmount,
                        totalMonths = totalMonths,
                        paidMonths = 0,
                        monthlyAmount = monthlyAmount,
                        category = resolvedCategory,
                        startDateMillis = startDateMillis,
                    )
                )
            }

            dao.updateTransaction(
                oldTx.copy(
                    title = "$cleanDesc (${totalMonths} MSI)",
                    amount = totalAmount,
                    type = TransactionType.EXPENSE.name,
                    category = resolvedCategory,
                    accountId = creditCardId,
                    destinationAccountId = null,
                    dateMillis = startDateMillis,
                    note = note.trim().ifEmpty { "Compra a $totalMonths meses sin intereses" },
                    installmentPlanId = finalPlanId,
                )
            )
        }
    }

    private suspend fun handleOldMsiOnModeChange(
        oldTx: TransactionEntity,
        newIsMsiPurchase: Boolean,
        keepPlanId: Long?,
        pendingBalances: MutableMap<Long, Pair<AccountEntity, Double>>,
    ) {
        val oldPlanId = oldTx.installmentPlanId ?: return
        if (keepPlanId == oldPlanId) return

        if (oldTx.transactionType == TransactionType.EXPENSE && !newIsMsiPurchase) {
            // Converting an MSI purchase into a regular non-MSI movement:
            // revert & delete any linked monthly MSI transfers, then delete the old plan.
            val linkedTransfers = dao.getTransactionsByInstallmentPlanId(oldPlanId)
                .filter { it.id != oldTx.id }
            linkedTransfers.forEach { linked ->
                applyBalanceRevertRaw(linked, pendingBalances)
                dao.deleteTransactionById(linked.id)
            }
            dao.deleteInstallmentPlanById(oldPlanId)
        } else if (oldTx.transactionType == TransactionType.TRANSFER) {
            // Detaching or converting a monthly MSI quota payment rolls back paidMonths.
            val plan = dao.getInstallmentPlanById(oldPlanId)
            if (plan != null && plan.paidMonths > 0) {
                dao.updateInstallmentPlan(plan.copy(paidMonths = max(0, plan.paidMonths - 1)))
            }
        }
    }

    private suspend fun loadPendingAccount(
        accountId: Long,
        pendingBalances: MutableMap<Long, Pair<AccountEntity, Double>>,
    ): AccountEntity? {
        val cached = pendingBalances[accountId]
        if (cached != null) return cached.first
        val fetched = dao.getAccountById(accountId) ?: return null
        pendingBalances[accountId] = fetched to fetched.balance
        return fetched
    }

    private suspend fun applyBalanceRevertRaw(
        tx: TransactionEntity,
        pendingBalances: MutableMap<Long, Pair<AccountEntity, Double>>,
    ) {
        when (tx.transactionType) {
            TransactionType.INCOME, TransactionType.EXPENSE -> {
                val acc = loadPendingAccount(tx.accountId, pendingBalances) ?: return
                val bal = pendingBalances[tx.accountId]?.second ?: acc.balance
                pendingBalances[tx.accountId] = acc to (bal - singleDelta(acc.accountType, tx.transactionType, tx.amount))
            }
            TransactionType.TRANSFER -> {
                val src = loadPendingAccount(tx.accountId, pendingBalances)
                if (src != null) {
                    val srcBal = pendingBalances[tx.accountId]?.second ?: src.balance
                    pendingBalances[tx.accountId] = src to (srcBal - transferSourceDelta(src.accountType, tx.amount))
                }
                val dstId = tx.destinationAccountId
                if (dstId != null) {
                    val dst = loadPendingAccount(dstId, pendingBalances)
                    if (dst != null) {
                        val dstBal = pendingBalances[dstId]?.second ?: dst.balance
                        pendingBalances[dstId] = dst to (dstBal - transferDestinationDelta(dst.accountType, tx.amount))
                    }
                }
            }
        }
    }

    private suspend fun flushPendingBalances(
        pendingBalances: Map<Long, Pair<AccountEntity, Double>>,
    ) {
        pendingBalances.values.forEach { (account, rawBalance) ->
            val finalBalance = when (account.accountType) {
                AccountType.CREDIT, AccountType.BANK_LOAN, AccountType.LENT_LOAN -> max(0.0, rawBalance)
                AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH -> rawBalance
            }
            dao.updateAccount(account.copy(balance = finalBalance))
        }
    }

    private fun singleDelta(
        accountType: AccountType,
        transactionType: TransactionType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN, AccountType.LENT_LOAN ->
            if (transactionType == TransactionType.EXPENSE) amount else -amount
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH ->
            if (transactionType == TransactionType.INCOME) amount else -amount
    }

    private fun transferSourceDelta(accountType: AccountType, amount: Double): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN -> amount
        AccountType.LENT_LOAN, AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH -> -amount
    }

    private fun transferDestinationDelta(accountType: AccountType, amount: Double): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN -> -amount
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH, AccountType.LENT_LOAN -> amount
    }

    private suspend fun revertTransactionBalancesOnly(tx: TransactionEntity) {
        when (tx.transactionType) {
            TransactionType.INCOME, TransactionType.EXPENSE -> {
                val account = dao.getAccountById(tx.accountId)
                if (account != null) {
                    val reverted = revertSingleBalance(
                        currentBalance = account.balance,
                        accountType = account.accountType,
                        transactionType = tx.transactionType,
                        amount = tx.amount,
                    )
                    dao.updateAccount(account.copy(balance = reverted))
                }
            }
            TransactionType.TRANSFER -> {
                val source = dao.getAccountById(tx.accountId)
                val dest = tx.destinationAccountId?.let { dao.getAccountById(it) }
                if (source != null) {
                    val revertedSource = revertTransferSourceBalance(source.balance, source.accountType, tx.amount)
                    dao.updateAccount(source.copy(balance = revertedSource))
                }
                if (dest != null) {
                    val revertedDest = revertTransferDestinationBalance(dest.balance, dest.accountType, tx.amount)
                    dao.updateAccount(dest.copy(balance = revertedDest))
                }
            }
        }
    }

    suspend fun saveScheduledPayment(payment: ScheduledPaymentEntity): Long {
        return dao.insertScheduledPayment(payment)
    }

    suspend fun toggleScheduledPayment(payment: ScheduledPaymentEntity) {
        dao.updateScheduledPayment(payment.copy(isActive = !payment.isActive))
    }

    suspend fun deleteScheduledPayment(payment: ScheduledPaymentEntity) {
        dao.deleteScheduledPayment(payment)
    }

    suspend fun executeScheduledPaymentNow(
        payment: ScheduledPaymentEntity,
        paidAtMillis: Long = System.currentTimeMillis(),
    ) {
        database.withTransaction {
            val account = dao.getAccountById(payment.accountId)
                ?: error("Cuenta asociada no encontrada")
            val txType = if (payment.recurringKind.isIncome) TransactionType.INCOME else TransactionType.EXPENSE
            val newBalance = computeNewBalanceForSingle(
                currentBalance = account.balance,
                accountType = account.accountType,
                transactionType = txType,
                amount = payment.amount,
            )
            dao.updateAccount(account.copy(balance = newBalance))
            dao.insertTransaction(
                TransactionEntity(
                    title = payment.name,
                    amount = payment.amount,
                    type = txType.name,
                    category = payment.categoryLabel,
                    accountId = payment.accountId,
                    dateMillis = paidAtMillis,
                    note = "${payment.recurringKind.labelEs} · ${payment.recurrenceFrequency.labelEs}",
                    scheduledPaymentId = payment.id,
                )
            )
            val isOneTime = payment.recurringKind.isOneTime || payment.recurrenceFrequency.isOneTime
            if (isOneTime) {
                dao.updateScheduledPayment(payment.copy(isActive = false))
            } else {
                val nextDate = DateMath.advanceDate(payment.nextDueDateMillis, payment.recurrenceFrequency)
                dao.updateScheduledPayment(payment.copy(nextDueDateMillis = nextDate))
            }
        }
    }

    // --- Categories & Budgets ---

    suspend fun saveCategory(category: CategoryEntity): Long {
        val cleanName = category.name.trim()
        require(cleanName.isNotEmpty()) { "Ingresa un nombre para la categoría" }
        val existingByName = dao.getCategoryByName(cleanName)
        if (existingByName != null && existingByName.id != category.id) {
            error("Ya existe una categoría llamada \"$cleanName\"")
        }
        return if (category.id == 0L) {
            dao.insertCategory(category.copy(name = cleanName))
        } else {
            dao.updateCategory(category.copy(name = cleanName))
            category.id
        }
    }

    suspend fun updateCategoryBudget(categoryId: Long, monthlyBudget: Double) {
        require(monthlyBudget >= 0.0) { "El presupuesto no puede ser negativo" }
        dao.updateCategoryBudget(categoryId, monthlyBudget)
    }

    suspend fun deleteCategory(categoryId: Long) {
        dao.deleteCategoryById(categoryId)
    }

    // --- Savings Goals & Contributions ---

    suspend fun saveSavingsGoalWithSchedule(
        goal: SavingsGoalEntity,
        drafts: List<PlannedContributionDraft>,
    ): Long {
        val cleanName = goal.name.trim()
        require(cleanName.isNotEmpty()) { "Ingresa un nombre para la meta" }
        val account = dao.getAccountById(goal.accountId)
            ?: error("Selecciona una cuenta válida para guardar el ahorro")
        require(account.accountType.isLiquidAsset) {
            "Selecciona una cuenta de ahorro, débito o efectivo"
        }

        val normalizedStart = goal.startDateMillis?.let { DateMath.startOfDay(it) + 43_200_000L }
        val normalizedEnd = goal.endDateMillis?.let { DateMath.startOfDay(it) + 43_200_000L }
        if (normalizedStart != null && normalizedEnd != null) {
            require(normalizedEnd >= normalizedStart) {
                "La fecha final debe ser igual o posterior a la fecha de inicio"
            }
        }

        val computedTarget = if (goal.targetAmount > 0.0) {
            goal.targetAmount
        } else {
            drafts.sumOf { if (it.isPaid && it.paidAmount > 0.0) it.paidAmount else max(0.0, it.plannedAmount) }
        }

        return database.withTransaction {
            val cleanGoal = goal.copy(
                name = cleanName,
                targetAmount = max(0.0, computedTarget),
                startDateMillis = normalizedStart,
                endDateMillis = normalizedEnd,
                notes = goal.notes.trim(),
            )
            val goalId = if (cleanGoal.id == 0L) {
                dao.insertSavingsGoal(cleanGoal)
            } else {
                dao.updateSavingsGoal(cleanGoal)
                cleanGoal.id
            }

            if (cleanGoal.id == 0L) {
                val entities = drafts.map { d ->
                    GoalContributionEntity(
                        goalId = goalId,
                        scheduledDateMillis = DateMath.startOfDay(d.scheduledDateMillis) + 43_200_000L,
                        plannedAmount = max(0.0, d.plannedAmount),
                        isPaid = d.isPaid,
                        paidAmount = if (d.isPaid) max(0.0, d.paidAmount) else 0.0,
                        paidDateMillis = d.paidDateMillis,
                        linkedTransactionId = d.linkedTransactionId,
                        note = d.note.trim(),
                    )
                }
                if (entities.isNotEmpty()) {
                    dao.insertGoalContributions(entities)
                }
            } else {
                // Preserve paid contributions intact; replace pending ones with the updated schedule drafts
                dao.deletePendingContributionsForGoal(goalId)
                val pendingEntities = drafts.filter { !it.isPaid }.map { d ->
                    GoalContributionEntity(
                        id = 0L,
                        goalId = goalId,
                        scheduledDateMillis = DateMath.startOfDay(d.scheduledDateMillis) + 43_200_000L,
                        plannedAmount = max(0.0, d.plannedAmount),
                        isPaid = false,
                        paidAmount = 0.0,
                        paidDateMillis = null,
                        linkedTransactionId = null,
                        note = d.note.trim(),
                    )
                }
                if (pendingEntities.isNotEmpty()) {
                    dao.insertGoalContributions(pendingEntities)
                }
            }
            goalId
        }
    }

    suspend fun addGoalContribution(
        goalId: Long,
        scheduledDateMillis: Long,
        plannedAmount: Double,
        note: String = "",
    ): Long {
        require(plannedAmount > 0.0) { "El monto del aporte debe ser mayor a 0" }
        val goal = dao.getSavingsGoalById(goalId) ?: error("Meta no encontrada")
        require(!goal.isClosed) { "Reabre la meta para agregar nuevos aportes" }
        return dao.insertGoalContribution(
            GoalContributionEntity(
                goalId = goalId,
                scheduledDateMillis = DateMath.startOfDay(scheduledDateMillis) + 43_200_000L,
                plannedAmount = plannedAmount,
                note = note.trim(),
            )
        )
    }

    suspend fun updateGoalContribution(
        contributionId: Long,
        scheduledDateMillis: Long,
        plannedAmount: Double,
        note: String = "",
    ) {
        require(plannedAmount > 0.0) { "El monto del aporte debe ser mayor a 0" }
        val existing = dao.getGoalContributionById(contributionId) ?: error("Aporte no encontrado")
        dao.updateGoalContribution(
            existing.copy(
                scheduledDateMillis = DateMath.startOfDay(scheduledDateMillis) + 43_200_000L,
                plannedAmount = plannedAmount,
                note = note.trim(),
            )
        )
    }

    suspend fun deleteGoalContribution(contributionId: Long) {
        database.withTransaction {
            val existing = dao.getGoalContributionById(contributionId) ?: return@withTransaction
            if (existing.isPaid && existing.linkedTransactionId != null) {
                rollbackLinkedGoalTransaction(existing.linkedTransactionId)
            }
            dao.deleteGoalContributionById(contributionId)
        }
    }

    suspend fun markGoalContributionPaid(
        contributionId: Long,
        actualAmount: Double,
        paidDateMillis: Long = System.currentTimeMillis(),
        fundingMode: GoalContributionFundingMode = GoalContributionFundingMode.RECORD_ONLY,
        sourceAccountId: Long? = null,
        note: String = "",
    ) {
        require(actualAmount > 0.0) { "El monto del aporte debe ser mayor a 0" }
        database.withTransaction {
            val existing = dao.getGoalContributionById(contributionId) ?: error("Aporte no encontrado")
            if (existing.isPaid) return@withTransaction
            val goal = dao.getSavingsGoalById(existing.goalId) ?: error("Meta no encontrada")
            val destAccount = dao.getAccountById(goal.accountId) ?: error("Cuenta de la meta no encontrada")

            val cleanNote = note.trim().ifEmpty { existing.note }
            var linkedTxId: Long? = null

            when (fundingMode) {
                GoalContributionFundingMode.TRANSFER_FROM_ACCOUNT -> {
                    val srcId = sourceAccountId ?: error("Selecciona la cuenta desde la que transferirás")
                    require(srcId != destAccount.id) {
                        "La cuenta origen debe ser distinta a la cuenta destino de la meta"
                    }
                    val srcAccount = dao.getAccountById(srcId) ?: error("Cuenta origen no encontrada")
                    val newSrcBal = computeTransferSourceBalance(srcAccount.balance, srcAccount.accountType, actualAmount)
                    val newDstBal = computeTransferDestinationBalance(destAccount.balance, destAccount.accountType, actualAmount)
                    dao.updateAccount(srcAccount.copy(balance = newSrcBal))
                    dao.updateAccount(destAccount.copy(balance = newDstBal))
                    linkedTxId = dao.insertTransaction(
                        TransactionEntity(
                            title = "Aporte meta · ${goal.name}",
                            amount = actualAmount,
                            type = TransactionType.TRANSFER.name,
                            category = "Transferencia",
                            accountId = srcAccount.id,
                            destinationAccountId = destAccount.id,
                            dateMillis = paidDateMillis,
                            note = cleanNote.ifBlank { "Aporte a meta de ahorro \"${goal.name}\"" },
                        )
                    )
                }

                GoalContributionFundingMode.DEPOSIT_INCOME -> {
                    val newDstBal = computeNewBalanceForSingle(
                        currentBalance = destAccount.balance,
                        accountType = destAccount.accountType,
                        transactionType = TransactionType.INCOME,
                        amount = actualAmount,
                    )
                    dao.updateAccount(destAccount.copy(balance = newDstBal))
                    linkedTxId = dao.insertTransaction(
                        TransactionEntity(
                            title = "Aporte meta · ${goal.name}",
                            amount = actualAmount,
                            type = TransactionType.INCOME.name,
                            category = "Ahorro / Meta",
                            accountId = destAccount.id,
                            dateMillis = paidDateMillis,
                            note = cleanNote.ifBlank { "Depósito para meta de ahorro \"${goal.name}\"" },
                        )
                    )
                }

                GoalContributionFundingMode.RECORD_ONLY -> Unit
            }

            dao.updateGoalContribution(
                existing.copy(
                    isPaid = true,
                    paidAmount = actualAmount,
                    paidDateMillis = paidDateMillis,
                    linkedTransactionId = linkedTxId,
                    note = cleanNote,
                )
            )
        }
    }

    suspend fun unmarkGoalContributionPaid(contributionId: Long) {
        database.withTransaction {
            val existing = dao.getGoalContributionById(contributionId) ?: return@withTransaction
            if (!existing.isPaid) return@withTransaction
            existing.linkedTransactionId?.let { txId ->
                rollbackLinkedGoalTransaction(txId)
            }
            dao.updateGoalContribution(
                existing.copy(
                    isPaid = false,
                    paidAmount = 0.0,
                    paidDateMillis = null,
                    linkedTransactionId = null,
                )
            )
        }
    }

    suspend fun setSavingsGoalClosed(goalId: Long, closed: Boolean) {
        val goal = dao.getSavingsGoalById(goalId) ?: error("Meta no encontrada")
        dao.updateSavingsGoal(
            goal.copy(
                isClosed = closed,
                closedAtMillis = if (closed) System.currentTimeMillis() else null,
            )
        )
    }

    suspend fun deleteSavingsGoal(goalId: Long) {
        database.withTransaction {
            dao.deleteContributionsForGoal(goalId)
            dao.deleteSavingsGoalById(goalId)
        }
    }

    private suspend fun rollbackLinkedGoalTransaction(txId: Long) {
        val tx = dao.getTransactionById(txId) ?: return
        when (tx.transactionType) {
            TransactionType.INCOME, TransactionType.EXPENSE -> {
                val acc = dao.getAccountById(tx.accountId)
                if (acc != null) {
                    val reverted = revertSingleBalance(acc.balance, acc.accountType, tx.transactionType, tx.amount)
                    dao.updateAccount(acc.copy(balance = reverted))
                }
            }
            TransactionType.TRANSFER -> {
                val src = dao.getAccountById(tx.accountId)
                val dst = tx.destinationAccountId?.let { dao.getAccountById(it) }
                if (src != null) {
                    val revertedSrc = revertTransferSourceBalance(src.balance, src.accountType, tx.amount)
                    dao.updateAccount(src.copy(balance = revertedSrc))
                }
                if (dst != null) {
                    val revertedDst = revertTransferDestinationBalance(dst.balance, dst.accountType, tx.amount)
                    dao.updateAccount(dst.copy(balance = revertedDst))
                }
            }
        }
        dao.deleteTransactionById(tx.id)
    }

    // --- Full Backup & Restore ---

    suspend fun createBackupSnapshot(context: Context): FinanceBackupSnapshot {
        val snapshot = database.withTransaction {
            FinanceBackupSnapshot(
                exportedAtMillis = System.currentTimeMillis(),
                accounts = dao.getAllAccountsOnce(),
                transactions = dao.getAllTransactionsOnce(),
                installmentPlans = dao.getAllInstallmentPlansOnce(),
                scheduledPayments = dao.getAllScheduledPaymentsOnce(),
                categories = dao.getAllCategoriesOnce(),
                budgets = dao.getAllBudgetsOnce(),
                savingsGoals = dao.getAllSavingsGoalsOnce(),
                goalContributions = dao.getAllGoalContributionsOnce(),
                notificationPreferences = PaymentNotificationManager.getPreferences(context),
            )
        }
        return snapshot
    }

    suspend fun restoreBackupSnapshot(context: Context, snapshot: FinanceBackupSnapshot) {
        database.withTransaction {
            dao.deleteAllGoalContributions()
            dao.deleteAllSavingsGoals()
            dao.deleteAllTransactions()
            dao.deleteAllInstallmentPlans()
            dao.deleteAllScheduledPayments()
            dao.deleteAllBudgets()
            dao.deleteAllCategories()
            dao.deleteAllAccounts()

            if (snapshot.accounts.isNotEmpty()) {
                dao.insertAccounts(snapshot.accounts)
            }
            if (snapshot.categories.isNotEmpty()) {
                dao.insertCategories(snapshot.categories)
            }
            if (snapshot.budgets.isNotEmpty()) {
                dao.insertBudgets(snapshot.budgets)
            }
            if (snapshot.installmentPlans.isNotEmpty()) {
                dao.insertInstallmentPlans(snapshot.installmentPlans)
            }
            if (snapshot.scheduledPayments.isNotEmpty()) {
                dao.insertScheduledPayments(snapshot.scheduledPayments)
            }
            if (snapshot.transactions.isNotEmpty()) {
                dao.insertTransactions(snapshot.transactions)
            }
            if (snapshot.savingsGoals.isNotEmpty()) {
                dao.insertSavingsGoals(snapshot.savingsGoals)
            }
            if (snapshot.goalContributions.isNotEmpty()) {
                dao.insertGoalContributions(snapshot.goalContributions)
            }
        }
        InitialDataSeeder.markAsSeeded(context)
        snapshot.notificationPreferences?.let { prefs ->
            PaymentNotificationManager.savePreferences(context, prefs)
        }
    }

    // --- Auto-Detected Pending Transactions (Por confirmar) ---

    suspend fun confirmPendingAsIncomeOrExpense(
        pendingId: Long,
        title: String,
        amount: Double,
        type: TransactionType,
        categoryName: String,
        accountId: Long,
        dateMillis: Long,
        note: String,
    ) {
        database.withTransaction {
            val pending = dao.getPendingDetectedTransactionById(pendingId)
            recordIncomeOrExpense(
                title = title,
                amount = amount,
                type = type,
                categoryName = categoryName,
                accountId = accountId,
                dateMillis = dateMillis,
                note = note,
            )
            dao.updatePendingDetectedStatus(
                id = pendingId,
                status = PendingDetectionStatus.CONFIRMED.name,
                linkedTxId = null,
            )
            if (pending != null) {
                learnMerchantRuleInternal(
                    rawMerchant = pending.merchantName,
                    preferredTitle = title,
                    accountId = accountId,
                    categoryName = categoryName,
                    transactionType = type,
                )
            }
        }
    }

    suspend fun confirmPendingAsTransfer(
        pendingId: Long,
        title: String,
        amount: Double,
        fromAccountId: Long,
        toAccountId: Long,
        dateMillis: Long,
        note: String,
    ) {
        database.withTransaction {
            recordTransfer(
                title = title,
                amount = amount,
                fromAccountId = fromAccountId,
                toAccountId = toAccountId,
                dateMillis = dateMillis,
                note = note,
            )
            dao.updatePendingDetectedStatus(
                id = pendingId,
                status = PendingDetectionStatus.CONFIRMED.name,
                linkedTxId = null,
            )
        }
    }

    suspend fun confirmPendingAsInstallment(
        pendingId: Long,
        creditCardId: Long,
        description: String,
        totalAmount: Double,
        totalMonths: Int,
        categoryName: String,
        startDateMillis: Long,
        note: String,
    ) {
        database.withTransaction {
            val pending = dao.getPendingDetectedTransactionById(pendingId)
            recordInstallmentPurchase(
                creditCardId = creditCardId,
                description = description,
                totalAmount = totalAmount,
                totalMonths = totalMonths,
                categoryName = categoryName,
                startDateMillis = startDateMillis,
                note = note,
            )
            dao.updatePendingDetectedStatus(
                id = pendingId,
                status = PendingDetectionStatus.CONFIRMED.name,
                linkedTxId = null,
            )
            if (pending != null) {
                learnMerchantRuleInternal(
                    rawMerchant = pending.merchantName,
                    preferredTitle = description,
                    accountId = creditCardId,
                    categoryName = categoryName,
                    transactionType = TransactionType.EXPENSE,
                )
            }
        }
    }

    private suspend fun learnMerchantRuleInternal(
        rawMerchant: String,
        preferredTitle: String,
        accountId: Long,
        categoryName: String,
        transactionType: TransactionType,
    ) {
        val key = BankNotificationParser.normalizeMerchantRuleKey(rawMerchant) ?: return
        val cleanTitle = preferredTitle.trim().ifBlank { rawMerchant.trim() }
        val cleanCategory = categoryName.trim().ifBlank { return }
        val existing = dao.getMerchantRuleByKey(key)
        dao.upsertMerchantRule(
            MerchantRuleEntity(
                normalizedKey = key,
                displayMerchant = existing?.displayMerchant?.ifBlank { rawMerchant.trim() } ?: rawMerchant.trim(),
                preferredTitle = cleanTitle,
                accountId = accountId,
                categoryName = cleanCategory,
                transactionType = transactionType.name,
                useCount = (existing?.useCount ?: 0) + 1,
                updatedAtMillis = System.currentTimeMillis(),
            )
        )
    }

    suspend fun deleteMerchantRule(normalizedKey: String) {
        dao.deleteMerchantRuleByKey(normalizedKey)
    }

    suspend fun deleteAllMerchantRules() {
        dao.deleteAllMerchantRules()
    }

    suspend fun dismissPendingDetectedTransaction(pendingId: Long) {
        dao.updatePendingDetectedStatus(
            id = pendingId,
            status = PendingDetectionStatus.DISMISSED.name,
            linkedTxId = null,
        )
    }

    suspend fun dismissAllPendingDetectedTransactions() {
        dao.dismissAllPendingDetectedTransactions()
    }

    suspend fun countPendingDetectedTransactions(): Int = dao.countPendingDetectedTransactions()

    // --- Balance math helpers ---

    private fun computeNewBalanceForSingle(
        currentBalance: Double,
        accountType: AccountType,
        transactionType: TransactionType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN, AccountType.LENT_LOAN -> {
            // For loans & credit cards, an expense/disbursement increases the balance, while an income/repayment reduces it.
            if (transactionType == TransactionType.EXPENSE) currentBalance + amount
            else max(0.0, currentBalance - amount)
        }
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH -> {
            if (transactionType == TransactionType.INCOME) currentBalance + amount
            else currentBalance - amount
        }
    }

    private fun revertSingleBalance(
        currentBalance: Double,
        accountType: AccountType,
        transactionType: TransactionType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN, AccountType.LENT_LOAN -> {
            if (transactionType == TransactionType.EXPENSE) max(0.0, currentBalance - amount)
            else currentBalance + amount
        }
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH -> {
            if (transactionType == TransactionType.INCOME) currentBalance - amount
            else currentBalance + amount
        }
    }

    private fun computeTransferSourceBalance(
        currentBalance: Double,
        accountType: AccountType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN -> currentBalance + amount
        AccountType.LENT_LOAN -> max(0.0, currentBalance - amount)
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH -> currentBalance - amount
    }

    private fun computeTransferDestinationBalance(
        currentBalance: Double,
        accountType: AccountType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN -> max(0.0, currentBalance - amount)
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH, AccountType.LENT_LOAN -> currentBalance + amount
    }

    private fun revertTransferSourceBalance(
        currentBalance: Double,
        accountType: AccountType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN -> max(0.0, currentBalance - amount)
        AccountType.LENT_LOAN -> currentBalance + amount
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH -> currentBalance + amount
    }

    private fun revertTransferDestinationBalance(
        currentBalance: Double,
        accountType: AccountType,
        amount: Double,
    ): Double = when (accountType) {
        AccountType.CREDIT, AccountType.BANK_LOAN -> currentBalance + amount
        AccountType.SAVINGS, AccountType.DEBIT, AccountType.CASH, AccountType.LENT_LOAN -> currentBalance - amount
    }
}
