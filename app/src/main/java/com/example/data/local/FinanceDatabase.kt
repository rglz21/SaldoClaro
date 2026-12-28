package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Database(
    entities = [
        AccountEntity::class,
        TransactionEntity::class,
        InstallmentPlanEntity::class,
        ScheduledPaymentEntity::class,
        CategoryEntity::class,
        BudgetEntity::class,
        SavingsGoalEntity::class,
        GoalContributionEntity::class,
        PendingDetectedTransactionEntity::class,
        MerchantRuleEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun financeDao(): FinanceDao

    companion object {
        @Volatile
        private var INSTANCE: FinanceDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN linkedAccountId INTEGER")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `isIncome` INTEGER NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `colorIndex` INTEGER NOT NULL,
                        `monthlyBudget` REAL NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `savings_goals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `targetAmount` REAL NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `defaultContributionAmount` REAL NOT NULL,
                        `isVariableAmount` INTEGER NOT NULL,
                        `startDateMillis` INTEGER,
                        `endDateMillis` INTEGER,
                        `isClosed` INTEGER NOT NULL,
                        `closedAtMillis` INTEGER,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_contributions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `goalId` INTEGER NOT NULL,
                        `scheduledDateMillis` INTEGER NOT NULL,
                        `plannedAmount` REAL NOT NULL,
                        `isPaid` INTEGER NOT NULL,
                        `paidAmount` REAL NOT NULL,
                        `paidDateMillis` INTEGER,
                        `linkedTransactionId` INTEGER,
                        `note` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `savings_goals` ADD COLUMN `contributionIncrementAmount` REAL NOT NULL DEFAULT 0.0"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_detected_transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `merchantName` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `bankHint` TEXT NOT NULL,
                        `cardLastFour` TEXT NOT NULL,
                        `matchedAccountId` INTEGER,
                        `suggestedCategory` TEXT NOT NULL,
                        `detectedSources` TEXT NOT NULL,
                        `rawTitle` TEXT NOT NULL,
                        `rawText` TEXT NOT NULL,
                        `sourcePackage` TEXT NOT NULL,
                        `detectedAtMillis` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `linkedTransactionId` INTEGER
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `merchant_rules` (
                        `normalizedKey` TEXT NOT NULL PRIMARY KEY,
                        `displayMerchant` TEXT NOT NULL,
                        `preferredTitle` TEXT NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `transactionType` TEXT NOT NULL,
                        `useCount` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): FinanceDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    FinanceDatabase::class.java,
                    "saldoclaro_finance.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                    )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
