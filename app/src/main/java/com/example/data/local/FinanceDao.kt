package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.AccountEntity
import com.example.data.model.BudgetEntity
import com.example.data.model.CategoryEntity
import com.example.data.model.GoalContributionEntity
import com.example.data.model.InstallmentPlanEntity
import com.example.data.model.MerchantRuleEntity
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.SavingsGoalEntity
import com.example.data.model.ScheduledPaymentEntity
import com.example.data.model.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    // Accounts
    @Query("SELECT * FROM accounts ORDER BY createdAt ASC, id ASC")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    suspend fun getAllAccountsOnce(): List<AccountEntity>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun countAccounts(): Int

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getAccountById(id: Long): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccounts(accounts: List<AccountEntity>)

    @Update
    suspend fun updateAccount(account: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteAccountById(id: Long)

    // Transactions
    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY id ASC")
    suspend fun getAllTransactionsOnce(): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun countTransactions(): Int

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: Long)

    @Query("DELETE FROM transactions WHERE accountId = :accountId OR destinationAccountId = :accountId")
    suspend fun deleteTransactionsForAccount(accountId: Long)

    @Query("SELECT * FROM transactions WHERE installmentPlanId = :planId ORDER BY dateMillis DESC, id DESC")
    suspend fun getTransactionsByInstallmentPlanId(planId: Long): List<TransactionEntity>

    // Installment Plans (MSI)
    @Query("SELECT * FROM installment_plans ORDER BY startDateMillis DESC")
    fun observeInstallmentPlans(): Flow<List<InstallmentPlanEntity>>

    @Query("SELECT * FROM installment_plans ORDER BY id ASC")
    suspend fun getAllInstallmentPlansOnce(): List<InstallmentPlanEntity>

    @Query("SELECT * FROM installment_plans WHERE id = :id LIMIT 1")
    suspend fun getInstallmentPlanById(id: Long): InstallmentPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInstallmentPlan(plan: InstallmentPlanEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInstallmentPlans(plans: List<InstallmentPlanEntity>)

    @Update
    suspend fun updateInstallmentPlan(plan: InstallmentPlanEntity)

    @Query("DELETE FROM installment_plans WHERE id = :id")
    suspend fun deleteInstallmentPlanById(id: Long)

    @Query("DELETE FROM installment_plans WHERE creditCardAccountId = :accountId")
    suspend fun deleteInstallmentsForAccount(accountId: Long)

    @Query("DELETE FROM installment_plans WHERE id NOT IN (SELECT DISTINCT installmentPlanId FROM transactions WHERE installmentPlanId IS NOT NULL)")
    suspend fun deleteOrphanedInstallmentPlans(): Int

    // Scheduled Payments (Subscriptions & Recurring Bills)
    @Query("SELECT * FROM scheduled_payments ORDER BY isActive DESC, nextDueDateMillis ASC")
    fun observeScheduledPayments(): Flow<List<ScheduledPaymentEntity>>

    @Query("SELECT * FROM scheduled_payments")
    suspend fun getAllScheduledPaymentsOnce(): List<ScheduledPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduledPayment(payment: ScheduledPaymentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduledPayments(payments: List<ScheduledPaymentEntity>)

    @Update
    suspend fun updateScheduledPayment(payment: ScheduledPaymentEntity)

    @Delete
    suspend fun deleteScheduledPayment(payment: ScheduledPaymentEntity)

    @Query("DELETE FROM scheduled_payments WHERE accountId = :accountId")
    suspend fun deleteScheduledForAccount(accountId: Long)

    // Categories (with integrated monthly budget)
    @Query("SELECT * FROM categories ORDER BY isIncome ASC, name COLLATE NOCASE ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories")
    suspend fun getAllCategoriesOnce(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getCategoryByName(name: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Query("UPDATE categories SET monthlyBudget = :monthlyBudget WHERE id = :categoryId")
    suspend fun updateCategoryBudget(categoryId: Long, monthlyBudget: Double)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategoryById(categoryId: Long)

    // Legacy Category Budgets (kept for migration compatibility)
    @Query("SELECT * FROM budgets ORDER BY monthlyLimit DESC")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun getAllBudgetsOnce(): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudgets(budgets: List<BudgetEntity>)

    @Query("DELETE FROM budgets WHERE category = :category")
    suspend fun deleteBudget(category: String)

    // Full reset helpers (for dataset replacement)
    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM installment_plans")
    suspend fun deleteAllInstallmentPlans()

    @Query("DELETE FROM scheduled_payments")
    suspend fun deleteAllScheduledPayments()

    @Query("DELETE FROM categories")
    suspend fun deleteAllCategories()

    @Query("DELETE FROM budgets")
    suspend fun deleteAllBudgets()

    @Query("DELETE FROM accounts")
    suspend fun deleteAllAccounts()

    // --- Savings Goals & Contributions ---

    @Query("SELECT * FROM savings_goals ORDER BY isClosed ASC, createdAt DESC")
    fun observeSavingsGoals(): Flow<List<SavingsGoalEntity>>

    @Query("SELECT * FROM savings_goals ORDER BY id ASC")
    suspend fun getAllSavingsGoalsOnce(): List<SavingsGoalEntity>

    @Query("SELECT * FROM savings_goals WHERE id = :id LIMIT 1")
    suspend fun getSavingsGoalById(id: Long): SavingsGoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingsGoal(goal: SavingsGoalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingsGoals(goals: List<SavingsGoalEntity>)

    @Update
    suspend fun updateSavingsGoal(goal: SavingsGoalEntity)

    @Query("DELETE FROM savings_goals WHERE id = :id")
    suspend fun deleteSavingsGoalById(id: Long)

    @Query("DELETE FROM savings_goals")
    suspend fun deleteAllSavingsGoals()

    @Query("SELECT * FROM goal_contributions ORDER BY scheduledDateMillis ASC, id ASC")
    fun observeGoalContributions(): Flow<List<GoalContributionEntity>>

    @Query("SELECT * FROM goal_contributions ORDER BY id ASC")
    suspend fun getAllGoalContributionsOnce(): List<GoalContributionEntity>

    @Query("SELECT * FROM goal_contributions WHERE goalId = :goalId ORDER BY scheduledDateMillis ASC, id ASC")
    suspend fun getContributionsForGoalOnce(goalId: Long): List<GoalContributionEntity>

    @Query("SELECT * FROM goal_contributions WHERE id = :id LIMIT 1")
    suspend fun getGoalContributionById(id: Long): GoalContributionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoalContribution(contribution: GoalContributionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoalContributions(contributions: List<GoalContributionEntity>)

    @Update
    suspend fun updateGoalContribution(contribution: GoalContributionEntity)

    @Query("DELETE FROM goal_contributions WHERE id = :id")
    suspend fun deleteGoalContributionById(id: Long)

    @Query("DELETE FROM goal_contributions WHERE goalId = :goalId")
    suspend fun deleteContributionsForGoal(goalId: Long)

    @Query("DELETE FROM goal_contributions WHERE goalId = :goalId AND isPaid = 0")
    suspend fun deletePendingContributionsForGoal(goalId: Long)

    @Query("DELETE FROM goal_contributions")
    suspend fun deleteAllGoalContributions()

    // --- Auto-Detected Pending Transactions (Por confirmar) ---

    @Query("SELECT * FROM pending_detected_transactions WHERE status = 'PENDING' ORDER BY detectedAtMillis DESC, id DESC")
    fun observePendingDetectedTransactions(): Flow<List<PendingDetectedTransactionEntity>>

    @Query("SELECT COUNT(*) FROM pending_detected_transactions WHERE status = 'PENDING'")
    suspend fun countPendingDetectedTransactions(): Int

    @Query("SELECT * FROM pending_detected_transactions WHERE detectedAtMillis >= :sinceMillis ORDER BY detectedAtMillis DESC, id DESC")
    suspend fun getRecentDetectedTransactionsSince(sinceMillis: Long): List<PendingDetectedTransactionEntity>

    @Query("SELECT * FROM pending_detected_transactions WHERE id = :id LIMIT 1")
    suspend fun getPendingDetectedTransactionById(id: Long): PendingDetectedTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPendingDetectedTransaction(item: PendingDetectedTransactionEntity): Long

    @Update
    suspend fun updatePendingDetectedTransaction(item: PendingDetectedTransactionEntity)

    @Query("UPDATE pending_detected_transactions SET status = :status, linkedTransactionId = :linkedTxId WHERE id = :id")
    suspend fun updatePendingDetectedStatus(id: Long, status: String, linkedTxId: Long? = null)

    @Query("UPDATE pending_detected_transactions SET status = 'DISMISSED' WHERE status = 'PENDING'")
    suspend fun dismissAllPendingDetectedTransactions()

    @Query("DELETE FROM pending_detected_transactions WHERE status != 'PENDING' AND detectedAtMillis < :olderThanMillis")
    suspend fun pruneProcessedDetectedTransactions(olderThanMillis: Long)

    // --- Auto-Learned Merchant Classification Rules ---

    @Query("SELECT * FROM merchant_rules ORDER BY updatedAtMillis DESC, useCount DESC")
    fun observeMerchantRules(): Flow<List<MerchantRuleEntity>>

    @Query("SELECT * FROM merchant_rules ORDER BY useCount DESC, updatedAtMillis DESC")
    suspend fun getAllMerchantRulesOnce(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rules WHERE normalizedKey = :normalizedKey LIMIT 1")
    suspend fun getMerchantRuleByKey(normalizedKey: String): MerchantRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMerchantRule(rule: MerchantRuleEntity)

    @Query("DELETE FROM merchant_rules WHERE normalizedKey = :normalizedKey")
    suspend fun deleteMerchantRuleByKey(normalizedKey: String)

    @Query("DELETE FROM merchant_rules")
    suspend fun deleteAllMerchantRules()
}
