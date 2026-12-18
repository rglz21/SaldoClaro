package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountEntity
import com.example.data.model.CategoryEntity
import com.example.data.model.TransactionEntity
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.PillBadge
import com.example.ui.components.categoryIconByName
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.viewmodel.CreditCardSummary
import com.example.util.CreditCardPeriodHistoryItem
import com.example.util.CreditCardPeriodMsiCharge
import com.example.util.FinanceFormatters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditCardPeriodHistorySheet(
    summary: CreditCardSummary,
    allAccounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    hideBalances: Boolean,
    onDismiss: () -> Unit,
    onTransactionClick: (TransactionEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val history = remember(summary.periodHistory) { summary.periodHistory.take(10) }
    val totalBilled = remember(history) { history.sumOf { it.billedAmount } }
    val totalPaid = remember(history) { history.sumOf { it.paidAmount } }
    val accountMap = remember(allAccounts) { allAccounts.associateBy { it.id } }
    val categoryMap = remember(categories) { categories.associateBy { it.name.lowercase(Locale.ROOT) } }
    var expandedIndex by remember(summary.card.id) { mutableStateOf<Int?>(null) }

    GestureSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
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
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Histórico de periodos",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${summary.card.name} · Corte día ${summary.card.cutoffDay} · Pago día ${summary.card.paymentDueDay}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Aggregate Totals Card (10 periods)
            Surface(
                color = financeColors.elevatedSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("credit_history_totals_card"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Facturado (${history.size} periodos)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = FinanceFormatters.currency(totalBilled, hideBalances),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = if (totalBilled > 0.004) financeColors.expense else financeColors.neutral,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = "Total pagado",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = FinanceFormatters.currency(totalPaid, hideBalances),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = if (totalPaid > 0.004) financeColors.income else financeColors.neutral,
                            )
                        }
                    }
                    Text(
                        text = "El estado de pago se evalúa hasta la fecha límite de cada ciclo. Toca cualquier periodo para ver sus transacciones.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Periods List (up to 10)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                history.forEachIndexed { index, item ->
                    val isExpanded = expandedIndex == index
                    CreditCardPeriodHistoryRow(
                        item = item,
                        accountMap = accountMap,
                        categoryMap = categoryMap,
                        hideBalances = hideBalances,
                        index = index,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            expandedIndex = if (isExpanded) null else index
                        },
                        onTransactionClick = onTransactionClick,
                    )
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = financeColors.elevatedSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("credit_history_close_button"),
            ) {
                Text("Cerrar")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CreditCardPeriodHistoryRow(
    item: CreditCardPeriodHistoryItem,
    accountMap: Map<Long, AccountEntity>,
    categoryMap: Map<String, CategoryEntity>,
    hideBalances: Boolean,
    index: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onTransactionClick: (TransactionEntity) -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val statusText: String
    val statusTextColor = when {
        item.isFullyPaid && item.isCurrentPeriod -> {
            statusText = "Actual · Pagado"
            financeColors.income
        }
        item.isFullyPaid -> {
            statusText = "Pagado"
            financeColors.income
        }
        item.isPartiallyPaid -> {
            statusText = "Pago parcial"
            financeColors.neutral
        }
        item.isUnpaid && item.isPastDueDate -> {
            statusText = "No pagado"
            financeColors.expense
        }
        item.isUnpaid && !item.isCurrentPeriod -> {
            statusText = "Por pagar"
            MaterialTheme.colorScheme.onSurface
        }
        item.isCurrentPeriod -> {
            statusText = "Actual"
            MaterialTheme.colorScheme.onSurface
        }
        else -> {
            statusText = "Sin movimientos"
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        color = if (item.isCurrentPeriod || isExpanded) financeColors.elevatedSurface else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isExpanded -> financeColors.activeBorder
                item.isCurrentPeriod -> financeColors.interactiveBorder
                else -> financeColors.subtleBorder
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggleExpand)
            .testTag("credit_history_period_row_$index"),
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.cycleRange.labelEs,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (item.cycleRange.yearLabel.isNotBlank()) {
                            Text(
                                text = item.cycleRange.yearLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = "Fecha límite de pago: ${item.paymentDueDateLabelEs}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                PillBadge(
                    text = statusText,
                    containerColor = financeColors.raisedSurface,
                    contentColor = statusTextColor,
                )
            }

            HorizontalDivider(color = financeColors.subtleBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Facturado",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = FinanceFormatters.currency(item.billedAmount, hideBalances),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold,
                        color = if (item.billedAmount > 0.004) financeColors.expense else financeColors.neutral,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = "Total pagado",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = FinanceFormatters.currency(item.paidAmount, hideBalances),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold,
                        color = if (item.paidAmount > 0.004) financeColors.income else financeColors.neutral,
                    )
                }
            }

            val extraPaid = item.paidAmount - item.billedAmount
            if (item.msiInstallments > 0.004 || item.netPending > 0.004 || extraPaid > 0.004) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.msiInstallments > 0.004) {
                        Text(
                            text = "Consumos ${FinanceFormatters.currency(item.regularExpenses, hideBalances)} · MSI ${FinanceFormatters.currency(item.msiInstallments, hideBalances)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    when {
                        item.netPending > 0.004 -> {
                            Text(
                                text = "Pendiente: -${FinanceFormatters.currency(item.netPending, hideBalances)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.SemiBold,
                                color = financeColors.expense,
                            )
                        }
                        extraPaid > 0.004 -> {
                            Text(
                                text = "Abono extra: +${FinanceFormatters.currency(extraPaid, hideBalances)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.SemiBold,
                                color = financeColors.income,
                            )
                        }
                    }
                }
            }

            // Expand / Collapse indicator strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val txCountLabel = when (item.movementCount) {
                    0 -> "Sin transacciones"
                    1 -> "1 transacción · ${if (isExpanded) "Ocultar" else "Ver detalle"}"
                    else -> "${item.movementCount} transacciones · ${if (isExpanded) "Ocultar" else "Ver detalle"}"
                }
                Text(
                    text = txCountLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) "Ocultar transacciones" else "Ver transacciones del periodo",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            // Expandable Period Transactions Section
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("credit_history_period_transactions_$index"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = financeColors.interactiveBorder)

                    if (item.movementCount == 0) {
                        Text(
                            text = "No se registraron consumos ni pagos en este periodo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    } else {
                        if (item.regularExpenseTransactions.isNotEmpty() || item.msiCharges.isNotEmpty()) {
                            Text(
                                text = "Consumos y cuotas MSI (${item.cycleRange.labelEs})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            item.regularExpenseTransactions.forEach { tx ->
                                PeriodExpenseTransactionItem(
                                    tx = tx,
                                    categoryMap = categoryMap,
                                    hideBalances = hideBalances,
                                    onClick = { onTransactionClick(tx) },
                                )
                            }
                            item.msiCharges.forEach { charge ->
                                PeriodMsiChargeItem(
                                    charge = charge,
                                    hideBalances = hideBalances,
                                )
                            }
                        }

                        if (item.paymentTransactions.isNotEmpty()) {
                            Text(
                                text = "Pagos aplicados (hasta ${item.paymentDueDateLabelEs})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            item.paymentTransactions.forEach { tx ->
                                PeriodPaymentTransactionItem(
                                    tx = tx,
                                    accountMap = accountMap,
                                    hideBalances = hideBalances,
                                    onClick = { onTransactionClick(tx) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodExpenseTransactionItem(
    tx: TransactionEntity,
    categoryMap: Map<String, CategoryEntity>,
    hideBalances: Boolean,
    onClick: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val catMeta = categoryMap[tx.categoryLabel.lowercase(Locale.ROOT)]
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, financeColors.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(financeColors.raisedSurface)
                    .border(1.dp, financeColors.subtleBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIconByName(tx.categoryLabel, catMeta?.iconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${FinanceFormatters.shortDate(tx.dateMillis)} · ${tx.categoryLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "-${FinanceFormatters.currency(tx.amount, hideBalances)}",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = financeColors.expense,
            )
        }
    }
}

@Composable
private fun PeriodMsiChargeItem(
    charge: CreditCardPeriodMsiCharge,
    hideBalances: Boolean,
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, financeColors.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(financeColors.raisedSurface)
                    .border(1.dp, financeColors.subtleBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreditCard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = charge.description,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Cuota MSI ${charge.installmentNumber}/${charge.totalMonths} · Compra ${FinanceFormatters.shortDate(charge.purchaseDateMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "-${FinanceFormatters.currency(charge.amount, hideBalances)}",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = financeColors.expense,
            )
        }
    }
}

@Composable
private fun PeriodPaymentTransactionItem(
    tx: TransactionEntity,
    accountMap: Map<Long, AccountEntity>,
    hideBalances: Boolean,
    onClick: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val fromName = accountMap[tx.accountId]?.name
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, financeColors.subtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(financeColors.raisedSurface)
                    .border(1.dp, financeColors.subtleBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tx.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(FinanceFormatters.shortDate(tx.dateMillis))
                        if (!fromName.isNullOrBlank()) {
                            append(" · Desde $fromName")
                        } else {
                            append(" · ${tx.categoryLabel}")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "+${FinanceFormatters.currency(tx.amount, hideBalances)}",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = financeColors.income,
            )
        }
    }
}
