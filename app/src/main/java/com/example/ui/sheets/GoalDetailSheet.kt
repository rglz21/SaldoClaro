package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountEntity
import com.example.data.model.GoalContributionEntity
import com.example.data.model.GoalContributionFundingMode
import com.example.ui.components.AccountPickerField
import com.example.ui.components.BorderedIconButton
import com.example.ui.components.CalculatorAmountField
import com.example.ui.components.FinanceCalculatorKeypad
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.PillBadge
import com.example.ui.components.accountTypeIcon
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.AmountCalculatorEngine
import com.example.util.DateMath
import com.example.util.FinanceFormatters
import com.example.util.SavingsGoalSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalDetailSheet(
    summary: SavingsGoalSummary,
    allAccounts: List<AccountEntity>,
    hideBalances: Boolean,
    onDismiss: () -> Unit,
    onEditGoal: () -> Unit,
    onDeleteGoal: () -> Unit,
    onSetClosed: (Boolean) -> Unit,
    onAccountClick: (AccountEntity) -> Unit,
    onOpenCalendar: () -> Unit,
    onAddContribution: (dateMillis: Long, plannedAmount: Double, note: String) -> Unit,
    onUpdateContribution: (contributionId: Long, dateMillis: Long, plannedAmount: Double, note: String) -> Unit,
    onDeleteContribution: (contributionId: Long) -> Unit,
    onMarkContributionPaid: (
        contributionId: Long,
        actualAmount: Double,
        paidDateMillis: Long,
        fundingMode: GoalContributionFundingMode,
        sourceAccountId: Long?,
        note: String,
    ) -> Unit,
    onUnmarkContributionPaid: (contributionId: Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val goal = summary.goal
    val todayStart = remember { DateMath.startOfDay() }

    var payingContribution by remember { mutableStateOf<GoalContributionEntity?>(null) }
    var editingContribution by remember { mutableStateOf<GoalContributionEntity?>(null) }
    var showAddContributionDialog by remember { mutableStateOf(false) }
    var confirmCloseDialog by remember { mutableStateOf(false) }
    var confirmDeleteDialog by remember { mutableStateOf(false) }

    // Pay Contribution Modal (supports variable actual amount + transfer/deposit/record-only!)
    payingContribution?.let { contrib ->
        PayGoalContributionDialog(
            goalName = goal.name,
            destinationAccount = summary.account,
            allAccounts = allAccounts,
            contribution = contrib,
            hideBalances = hideBalances,
            onDismiss = { payingContribution = null },
            onConfirm = { amount, paidDateMs, fundingMode, srcAccountId, note ->
                onMarkContributionPaid(contrib.id, amount, paidDateMs, fundingMode, srcAccountId, note)
                payingContribution = null
            },
        )
    }

    // Add New Contribution Dialog
    if (showAddContributionDialog) {
        val suggestedDate = remember(summary.contributions) {
            val last = summary.contributions.maxOfOrNull { it.scheduledDateMillis }
            if (last != null) {
                com.example.util.SavingsGoalHelper.advanceContributionDate(last, goal.contributionFrequency)
            } else {
                DateMath.startOfDay() + 43_200_000L
            }
        }
        val suggestedAmount = remember(summary.contributions, goal) {
            com.example.util.SavingsGoalHelper.suggestNextContributionAmount(
                existingAmounts = summary.contributions.map { it.plannedAmount },
                defaultContributionAmount = goal.defaultContributionAmount,
                incrementAmount = if (goal.isVariableAmount) goal.contributionIncrementAmount else 0.0,
            )
        }
        ContributionDraftEditorDialog(
            title = "Agregar aporte a \"${goal.name}\"",
            initialDateMillis = suggestedDate,
            initialAmount = suggestedAmount,
            initialNote = "",
            onDismiss = { showAddContributionDialog = false },
            onConfirm = { dateMs, amount, note ->
                onAddContribution(dateMs, amount, note)
                showAddContributionDialog = false
            },
        )
    }

    // Edit Pending Contribution Dialog
    editingContribution?.let { contrib ->
        ContributionDraftEditorDialog(
            title = "Editar aporte programado",
            initialDateMillis = contrib.scheduledDateMillis,
            initialAmount = contrib.plannedAmount,
            initialNote = contrib.note,
            onDismiss = { editingContribution = null },
            onConfirm = { dateMs, amount, note ->
                onUpdateContribution(contrib.id, dateMs, amount, note)
                editingContribution = null
            },
        )
    }

    if (confirmCloseDialog) {
        AlertDialog(
            onDismissRequest = { confirmCloseDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Cerrar meta \"${goal.name}\"") },
            text = {
                Text(
                    "La meta pasará a la sección de \"Cerradas\" y sus aportes pendientes dejarán de mostrarse como próximos en el calendario. Podrás consultarla o reabrirla cuando quieras."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmCloseDialog = false
                        onSetClosed(true)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) { Text("Cerrar meta", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { confirmCloseDialog = false },
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                ) { Text("Cancelar") }
            },
        )
    }

    if (confirmDeleteDialog) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Eliminar meta") },
            text = {
                Text(
                    "Se eliminará la meta \"${goal.name}\" y su calendario de aportes. Los movimientos bancarios ya registrados en tus cuentas se conservarán."
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        confirmDeleteDialog = false
                        onDeleteGoal()
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                ) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { confirmDeleteDialog = false },
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                ) { Text("Cancelar") }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(financeColors.elevatedSurface)
                            .border(1.dp, financeColors.subtleBorder, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when {
                                goal.isClosed -> Icons.Rounded.Lock
                                summary.isGoalReached -> Icons.Rounded.CheckCircle
                                else -> Icons.Rounded.Flag
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = goal.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PillBadge(
                                text = when {
                                    goal.isClosed -> "Cerrada"
                                    summary.isGoalReached -> "Meta alcanzada"
                                    else -> "Abierta"
                                },
                                containerColor = financeColors.raisedSurface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                            PillBadge(
                                text = goal.contributionFrequency.labelEs,
                                containerColor = financeColors.elevatedSurface,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (goal.isVariableAmount && goal.contributionIncrementAmount > 0.0) {
                                PillBadge(
                                    text = "+${FinanceFormatters.currency(goal.contributionIncrementAmount, hideBalances)} / aporte",
                                    containerColor = financeColors.elevatedSurface,
                                    contentColor = financeColors.transfer,
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BorderedIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Editar meta",
                        onClick = onEditGoal,
                        buttonSize = 36.dp,
                        iconSize = 18.dp,
                        modifier = Modifier.testTag("goal_detail_edit_button"),
                    )
                    BorderedIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar meta",
                        onClick = { confirmDeleteDialog = true },
                        buttonSize = 36.dp,
                        iconSize = 18.dp,
                        modifier = Modifier.testTag("goal_detail_delete_button"),
                    )
                }
            }

            // 1. Porcentaje de avance card
            Surface(
                color = financeColors.elevatedSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column {
                            Text(
                                text = "Porcentaje de avance",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${summary.progressPercent}%",
                                style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = if (summary.progressPercent >= 100) financeColors.income
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("goal_detail_progress_percent"),
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Ahorrado",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = FinanceFormatters.currency(summary.paidTotal, hideBalances),
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = if (summary.paidTotal > 0.004) financeColors.income else financeColors.neutral,
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { summary.progressRatio.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface,
                        strokeCap = StrokeCap.Round,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Objetivo: ${FinanceFormatters.currency(summary.effectiveTarget, hideBalances)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Restante: ${FinanceFormatters.currency(summary.remainingAmount, hideBalances)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.SemiBold,
                            color = if (summary.remainingAmount <= 0.004) financeColors.income else financeColors.neutral,
                        )
                    }

                    if (goal.startDateMillis != null || goal.endDateMillis != null) {
                        HorizontalDivider(color = financeColors.subtleBorder)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Inicio: ${goal.startDateMillis?.let { FinanceFormatters.fullDate(it) } ?: "Sin definir"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Fin: ${goal.endDateMillis?.let { FinanceFormatters.fullDate(it) } ?: "Sin definir"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (goal.isClosed && goal.closedAtMillis != null) {
                        Text(
                            text = "Cerrada el ${FinanceFormatters.fullDate(goal.closedAtMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Reached banner encouraging closing the goal
            if (summary.isGoalReached && !goal.isClosed) {
                Surface(
                    color = financeColors.raisedSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, financeColors.activeBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "¡Meta alcanzada al 100%!",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Ya alcanzaste tu objetivo de ahorro. Puedes cerrar la meta cuando desees.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = { confirmCloseDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text("Cerrar", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 2. Cuenta donde se guarda el dinero
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = summary.account != null) {
                        summary.account?.let(onAccountClick)
                    }
                    .testTag("goal_detail_account_card"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(financeColors.elevatedSurface)
                                .border(1.dp, financeColors.subtleBorder, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = summary.account?.let { accountTypeIcon(it.accountType) }
                                    ?: Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cuenta donde se guarda el ahorro",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = summary.account?.name ?: "Cuenta eliminada",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            summary.account?.let { acc ->
                                Text(
                                    text = acc.accountType.labelEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    summary.account?.let { acc ->
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Saldo cuenta",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = FinanceFormatters.currency(acc.balance, hideBalances),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = financeColors.amountColor(acc.balance),
                            )
                        }
                    }
                }
            }

            // 3. Pagos realizados y pendientes summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("goal_detail_paid_summary"),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Pagos realizados",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${summary.paidCount} aporte${if (summary.paidCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = FinanceFormatters.currency(summary.paidTotal, hideBalances),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = if (summary.paidTotal > 0.004) financeColors.income else financeColors.neutral,
                        )
                    }
                }
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("goal_detail_pending_summary"),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Pagos pendientes",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${summary.pendingCount} aporte${if (summary.pendingCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = FinanceFormatters.currency(summary.pendingTotal, hideBalances),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = if (summary.overdueCount > 0) financeColors.expense else financeColors.transfer,
                        )
                    }
                }
            }

            if (goal.notes.isNotBlank()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = goal.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            // 4. Pending Contributions Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Aportes pendientes (${summary.pendingCount})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onOpenCalendar,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, financeColors.interactiveBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = "Ver calendario", modifier = Modifier.size(15.dp))
                    }
                    if (!goal.isClosed) {
                        OutlinedButton(
                            onClick = { showAddContributionDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("goal_detail_add_contrib_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Agregar", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (summary.pendingContributions.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (goal.isClosed) "Esta meta está cerrada y no tiene aportes activos."
                        else "No hay aportes pendientes programados. Toca \"Agregar\" para programar una nueva fecha.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    summary.pendingContributions.forEach { contrib ->
                        val isOverdue = !goal.isClosed && DateMath.startOfDay(contrib.scheduledDateMillis) < todayStart
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.interactiveBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = FinanceFormatters.fullDate(contrib.scheduledDateMillis),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (isOverdue) {
                                            PillBadge(
                                                text = "Atrasado",
                                                containerColor = financeColors.raisedSurface,
                                                contentColor = financeColors.expense,
                                            )
                                        }
                                    }
                                    Text(
                                        text = FinanceFormatters.currency(contrib.plannedAmount, hideBalances),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                        fontWeight = FontWeight.Bold,
                                        color = if (isOverdue) financeColors.expense else financeColors.transfer,
                                    )
                                    if (contrib.note.isNotBlank()) {
                                        Text(
                                            text = contrib.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (!goal.isClosed) {
                                        OutlinedButton(
                                            onClick = { payingContribution = contrib },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier.testTag("goal_pay_contrib_${contrib.id}"),
                                        ) {
                                            Text("Aportar", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }
                                        BorderedIconButton(
                                            icon = Icons.Rounded.Edit,
                                            contentDescription = "Editar aporte",
                                            onClick = { editingContribution = contrib },
                                            buttonSize = 32.dp,
                                            iconSize = 15.dp,
                                        )
                                        BorderedIconButton(
                                            icon = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Eliminar aporte",
                                            onClick = { onDeleteContribution(contrib.id) },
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

            // 5. Paid Contributions Section
            Text(
                text = "Aportes realizados (${summary.paidCount})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            if (summary.paidContributions.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Todavía no has registrado ningún aporte en esta meta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    summary.paidContributions.sortedByDescending { it.paidDateMillis ?: it.scheduledDateMillis }.forEach { contrib ->
                        val effectivePaid = if (contrib.paidAmount > 0.0) contrib.paidAmount else contrib.plannedAmount
                        Surface(
                            color = financeColors.elevatedSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.subtleBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Pagado",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Pagado el ${FinanceFormatters.fullDate(contrib.paidDateMillis ?: contrib.scheduledDateMillis)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Programado: ${FinanceFormatters.shortDate(contrib.scheduledDateMillis)}" +
                                                if (contrib.note.isNotBlank()) " · ${contrib.note}" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "+${FinanceFormatters.currency(effectivePaid, hideBalances)}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                        fontWeight = FontWeight.Bold,
                                        color = financeColors.income,
                                    )
                                    if (!goal.isClosed) {
                                        BorderedIconButton(
                                            icon = Icons.AutoMirrored.Rounded.Undo,
                                            contentDescription = "Marcar como pendiente",
                                            onClick = { onUnmarkContributionPaid(contrib.id) },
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

            // 6. Close / Reopen Goal Footer Action
            HorizontalDivider(color = financeColors.subtleBorder)
            if (!goal.isClosed) {
                OutlinedButton(
                    onClick = { confirmCloseDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.activeBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("goal_detail_close_button"),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Cerrar meta de ahorro", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = { onSetClosed(false) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("goal_detail_reopen_button"),
                ) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reabrir meta de ahorro", fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayGoalContributionDialog(
    goalName: String,
    destinationAccount: AccountEntity?,
    allAccounts: List<AccountEntity>,
    contribution: GoalContributionEntity,
    hideBalances: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        actualAmount: Double,
        paidDateMillis: Long,
        fundingMode: GoalContributionFundingMode,
        sourceAccountId: Long?,
        note: String,
    ) -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val otherLiquidAccounts = remember(allAccounts, destinationAccount?.id) {
        allAccounts.filter { it.accountType.isLiquidAsset && it.id != destinationAccount?.id }
    }

    var amountExpression by remember {
        mutableStateOf(
            if (contribution.plannedAmount > 0.0) {
                AmountCalculatorEngine.normalizeInitialAmount(
                    contribution.plannedAmount.toBigDecimal().stripTrailingZeros().toPlainString()
                )
            } else ""
        )
    }
    var showCalculator by remember { mutableStateOf(false) }
    var paidDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var fundingMode by remember {
        mutableStateOf(
            if (otherLiquidAccounts.isNotEmpty()) GoalContributionFundingMode.TRANSFER_FROM_ACCOUNT
            else GoalContributionFundingMode.DEPOSIT_INCOME
        )
    }
    var selectedSourceAccountId by remember { mutableStateOf(otherLiquidAccounts.firstOrNull()?.id) }
    var note by remember { mutableStateOf(contribution.note) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val eval = remember(amountExpression) { AmountCalculatorEngine.evaluate(amountExpression) }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = paidDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                OutlinedButton(
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    onClick = {
                        pickerState.selectedDateMillis?.let { utcMs ->
                            paidDateMillis = DateMath.startOfDay(utcMs + 43_200_000L) + 43_200_000L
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
            Column {
                Text("Registrar aporte", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "$goalName · ${FinanceFormatters.shortDate(contribution.scheduledDateMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CalculatorAmountField(
                    label = "Monto real aportado (puede variar)",
                    expression = amountExpression,
                    isCalculatorOpen = showCalculator,
                    amountAccentColor = financeColors.income,
                    onOpenCalculator = { showCalculator = !showCalculator },
                    testTag = "pay_goal_amount_input",
                )

                AnimatedVisibility(visible = showCalculator) {
                    FinanceCalculatorKeypad(
                        expression = amountExpression,
                        amountAccentColor = financeColors.income,
                        onExpressionChange = {
                            amountExpression = it
                            errorMsg = null
                        },
                        onDone = { showCalculator = false },
                    )
                }

                // Payment date selector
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
                                text = FinanceFormatters.fullDate(paidDateMillis),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
                    }
                }

                // Funding Mode options
                Text(
                    text = "¿Cómo reflejar el dinero en \"${destinationAccount?.name ?: "tu cuenta"}\"?",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GoalContributionFundingMode.entries.forEach { mode ->
                        val enabled = mode != GoalContributionFundingMode.TRANSFER_FROM_ACCOUNT || otherLiquidAccounts.isNotEmpty()
                        val selected = fundingMode == mode
                        Surface(
                            color = if (selected) financeColors.raisedSurface else financeColors.elevatedSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else financeColors.subtleBorder,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = enabled) {
                                    fundingMode = mode
                                    errorMsg = null
                                },
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = mode.labelEs,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (!enabled) "Necesitas al menos otra cuenta líquida para transferir" else mode.descriptionEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (fundingMode == GoalContributionFundingMode.TRANSFER_FROM_ACCOUNT && otherLiquidAccounts.isNotEmpty()) {
                    AccountPickerField(
                        label = "Cuenta de origen",
                        accounts = otherLiquidAccounts,
                        selectedAccount = otherLiquidAccounts.firstOrNull { it.id == selectedSourceAccountId },
                        hideBalances = hideBalances,
                        onAccountSelected = { acc ->
                            if (acc != null) {
                                selectedSourceAccountId = acc.id
                            }
                        },
                        testTag = "pay_goal_source_account_picker",
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Nota (opcional)") },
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
                    if (fundingMode == GoalContributionFundingMode.TRANSFER_FROM_ACCOUNT && selectedSourceAccountId == null) {
                        errorMsg = "Selecciona una cuenta origen"
                        return@Button
                    }
                    onConfirm(amt, paidDateMillis, fundingMode, selectedSourceAccountId, note.trim())
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.testTag("confirm_pay_goal_button"),
            ) {
                Text("Confirmar aporte", fontWeight = FontWeight.Bold)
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
