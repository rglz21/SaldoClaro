package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.PillBadge
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.viewmodel.CreditCardSummary
import com.example.util.CreditCardPeriodHistoryItem
import com.example.util.FinanceFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditCardPeriodHistorySheet(
    summary: CreditCardSummary,
    hideBalances: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val history = remember(summary.periodHistory) { summary.periodHistory.take(10) }
    val totalBilled = remember(history) { history.sumOf { it.billedAmount } }
    val totalPaid = remember(history) { history.sumOf { it.paidAmount } }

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
                        text = "${summary.card.name} · Últimos ${history.size} periodos (corte día ${summary.card.cutoffDay})",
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Facturado (${history.size} ciclos)",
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
            }

            // Periods List (up to 10)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                history.forEachIndexed { index, item ->
                    CreditCardPeriodHistoryRow(
                        item = item,
                        hideBalances = hideBalances,
                        index = index,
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
    hideBalances: Boolean,
    index: Int,
) {
    val financeColors = LocalFinanceColors.current
    val statusText: String
    val statusTextColor = when {
        item.isCurrentPeriod -> {
            statusText = "Actual"
            MaterialTheme.colorScheme.onSurface
        }
        !item.hasActivity -> {
            statusText = "Sin movimientos"
            MaterialTheme.colorScheme.onSurfaceVariant
        }
        item.isFullyPaid -> {
            statusText = "Pagado"
            financeColors.income
        }
        item.paidAmount > 0.004 -> {
            statusText = "Pago parcial"
            financeColors.neutral
        }
        else -> {
            statusText = "Sin pago"
            financeColors.expense
        }
    }

    Surface(
        color = if (item.isCurrentPeriod) financeColors.elevatedSurface else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isCurrentPeriod) financeColors.interactiveBorder else financeColors.subtleBorder,
        ),
        modifier = Modifier
            .fillMaxWidth()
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
                                text = "Diferencia: -${FinanceFormatters.currency(item.netPending, hideBalances)}",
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
        }
    }
}
