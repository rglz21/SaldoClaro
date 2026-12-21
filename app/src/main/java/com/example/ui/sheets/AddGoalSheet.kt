package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.GoalContributionEntity
import com.example.data.model.GoalContributionFrequency
import com.example.data.model.SavingsGoalEntity
import com.example.ui.components.AccountPickerField
import com.example.ui.components.BorderedIconButton
import com.example.ui.components.CalculatorAmountField
import com.example.ui.components.FinanceCalculatorKeypad
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.financeFilterChipBorder
import com.example.ui.components.financeFilterChipColors
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.AmountCalculatorEngine
import com.example.util.DateMath
import com.example.util.FinanceFormatters
import com.example.util.PlannedContributionDraft
import com.example.util.SavingsGoalHelper

private enum class GoalCalcTarget {
    NONE,
    TARGET_AMOUNT,
    DEFAULT_CONTRIBUTION,
    INCREMENT_AMOUNT,
}

private enum class GoalDatePickerTarget {
    NONE,
    START_DATE,
    END_DATE,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddGoalSheet(
    accounts: List<AccountEntity>,
    editingGoal: SavingsGoalEntity? = null,
    existingContributions: List<GoalContributionEntity> = emptyList(),
    hideBalances: Boolean = false,
    onDismiss: () -> Unit,
    onCreateAccountFirst: (AccountType) -> Unit,
    onSave: (SavingsGoalEntity, List<PlannedContributionDraft>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current

    val liquidAccounts = remember(accounts) {
        accounts.filter { it.accountType.isLiquidAsset }
    }

    var name by remember { mutableStateOf(editingGoal?.name.orEmpty()) }
    var selectedAccountId by remember {
        mutableStateOf(
            editingGoal?.accountId?.takeIf { id -> liquidAccounts.any { it.id == id } }
                ?: liquidAccounts.firstOrNull { it.accountType == AccountType.SAVINGS }?.id
                ?: liquidAccounts.firstOrNull()?.id
        )
    }
    LaunchedEffect(liquidAccounts) {
        if (selectedAccountId == null || liquidAccounts.none { it.id == selectedAccountId }) {
            selectedAccountId = liquidAccounts.firstOrNull { it.accountType == AccountType.SAVINGS }?.id
                ?: liquidAccounts.firstOrNull()?.id
        }
    }

    var frequency by remember {
        mutableStateOf(editingGoal?.contributionFrequency ?: GoalContributionFrequency.BIWEEKLY)
    }
    var isVariableAmount by remember { mutableStateOf(editingGoal?.isVariableAmount ?: false) }

    var targetExpression by remember {
        mutableStateOf(
            if (editingGoal != null && editingGoal.targetAmount > 0.0) {
                AmountCalculatorEngine.normalizeInitialAmount(
                    editingGoal.targetAmount.toBigDecimal().stripTrailingZeros().toPlainString()
                )
            } else ""
        )
    }
    var defaultContributionExpression by remember {
        mutableStateOf(
            if (editingGoal != null && editingGoal.defaultContributionAmount > 0.0) {
                AmountCalculatorEngine.normalizeInitialAmount(
                    editingGoal.defaultContributionAmount.toBigDecimal().stripTrailingZeros().toPlainString()
                )
            } else ""
        )
    }
    var incrementExpression by remember {
        mutableStateOf(
            if (editingGoal != null && editingGoal.contributionIncrementAmount > 0.0) {
                AmountCalculatorEngine.normalizeInitialAmount(
                    editingGoal.contributionIncrementAmount.toBigDecimal().stripTrailingZeros().toPlainString()
                )
            } else ""
        )
    }

    var activeCalcTarget by remember { mutableStateOf(GoalCalcTarget.NONE) }

    var startDateMillis by remember { mutableStateOf(editingGoal?.startDateMillis) }
    var endDateMillis by remember { mutableStateOf(editingGoal?.endDateMillis) }
    var datePickerTarget by remember { mutableStateOf(GoalDatePickerTarget.NONE) }
    var notes by remember { mutableStateOf(editingGoal?.notes.orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scheduleDrafts = remember(editingGoal?.id) {
        mutableStateListOf<PlannedContributionDraft>().apply {
            if (editingGoal != null && existingContributions.isNotEmpty()) {
                addAll(
                    existingContributions.map { c ->
                        PlannedContributionDraft(
                            id = c.id,
                            scheduledDateMillis = c.scheduledDateMillis,
                            plannedAmount = c.plannedAmount,
                            isPaid = c.isPaid,
                            paidAmount = c.paidAmount,
                            paidDateMillis = c.paidDateMillis,
                            linkedTransactionId = c.linkedTransactionId,
                            note = c.note,
                        )
                    }
                )
            }
        }
    }

    // Inline modal for editing or adding a single contribution row (supports variable amounts per date!)
    var editingDraftIndex by remember { mutableStateOf<Int?>(null) } // null = closed, -1 = adding new, >=0 = editing existing

    val targetEval = remember(targetExpression) { AmountCalculatorEngine.evaluate(targetExpression) }
    val contribEval = remember(defaultContributionExpression) {
        AmountCalculatorEngine.evaluate(defaultContributionExpression)
    }
    val incrementEval = remember(incrementExpression) {
        AmountCalculatorEngine.evaluate(incrementExpression)
    }
    val parsedIncrementAmount = incrementEval.value?.toDouble()?.takeIf { it > 0.0 } ?: 0.0
    val effectiveIncrementAmount = if (isVariableAmount) parsedIncrementAmount else 0.0

    val paidDraftsCount = scheduleDrafts.count { it.isPaid }
    val pendingDrafts = scheduleDrafts.filter { !it.isPaid }
    val scheduledTotalAmount = scheduleDrafts.sumOf {
        if (it.isPaid && it.paidAmount > 0.0) it.paidAmount else it.plannedAmount
    }

    if (datePickerTarget != GoalDatePickerTarget.NONE) {
        val initialMs = when (datePickerTarget) {
            GoalDatePickerTarget.START_DATE -> startDateMillis ?: (DateMath.startOfDay() + 43_200_000L)
            GoalDatePickerTarget.END_DATE -> endDateMillis ?: startDateMillis ?: (DateMath.startOfDay() + 43_200_000L)
            GoalDatePickerTarget.NONE -> DateMath.startOfDay() + 43_200_000L
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMs)
        DatePickerDialog(
            onDismissRequest = { datePickerTarget = GoalDatePickerTarget.NONE },
            confirmButton = {
                OutlinedButton(
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    onClick = {
                        pickerState.selectedDateMillis?.let { utcMs ->
                            val normalized = DateMath.startOfDay(utcMs + 43_200_000L) + 43_200_000L
                            if (datePickerTarget == GoalDatePickerTarget.START_DATE) {
                                startDateMillis = normalized
                            } else {
                                endDateMillis = normalized
                            }
                        }
                        datePickerTarget = GoalDatePickerTarget.NONE
                    },
                ) { Text("Seleccionar") }
            },
            dismissButton = {
                OutlinedButton(
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    onClick = { datePickerTarget = GoalDatePickerTarget.NONE },
                ) { Text("Cancelar") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (editingDraftIndex != null) {
        val idx = editingDraftIndex!!
        val existingDraft = if (idx in scheduleDrafts.indices) scheduleDrafts[idx] else null
        val suggestedNextDate = remember(scheduleDrafts.size, frequency, startDateMillis) {
            val lastDate = scheduleDrafts.maxOfOrNull { it.scheduledDateMillis }
            when {
                lastDate != null -> SavingsGoalHelper.advanceContributionDate(lastDate, frequency)
                startDateMillis != null -> startDateMillis!!
                else -> DateMath.startOfDay() + 43_200_000L
            }
        }
        val suggestedAmount = SavingsGoalHelper.suggestNextContributionAmount(
            existingAmounts = scheduleDrafts.map { it.plannedAmount },
            defaultContributionAmount = contribEval.value?.toDouble()?.takeIf { it > 0.0 } ?: 0.0,
            incrementAmount = effectiveIncrementAmount,
        )
        ContributionDraftEditorDialog(
            title = if (existingDraft == null) "Programar aporte" else "Editar aporte programado",
            initialDateMillis = existingDraft?.scheduledDateMillis ?: suggestedNextDate,
            initialAmount = existingDraft?.plannedAmount ?: suggestedAmount,
            initialNote = existingDraft?.note.orEmpty(),
            onDismiss = { editingDraftIndex = null },
            onConfirm = { dateMs, amount, note ->
                if (existingDraft == null) {
                    scheduleDrafts.add(
                        PlannedContributionDraft(
                            scheduledDateMillis = dateMs,
                            plannedAmount = amount,
                            note = note,
                        )
                    )
                } else {
                    scheduleDrafts[idx] = existingDraft.copy(
                        scheduledDateMillis = dateMs,
                        plannedAmount = amount,
                        note = note,
                    )
                }
                scheduleDrafts.sortBy { it.scheduledDateMillis }
                if (scheduleDrafts.map { it.plannedAmount }.distinct().size > 1) {
                    isVariableAmount = true
                }
                editingDraftIndex = null
            },
        )
    }

    GestureSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Flag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Column {
                    Text(
                        text = if (editingGoal == null) "Nueva meta de ahorro" else "Editar meta de ahorro",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Programa tus aportes y visualízalos en el calendario",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 1. Nombre de la meta
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    errorMessage = null
                },
                label = { Text("Nombre de la meta") },
                placeholder = { Text("Ej. Fondo de emergencia, Viaje, Auto") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) activeCalcTarget = GoalCalcTarget.NONE }
                    .testTag("goal_name_input"),
            )

            // 2. Cuenta donde se guarda el ahorro
            if (liquidAccounts.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Primero crea una cuenta de ahorro, débito o efectivo donde guardarás esta meta.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { onCreateAccountFirst(AccountType.SAVINGS) },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Crear cuenta de ahorro")
                        }
                    }
                }
            } else {
                AccountPickerField(
                    label = "Cuenta donde se guardará el ahorro",
                    accounts = liquidAccounts,
                    selectedAccount = liquidAccounts.firstOrNull { it.id == selectedAccountId },
                    hideBalances = hideBalances,
                    onAccountSelected = { acc ->
                        if (acc != null) {
                            selectedAccountId = acc.id
                            errorMessage = null
                        }
                    },
                    onAddAccount = { onCreateAccountFirst(AccountType.SAVINGS) },
                    testTag = "goal_account_picker",
                )
            }

            // 3. Periodos de aporte (Semanal, Quincenal, Mensual)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Periodo de aporte",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GoalContributionFrequency.entries.forEach { item ->
                        val selected = frequency == item
                        FilterChip(
                            selected = selected,
                            onClick = { frequency = item },
                            label = {
                                Text(
                                    text = item.labelEs,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = financeFilterChipColors(),
                            border = financeFilterChipBorder(selected),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("goal_freq_${item.name.lowercase()}"),
                        )
                    }
                }
            }

            // 4. Monto objetivo + Monto base por aporte (with FinanR Calculator)
            CalculatorAmountField(
                label = "Monto objetivo de la meta (opcional si sumas aportes)",
                expression = targetExpression,
                isCalculatorOpen = activeCalcTarget == GoalCalcTarget.TARGET_AMOUNT,
                amountAccentColor = financeColors.income,
                onOpenCalculator = {
                    activeCalcTarget = if (activeCalcTarget == GoalCalcTarget.TARGET_AMOUNT) {
                        GoalCalcTarget.NONE
                    } else GoalCalcTarget.TARGET_AMOUNT
                },
                testTag = "goal_target_amount_input",
            )

            AnimatedVisibility(
                visible = activeCalcTarget == GoalCalcTarget.TARGET_AMOUNT,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                FinanceCalculatorKeypad(
                    expression = targetExpression,
                    amountAccentColor = financeColors.income,
                    onExpressionChange = {
                        targetExpression = it
                        errorMessage = null
                    },
                    onDone = { activeCalcTarget = GoalCalcTarget.NONE },
                )
            }

            // Variable amounts toggle + incremental step configuration
            Surface(
                color = financeColors.elevatedSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isVariableAmount) MaterialTheme.colorScheme.primary else financeColors.subtleBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Aportes variables por fecha",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Personaliza el monto de cada fecha o aumenta un monto incremental en cada aporte.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Switch(
                            checked = isVariableAmount,
                            onCheckedChange = { enabled ->
                                isVariableAmount = enabled
                                if (!enabled && activeCalcTarget == GoalCalcTarget.INCREMENT_AMOUNT) {
                                    activeCalcTarget = GoalCalcTarget.NONE
                                }
                            },
                            modifier = Modifier.testTag("goal_variable_switch"),
                        )
                    }

                    AnimatedVisibility(
                        visible = isVariableAmount,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = financeColors.subtleBorder)

                            CalculatorAmountField(
                                label = "Incremento por aporte (opcional)",
                                expression = incrementExpression,
                                isCalculatorOpen = activeCalcTarget == GoalCalcTarget.INCREMENT_AMOUNT,
                                amountAccentColor = financeColors.transfer,
                                onOpenCalculator = {
                                    activeCalcTarget = if (activeCalcTarget == GoalCalcTarget.INCREMENT_AMOUNT) {
                                        GoalCalcTarget.NONE
                                    } else GoalCalcTarget.INCREMENT_AMOUNT
                                },
                                testTag = "goal_increment_amount_input",
                            )

                            AnimatedVisibility(
                                visible = activeCalcTarget == GoalCalcTarget.INCREMENT_AMOUNT,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                FinanceCalculatorKeypad(
                                    expression = incrementExpression,
                                    amountAccentColor = financeColors.transfer,
                                    onExpressionChange = {
                                        incrementExpression = it
                                        errorMessage = null
                                    },
                                    onDone = { activeCalcTarget = GoalCalcTarget.NONE },
                                )
                            }

                            if (parsedIncrementAmount > 0.0) {
                                val previewBase = contribEval.value?.toDouble()?.takeIf { it > 0.0 }
                                    ?: parsedIncrementAmount
                                val p1 = previewBase
                                val p2 = previewBase + parsedIncrementAmount
                                val p3 = previewBase + parsedIncrementAmount * 2.0
                                val p4 = previewBase + parsedIncrementAmount * 3.0
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "Progresión incremental (+${FinanceFormatters.currency(parsedIncrementAmount, hideBalances)} c/aporte)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "${FinanceFormatters.currency(p1, hideBalances)} → ${FinanceFormatters.currency(p2, hideBalances)} → ${FinanceFormatters.currency(p3, hideBalances)} → ${FinanceFormatters.currency(p4, hideBalances)}...",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                            fontWeight = FontWeight.Bold,
                                            color = financeColors.transfer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Opcional: define cuánto sumar en cada aporte siguiente (ej. si inicias con $1 y sumas $1, los aportes serán $1, $2, $3...).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            CalculatorAmountField(
                label = when {
                    isVariableAmount && parsedIncrementAmount > 0.0 -> "Aporte inicial (1er aporte)"
                    isVariableAmount -> "Monto sugerido por aporte (editable por fecha)"
                    else -> "Monto por aporte (${frequency.labelEs.lowercase()})"
                },
                expression = defaultContributionExpression,
                isCalculatorOpen = activeCalcTarget == GoalCalcTarget.DEFAULT_CONTRIBUTION,
                amountAccentColor = financeColors.transfer,
                onOpenCalculator = {
                    activeCalcTarget = if (activeCalcTarget == GoalCalcTarget.DEFAULT_CONTRIBUTION) {
                        GoalCalcTarget.NONE
                    } else GoalCalcTarget.DEFAULT_CONTRIBUTION
                },
                testTag = "goal_default_contribution_input",
            )

            AnimatedVisibility(
                visible = activeCalcTarget == GoalCalcTarget.DEFAULT_CONTRIBUTION,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                FinanceCalculatorKeypad(
                    expression = defaultContributionExpression,
                    amountAccentColor = financeColors.transfer,
                    onExpressionChange = {
                        defaultContributionExpression = it
                        errorMessage = null
                    },
                    onDone = { activeCalcTarget = GoalCalcTarget.NONE },
                )
            }

            // 5. Optional Start & End Dates
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Fechas de la meta (opcionales)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OptionalDatePickerBox(
                        label = "Fecha inicio",
                        dateMillis = startDateMillis,
                        onPick = {
                            activeCalcTarget = GoalCalcTarget.NONE
                            datePickerTarget = GoalDatePickerTarget.START_DATE
                        },
                        onClear = { startDateMillis = null },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("goal_start_date_button"),
                    )
                    OptionalDatePickerBox(
                        label = "Fecha final",
                        dateMillis = endDateMillis,
                        onPick = {
                            activeCalcTarget = GoalCalcTarget.NONE
                            datePickerTarget = GoalDatePickerTarget.END_DATE
                        },
                        onClear = { endDateMillis = null },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("goal_end_date_button"),
                    )
                }
            }

            // 6. Programación de aportes (Calendar-visible schedule)
            Surface(
                color = financeColors.elevatedSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Calendario de aportes (${scheduleDrafts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Estas fechas se mostrarán en el calendario principal.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = FinanceFormatters.currency(scheduledTotalAmount, hideBalances),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = if (scheduledTotalAmount > 0.004) financeColors.income else financeColors.neutral,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                activeCalcTarget = GoalCalcTarget.NONE
                                val targetAmt = targetEval.value?.toDouble()?.takeIf { it > 0.0 } ?: 0.0
                                val defaultAmt = contribEval.value?.toDouble()?.takeIf { it > 0.0 } ?: 0.0
                                val generated = SavingsGoalHelper.generateScheduleDrafts(
                                    frequency = frequency,
                                    startDateMillis = startDateMillis,
                                    endDateMillis = endDateMillis,
                                    targetAmount = targetAmt,
                                    defaultContributionAmount = defaultAmt,
                                    incrementAmount = effectiveIncrementAmount,
                                )
                                val paidExisting = scheduleDrafts.filter { it.isPaid }
                                scheduleDrafts.clear()
                                scheduleDrafts.addAll(paidExisting)
                                scheduleDrafts.addAll(generated)
                                scheduleDrafts.sortBy { it.scheduledDateMillis }
                                errorMessage = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("goal_generate_schedule_button"),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generar fechas", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = {
                                activeCalcTarget = GoalCalcTarget.NONE
                                editingDraftIndex = -1
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.interactiveBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("goal_add_custom_contribution_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Agregar fecha", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }

                    if (paidDraftsCount > 0) {
                        Text(
                            text = "$paidDraftsCount aporte${if (paidDraftsCount > 1) "s" else ""} ya realizado${if (paidDraftsCount > 1) "s" else ""} se conservará${if (paidDraftsCount > 1) "n" else ""} intacto${if (paidDraftsCount > 1) "s" else ""}.",
                            style = MaterialTheme.typography.labelSmall,
                            color = financeColors.income,
                        )
                    }

                    if (pendingDrafts.isEmpty()) {
                        Text(
                            text = "Usa \"Generar fechas\" para crear el calendario según tu periodo (${frequency.labelEs.lowercase()}) o agrega fechas personalizadas con montos variables.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        HorizontalDivider(color = financeColors.subtleBorder)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            scheduleDrafts.forEachIndexed { idx, draft ->
                                if (!draft.isPaid) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, financeColors.subtleBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { editingDraftIndex = idx },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = FinanceFormatters.fullDate(draft.scheduledDateMillis),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                if (draft.note.isNotBlank()) {
                                                    Text(
                                                        text = draft.note,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            Text(
                                                text = FinanceFormatters.currency(draft.plannedAmount, hideBalances),
                                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                                fontWeight = FontWeight.Bold,
                                                color = if (draft.plannedAmount > 0.004) financeColors.transfer else financeColors.neutral,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            BorderedIconButton(
                                                icon = Icons.Rounded.Edit,
                                                contentDescription = "Editar fecha y monto",
                                                onClick = { editingDraftIndex = idx },
                                                buttonSize = 32.dp,
                                                iconSize = 15.dp,
                                            )
                                            BorderedIconButton(
                                                icon = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Quitar aporte",
                                                onClick = { scheduleDrafts.removeAt(idx) },
                                                buttonSize = 32.dp,
                                                iconSize = 15.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 7. Notas
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notas (opcional)") },
                placeholder = { Text("Detalle o propósito de esta meta") },
                maxLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) activeCalcTarget = GoalCalcTarget.NONE },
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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text("Cancelar")
                }
                Button(
                    onClick = {
                        val cleanName = name.trim()
                        val accId = selectedAccountId
                        val parsedTarget = targetEval.value?.toDouble()?.takeIf { it > 0.0 } ?: 0.0
                        val parsedDefault = contribEval.value?.toDouble()?.takeIf { it > 0.0 } ?: 0.0

                        if (cleanName.isEmpty()) {
                            errorMessage = "Ingresa un nombre para la meta"
                            return@Button
                        }
                        if (accId == null) {
                            errorMessage = "Selecciona la cuenta donde se guardará el ahorro"
                            return@Button
                        }
                        if (startDateMillis != null && endDateMillis != null &&
                            DateMath.startOfDay(endDateMillis!!) < DateMath.startOfDay(startDateMillis!!)
                        ) {
                            errorMessage = "La fecha final no puede ser anterior a la fecha de inicio"
                            return@Button
                        }

                        // If creating a brand-new goal and user didn't click "Generar fechas" yet but provided target, contribution, or increment amount, auto-generate schedule so dates appear in calendar immediately!
                        val finalDrafts = if (scheduleDrafts.isEmpty() && (parsedTarget > 0.0 || parsedDefault > 0.0 || effectiveIncrementAmount > 0.0)) {
                            SavingsGoalHelper.generateScheduleDrafts(
                                frequency = frequency,
                                startDateMillis = startDateMillis,
                                endDateMillis = endDateMillis,
                                targetAmount = parsedTarget,
                                defaultContributionAmount = parsedDefault,
                                incrementAmount = effectiveIncrementAmount,
                            )
                        } else {
                            scheduleDrafts.toList()
                        }

                        val finalTarget = if (parsedTarget > 0.0) {
                            parsedTarget
                        } else {
                            finalDrafts.sumOf { if (it.isPaid && it.paidAmount > 0.0) it.paidAmount else it.plannedAmount }
                        }

                        if (finalTarget <= 0.0 && finalDrafts.isEmpty()) {
                            errorMessage = "Ingresa un monto objetivo o programa al menos un aporte"
                            return@Button
                        }

                        val goalEntity = (editingGoal ?: SavingsGoalEntity(name = cleanName, accountId = accId)).copy(
                            name = cleanName,
                            targetAmount = finalTarget,
                            accountId = accId,
                            frequency = frequency.name,
                            defaultContributionAmount = parsedDefault,
                            isVariableAmount = isVariableAmount,
                            contributionIncrementAmount = effectiveIncrementAmount,
                            startDateMillis = startDateMillis,
                            endDateMillis = endDateMillis,
                            notes = notes.trim(),
                        )
                        onSave(goalEntity, finalDrafts)
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("save_goal_button"),
                ) {
                    Text(
                        text = if (editingGoal == null) "Guardar meta" else "Actualizar meta",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OptionalDatePickerBox(
    label: String,
    dateMillis: Long?,
    onPick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (dateMillis != null) MaterialTheme.colorScheme.primary else financeColors.interactiveBorder),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = dateMillis?.let { FinanceFormatters.shortDate(it) } ?: "Sin definir",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (dateMillis != null) FontWeight.Bold else FontWeight.Normal,
                    color = if (dateMillis != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (dateMillis != null) {
                BorderedIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Quitar $label",
                    onClick = onClear,
                    buttonSize = 28.dp,
                    iconSize = 14.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = "Elegir $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContributionDraftEditorDialog(
    title: String,
    initialDateMillis: Long,
    initialAmount: Double,
    initialNote: String,
    onDismiss: () -> Unit,
    onConfirm: (dateMillis: Long, amount: Double, note: String) -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    var dateMillis by remember { mutableLongStateOf(initialDateMillis) }
    var amountExpression by remember {
        mutableStateOf(
            if (initialAmount > 0.0) {
                AmountCalculatorEngine.normalizeInitialAmount(
                    initialAmount.toBigDecimal().stripTrailingZeros().toPlainString()
                )
            } else ""
        )
    }
    var showCalculator by remember { mutableStateOf(true) }
    var showDatePicker by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(initialNote) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val eval = remember(amountExpression) { AmountCalculatorEngine.evaluate(amountExpression) }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = dateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                OutlinedButton(
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    onClick = {
                        pickerState.selectedDateMillis?.let { utcMs ->
                            dateMillis = DateMath.startOfDay(utcMs + 43_200_000L) + 43_200_000L
                        }
                        showDatePicker = false
                    },
                ) { Text("Aplicar") }
            },
            dismissButton = {
                OutlinedButton(
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    onClick = { showDatePicker = false },
                ) { Text("Cancelar") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showDatePicker = true },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "Fecha del aporte",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = FinanceFormatters.fullDate(dateMillis),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = "Cambiar fecha",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                CalculatorAmountField(
                    label = "Monto del aporte",
                    expression = amountExpression,
                    isCalculatorOpen = showCalculator,
                    amountAccentColor = financeColors.transfer,
                    onOpenCalculator = { showCalculator = !showCalculator },
                    testTag = "contrib_dialog_amount_input",
                )

                AnimatedVisibility(visible = showCalculator) {
                    FinanceCalculatorKeypad(
                        expression = amountExpression,
                        amountAccentColor = financeColors.transfer,
                        onExpressionChange = {
                            amountExpression = it
                            errorMsg = null
                        },
                        onDone = { showCalculator = false },
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Nota (opcional)") },
                    placeholder = { Text("Ej. Quincena extra, bono") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) showCalculator = false },
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = eval.value?.toDouble()
                    if (amt == null || amt <= 0.0) {
                        errorMsg = "Ingresa un monto mayor a $0.00"
                        return@Button
                    }
                    onConfirm(dateMillis, amt, note.trim())
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text("Guardar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
            ) {
                Text("Cancelar")
            }
        },
    )
}
