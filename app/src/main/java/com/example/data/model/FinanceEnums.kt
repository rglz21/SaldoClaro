package com.example.data.model

enum class AccountType(val labelEs: String, val shortLabelEs: String) {
    SAVINGS("Cuenta de Ahorro", "Ahorro"),
    DEBIT("Tarjeta de Débito", "Débito"),
    CREDIT("Tarjeta de Crédito", "Crédito"),
    BANK_LOAN("Préstamo Bancario", "Préstamo"),
    LENT_LOAN("Préstamo Realizado", "Me deben"),
    CASH("Efectivo", "Efectivo");

    val isLiability: Boolean
        get() = this == CREDIT || this == BANK_LOAN

    val isLiquidAsset: Boolean
        get() = this == SAVINGS || this == DEBIT || this == CASH

    companion object {
        fun fromName(name: String): AccountType =
            entries.firstOrNull { it.name == name } ?: DEBIT
    }
}

enum class TransactionType(val labelEs: String) {
    INCOME("Ingreso"),
    EXPENSE("Gasto"),
    TRANSFER("Transferencia");

    companion object {
        fun fromName(name: String): TransactionType =
            entries.firstOrNull { it.name == name } ?: EXPENSE
    }
}

enum class RecurringKind(val labelEs: String) {
    ONE_TIME_PAYMENT("Pago único"),
    ONE_TIME_INCOME("Ingreso único"),
    SUBSCRIPTION("Suscripción"),
    RECURRING_BILL("Pago frecuente"),
    RECURRING_INCOME("Ingreso frecuente");

    val isIncome: Boolean get() = this == RECURRING_INCOME || this == ONE_TIME_INCOME
    val isOneTime: Boolean get() = this == ONE_TIME_PAYMENT || this == ONE_TIME_INCOME

    companion object {
        fun fromName(name: String): RecurringKind =
            entries.firstOrNull { it.name == name } ?: SUBSCRIPTION
    }
}

enum class RecurrenceFrequency(val labelEs: String, val monthlyFactor: Double) {
    ONCE("Una sola vez", 0.0),
    WEEKLY("Semanal", 4.333),
    BIWEEKLY("Quincenal", 2.0),
    MONTHLY("Mensual", 1.0),
    BIMONTHLY("Bimestral", 0.5),
    YEARLY("Anual", 1.0 / 12.0);

    val isOneTime: Boolean get() = this == ONCE

    companion object {
        val recurringEntries: List<RecurrenceFrequency> = listOf(
            WEEKLY, BIWEEKLY, MONTHLY, BIMONTHLY, YEARLY
        )

        fun fromName(name: String): RecurrenceFrequency =
            entries.firstOrNull { it.name == name } ?: MONTHLY
    }
}

enum class FinanceCategory(
    val labelEs: String,
    val isIncomeDefault: Boolean = false,
) {
    FOOD("Alimentación"),
    TRANSPORT("Transporte"),
    HOUSING("Vivienda y Renta"),
    UTILITIES("Servicios"),
    ENTERTAINMENT("Entretenimiento"),
    SUBSCRIPTIONS("Suscripciones"),
    SHOPPING("Compras"),
    HEALTH("Salud"),
    EDUCATION("Educación"),
    TRAVEL("Viajes"),
    CARD_PAYMENT("Pago de Tarjeta"),
    LOAN_PAYMENT("Pago de Préstamo"),
    LOAN_DISBURSEMENT("Desembolso de Préstamo"),
    TRANSFER("Transferencia"),
    SALARY("Nómina / Sueldo", isIncomeDefault = true),
    FREELANCE("Ingresos Extra", isIncomeDefault = true),
    INVESTMENTS("Inversiones", isIncomeDefault = true),
    LOAN_COLLECTION("Cobro de Préstamo", isIncomeDefault = true),
    OTHER("Otros");

    companion object {
        fun fromName(name: String): FinanceCategory =
            entries.firstOrNull { it.name == name } ?: OTHER

        val expenseCategories: List<FinanceCategory> = listOf(
            FOOD, TRANSPORT, HOUSING, UTILITIES, SUBSCRIPTIONS,
            ENTERTAINMENT, SHOPPING, HEALTH, EDUCATION, TRAVEL, OTHER
        )

        val incomeCategories: List<FinanceCategory> = listOf(
            SALARY, FREELANCE, INVESTMENTS, LOAN_COLLECTION, OTHER
        )
    }
}

enum class AnalyticsPeriod(val labelEs: String) {
    WEEK("Semana"),
    MONTH("Mes"),
    YEAR("Año"),
    CUSTOM("Rango"),
}

enum class AnalyticsGranularity(val labelEs: String) {
    DAY("Por día"),
    WEEK("Por semana"),
    MONTH("Por mes"),
}

enum class GoalContributionFrequency(val labelEs: String, val shortLabelEs: String) {
    WEEKLY("Semanal", "Semanal"),
    BIWEEKLY("Quincenal", "Quincenal"),
    MONTHLY("Mensual", "Mensual");

    companion object {
        fun fromName(name: String): GoalContributionFrequency =
            entries.firstOrNull { it.name == name } ?: MONTHLY
    }
}

enum class GoalFilterMode(val labelEs: String) {
    ALL("Todas"),
    OPEN("Abiertas"),
    CLOSED("Cerradas"),
}

enum class GoalContributionFundingMode(val labelEs: String, val descriptionEs: String) {
    TRANSFER_FROM_ACCOUNT(
        "Transferir desde otra cuenta",
        "Descuenta de la cuenta origen y suma a la cuenta de la meta"
    ),
    DEPOSIT_INCOME(
        "Registrar como depósito/ingreso",
        "Suma el dinero directamente a la cuenta de la meta"
    ),
    RECORD_ONLY(
        "Solo marcar aporte",
        "Registra el avance en la meta sin alterar saldos bancarios"
    ),
}

enum class DetectedNotificationSource(val labelEs: String) {
    WHATSAPP("WhatsApp"),
    SMS("SMS"),
    EMAIL("Correo"),
    GOOGLE_WALLET("Google Wallet"),
    BANK_APP("App bancaria");

    companion object {
        fun fromName(raw: String): DetectedNotificationSource =
            entries.firstOrNull { it.name == raw } ?: BANK_APP

        fun parseCsv(raw: String): List<DetectedNotificationSource> =
            raw.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { fromName(it) }
                .distinct()

        fun toCsv(sources: Iterable<DetectedNotificationSource>): String =
            sources.distinct().joinToString(",") { it.name }
    }
}

enum class PendingDetectionStatus {
    PENDING,
    CONFIRMED,
    DISMISSED;

    companion object {
        fun fromName(raw: String): PendingDetectionStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}


