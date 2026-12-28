package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.CategoryEntity
import com.example.data.model.RecurrenceFrequency
import com.example.data.model.RecurringKind
import com.example.data.model.ScheduledPaymentEntity
import com.example.ui.components.AccountPickerField
import com.example.ui.components.CalculatorAmountField
import com.example.ui.components.FinanceCalculatorKeypad
import com.example.ui.components.FinanceComboBox
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.categoryIconByName
import com.example.ui.theme.LocalFinanceColors
import com.example.util.AmountCalculatorEngine
import com.example.util.DateMath
import com.example.util.FinanceFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddScheduledSheet(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    editingPayment: ScheduledPaymentEntity? = null,
    initialKind: RecurringKind = RecurringKind.ONE_TIME_PAYMENT,
    initialDateMillis: Long? = null,
    hideBalances: Boolean = false,
    onDismiss: () -> Unit,
    onCreateAccountFirst: (AccountType) -> Unit,
    onSave: (ScheduledPaymentEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    var kind by remember { mutableStateOf(editingPayment?.recurringKind ?: initialKind) }

    val eligibleAccounts = remember(accounts, kind) {
        if (kind.isIncome) {
            accounts.filter { it.accountType.isLiquidAsset }
        } else {
            accounts.filter {
                it.accountType == AccountType.SAVINGS ||
                    it.accountType == AccountType.DEBIT ||
                    it.accountType == AccountType.CREDIT ||
                    it.accountType == AccountType.CASH
            }
        }
    }
    val availableCategories = remember(categories, kind) {
        val filtered = categories.filter { it.isIncome == kind.isIncome }
        if (filtered.isNotEmpty()) filtered else categories
    }

    var name by remember { mutableStateOf(editingPayment?.name.orEmpty()) }
    var amountExpression by remember {
        mutableStateOf(
            if (editingPayment != null) {
                AmountCalculatorEngine.normalizeInitialAmount(
                    editingPayment.amount.toBigDecimal().stripTrailingZeros().toPlainString()
                )
            } else ""
        )
    }
    val amountEvaluation = remember(amountExpression) {
        AmountCalculatorEngine.evaluate(amountExpression)
    }
    var showCalculator by remember { mutableStateOf(false) }
    var selectedAccountId by remember {
        mutableStateOf(
            editingPayment?.accountId?.takeIf { id -> eligibleAccounts.any { it.id == id } }
                ?: eligibleAccounts.firstOrNull()?.id
        )
    }
    LaunchedEffect(eligibleAccounts) {
        if (selectedAccountId == null || eligibleAccounts.none { it.id == selectedAccountId }) {
            selectedAccountId = eligibleAccounts.firstOrNull()?.id
        }
    }

    var frequency by remember {
        mutableStateOf(
            editingPayment?.recurrenceFrequency
                ?: if (kind.isOneTime) RecurrenceFrequency.ONCE else RecurrenceFrequency.MONTHLY
        )
    }
    var nextDueDateMillis by remember {
        mutableLongStateOf(
            editingPayment?.nextDueDateMillis
                ?: initialDateMillis
                ?: DateMath.startOfDay() + 43_200_000L
        )
    }
    var selectedCategory by remember(availableCategories, kind, editingPayment) {
        val targetName = editingPayment?.categoryLabel ?: when (kind) {
            RecurringKind.ONE_TIME_PAYMENT -> "Otros gastos"
            RecurringKind.ONE_TIME_INCOME -> "Ingresos Extra"
            RecurringKind.SUBSCRIPTION -> "Suscripciones"
            RecurringKind.RECURRING_BILL -> "Servicios"
            RecurringKind.RECURRING_INCOME -> "Salario"
        }
        val match = availableCategories.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
            ?: availableCategories.firstOrNull()
        mutableStateOf(match)
    }
    var notes by remember { mutableStateOf(editingPayment?.notes.orEmpty()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = nextDueDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { nextDueDateMillis = it + 43_200_000L }
                        showDatePicker = false
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.activeBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.raisedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("Elegir") }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDatePicker = false },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.elevatedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("Cancelar") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    val canShowCalculator = eligibleAccounts.isNotEmpty()
    val amountAccentColor = if (kind.isIncome) financeColors.income else financeColors.expense

    GestureSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        customKeyboardOpen = showCalculator && canShowCalculator,
        onCloseCustomKeyboard = {
            if (AmountCalculatorEngine.hasPendingOperation(amountExpression)) {
                amountExpression = AmountCalculatorEngine.commitEquals(amountExpression)
            }
            showCalculator = false
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            Text(
                text = when {
                    editingPayment != null && kind == RecurringKind.ONE_TIME_INCOME -> "Editar ingreso único"
                    editingPayment != null && kind.isOneTime -> "Editar pago único"
                    editingPayment != null && kind.isIncome -> "Editar ingreso frecuente"
                    editingPayment != null -> "Editar pago programado"
                    kind == RecurringKind.ONE_TIME_INCOME -> "Programar ingreso único"
                    kind.isOneTime -> "Programar pago único"
                    kind.isIncome -> "Programar ingreso frecuente"
                    else -> "Programar pago o suscripción"
                },
                style = MaterialTheme.typography.headlineSmall,
            )

            FinanceComboBox(
                label = "Tipo de movimiento programado",
                options = RecurringKind.entries,
                selectedOption = kind,
                optionLabel = { it.labelEs },
                optionLeadingIcon = {
                    when (it) {
                        RecurringKind.ONE_TIME_PAYMENT -> Icons.Rounded.EventNote
                        RecurringKind.ONE_TIME_INCOME -> Icons.Rounded.EventAvailable
                        RecurringKind.SUBSCRIPTION -> Icons.Rounded.Subscriptions
                        RecurringKind.RECURRING_BILL -> Icons.Rounded.Bolt
                        RecurringKind.RECURRING_INCOME -> Icons.Rounded.TrendingUp
                    }
                },
                onOptionSelected = { newKind ->
                    kind = newKind
                    frequency = if (newKind.isOneTime) {
                        RecurrenceFrequency.ONCE
                    } else if (frequency.isOneTime) {
                        RecurrenceFrequency.MONTHLY
                    } else {
                        frequency
                    }
                },
                testTag = "scheduled_kind_combobox",
            )

            if (eligibleAccounts.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (kind.isIncome) {
                                "Primero agrega una cuenta de ahorro, débito o efectivo donde recibir tus ingresos."
                            } else {
                                "Primero agrega una cuenta de ahorro, tarjeta de débito o crédito para domiciliar tus pagos."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = {
                                onDismiss()
                                onCreateAccountFirst(AccountType.DEBIT)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.activeBorder),
                        ) {
                            Text("Agregar cuenta o tarjeta")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                return@Column
            }

            if (editingPayment == null) {
                val presets = when (kind) {
                    RecurringKind.ONE_TIME_PAYMENT -> listOf(
                        "Personalizado", "Pago a amigo / familiar", "Compra pendiente", "Cita médica", "Mantenimiento auto", "Regalo", "Trámite / Impuesto"
                    )
                    RecurringKind.ONE_TIME_INCOME -> listOf(
                        "Personalizado", "Bono / Aguinaldo", "Venta de artículo", "Pago de proyecto / Freelance", "Reembolso", "Comisión", "Regalo recibido"
                    )
                    RecurringKind.SUBSCRIPTION -> listOf(
                        "Personalizado", "Netflix", "Spotify", "YouTube Premium", "Amazon Prime", "Google One", "iCloud+", "Gimnasio"
                    )
                    RecurringKind.RECURRING_BILL -> listOf(
                        "Personalizado", "Renta", "Luz", "Internet", "Agua", "Telefonía", "Universidad", "Seguro"
                    )
                    RecurringKind.RECURRING_INCOME -> listOf(
                        "Personalizado", "Pago de salario", "Quincena", "Servicios profesionales", "Freelance", "Alquiler cobrado", "Rendimientos / Intereses", "Bono"
                    )
                }
                FinanceComboBox(
                    label = if (kind.isIncome) "Plantilla de ingreso (opcional)" else "Plantilla rápida (opcional)",
                    options = presets,
                    selectedOption = presets.firstOrNull { it.equals(name, ignoreCase = true) } ?: "Personalizado",
                    optionLabel = { it },
                    onOptionSelected = { chosen ->
                        if (chosen != "Personalizado") {
                            name = chosen
                            errorMessage = null
                        }
                    },
                    testTag = "scheduled_preset_combobox",
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it; errorMessage = null },
                label = {
                    Text(
                        when (kind) {
                            RecurringKind.ONE_TIME_PAYMENT -> "¿Qué pago debes hacer?"
                            RecurringKind.ONE_TIME_INCOME -> "¿Qué ingreso único vas a recibir?"
                            RecurringKind.SUBSCRIPTION -> "Nombre de la suscripción"
                            RecurringKind.RECURRING_BILL -> "Nombre del pago frecuente"
                            RecurringKind.RECURRING_INCOME -> "Nombre del ingreso frecuente"
                        }
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) showCalculator = false }
                    .testTag("scheduled_name_input"),
            )

            CalculatorAmountField(
                label = when {
                    kind == RecurringKind.ONE_TIME_INCOME -> "Monto a recibir ($)"
                    kind.isIncome -> "Monto por ingreso ($)"
                    kind.isOneTime -> "Monto a pagar ($)"
                    else -> "Monto por cobro ($)"
                },
                expression = amountExpression,
                isCalculatorOpen = showCalculator && canShowCalculator,
                amountAccentColor = amountAccentColor,
                onOpenCalculator = {
                    showCalculator = true
                    errorMessage = null
                },
                testTag = "scheduled_amount_input",
            )

            AccountPickerField(
                label = if (kind.isIncome) "Cuenta donde ingresa el dinero" else "Cuenta o tarjeta asociada",
                accounts = eligibleAccounts,
                selectedAccount = eligibleAccounts.firstOrNull { it.id == selectedAccountId },
                hideBalances = hideBalances,
                onAccountSelected = { acc ->
                    if (acc != null) {
                        selectedAccountId = acc.id
                        errorMessage = null
                    }
                },
                onAddAccount = { suggestedType ->
                    onCreateAccountFirst(if (kind.isIncome) AccountType.DEBIT else suggestedType)
                },
                testTag = "scheduled_account_combobox",
            )

            if (availableCategories.isNotEmpty()) {
                FinanceComboBox(
                    label = "Categoría",
                    options = availableCategories,
                    selectedOption = selectedCategory,
                    optionLabel = { it.name },
                    optionLeadingIcon = { categoryIconByName(it.name, it.iconKey) },
                    onOptionSelected = { selectedCategory = it },
                    testTag = "scheduled_category_combobox",
                )
            }

            if (kind.isOneTime) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (kind.isIncome) {
                                "Ingreso de una sola vez: aparecerá en tu calendario y te notificaremos ese día para que lo registres en tu cuenta."
                            } else {
                                "Pago de una sola vez: aparecerá en tu calendario y te notificaremos ese día para que no se te olvide."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                FinanceComboBox(
                    label = "Frecuencia",
                    options = RecurrenceFrequency.recurringEntries,
                    selectedOption = if (frequency.isOneTime) RecurrenceFrequency.MONTHLY else frequency,
                    optionLabel = { it.labelEs },
                    optionLeadingIcon = { Icons.Rounded.EventRepeat },
                    onOptionSelected = { frequency = it },
                    testTag = "scheduled_frequency_combobox",
                )
            }

            Surface(
                color = financeColors.elevatedSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, financeColors.subtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                kind == RecurringKind.ONE_TIME_INCOME -> "Día en que esperas recibirlo"
                                kind.isOneTime -> "Día en que debes pagar"
                                kind.isIncome -> "Próxima fecha de ingreso"
                                else -> "Próxima fecha de cobro"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = FinanceFormatters.fullDate(nextDueDateMillis),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showCalculator = false
                            showDatePicker = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, financeColors.activeBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = financeColors.raisedSurface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text("Cambiar fecha")
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Nota o referencia (opcional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) showCalculator = false },
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.elevatedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Cancelar")
                }
                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (amountEvaluation.errorMessage != null) {
                            errorMessage = amountEvaluation.errorMessage
                            return@Button
                        }
                        val amount = amountEvaluation.value?.toDouble() ?: 0.0
                        val accountId = selectedAccountId
                        if (trimmed.isEmpty()) {
                            errorMessage = "Ingresa un nombre."
                            return@Button
                        }
                        if (amount <= 0.0) {
                            errorMessage = "Ingresa un monto mayor a 0."
                            return@Button
                        }
                        if (accountId == null) {
                            errorMessage = "Selecciona una cuenta o tarjeta."
                            return@Button
                        }
                        val fallbackCat = when (kind) {
                            RecurringKind.ONE_TIME_PAYMENT -> "Otros gastos"
                            RecurringKind.ONE_TIME_INCOME -> "Ingresos Extra"
                            RecurringKind.SUBSCRIPTION -> "Suscripciones"
                            RecurringKind.RECURRING_BILL -> "Servicios"
                            RecurringKind.RECURRING_INCOME -> "Salario"
                        }
                        val effectiveFrequency = if (kind.isOneTime) RecurrenceFrequency.ONCE else {
                            if (frequency.isOneTime) RecurrenceFrequency.MONTHLY else frequency
                        }
                        onSave(
                            ScheduledPaymentEntity(
                                id = editingPayment?.id ?: 0L,
                                name = trimmed,
                                kind = kind.name,
                                amount = amount,
                                accountId = accountId,
                                category = selectedCategory?.name ?: fallbackCat,
                                frequency = effectiveFrequency.name,
                                nextDueDateMillis = nextDueDateMillis,
                                isActive = editingPayment?.isActive ?: true,
                                notes = notes.trim(),
                            )
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.activeBorder),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("save_scheduled_button"),
                ) {
                    Text("Guardar")
                }
            }

            Spacer(Modifier.height(14.dp))
            }

            AnimatedVisibility(
                visible = showCalculator && canShowCalculator,
                enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
            ) {
                FinanceCalculatorKeypad(
                    expression = amountExpression,
                    amountAccentColor = amountAccentColor,
                    onExpressionChange = { next ->
                        amountExpression = next
                        errorMessage = null
                    },
                    onDone = { showCalculator = false },
                )
            }
        }
    }
}
