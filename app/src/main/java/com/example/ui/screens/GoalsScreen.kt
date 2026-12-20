package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.GoalFilterMode
import com.example.ui.components.EmptyFinanceCard
import com.example.ui.components.PillBadge
import com.example.ui.components.accountTypeIcon
import com.example.ui.components.financeFilterChipBorder
import com.example.ui.components.financeFilterChipColors
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.viewmodel.FinanceUiState
import com.example.util.FinanceFormatters
import com.example.util.SavingsGoalHelper
import com.example.util.SavingsGoalSummary

@Composable
fun GoalsScreen(
    state: FinanceUiState,
    onCreateGoal: () -> Unit,
    onGoalClick: (Long) -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val financeColors = LocalFinanceColors.current
    var filterMode by remember { mutableStateOf(GoalFilterMode.ALL) }

    val allCount = state.goalSummaries.size
    val openCount = remember(state.goalSummaries) { state.goalSummaries.count { !it.goal.isClosed } }
    val closedCount = remember(state.goalSummaries) { state.goalSummaries.count { it.goal.isClosed } }

    val filteredSummaries = remember(state.goalSummaries, filterMode) {
        SavingsGoalHelper.filterSummaries(state.goalSummaries, filterMode)
    }

    val openSummaries = remember(state.goalSummaries) { state.goalSummaries.filter { !it.goal.isClosed } }
    val totalSavedOpen = remember(openSummaries) { openSummaries.sumOf { it.paidTotal } }
    val totalTargetOpen = remember(openSummaries) { openSummaries.sumOf { it.effectiveTarget } }
    val totalPendingOpen = remember(openSummaries) { openSummaries.sumOf { it.pendingTotal } }
    val globalProgress = if (totalTargetOpen > 0.0) {
        (totalSavedOpen / totalTargetOpen).coerceIn(0.0, 1.0).toFloat()
    } else 0f

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Overview KPI Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ahorrado en metas abiertas",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = FinanceFormatters.currency(totalSavedOpen, state.hideBalances),
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = if (totalSavedOpen > 0.004) financeColors.income else financeColors.neutral,
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenCalendar,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.interactiveBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("goals_open_calendar_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = "Ver aportes en calendario",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Calendario", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (totalTargetOpen > 0.0) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Avance global: ${(globalProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Objetivo: ${FinanceFormatters.currency(totalTargetOpen, state.hideBalances)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { globalProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = financeColors.raisedSurface,
                                strokeCap = StrokeCap.Round,
                            )
                        }
                    }

                    HorizontalDivider(color = financeColors.subtleBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GoalOverviewMetric(
                            label = "Abiertas",
                            value = "$openCount",
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        GoalOverviewMetric(
                            label = "Cerradas",
                            value = "$closedCount",
                            valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        GoalOverviewMetric(
                            label = "Pendiente",
                            value = FinanceFormatters.currency(totalPendingOpen, state.hideBalances),
                            valueColor = financeColors.neutral,
                            modifier = Modifier.weight(1.4f),
                        )
                    }
                }
            }
        }

        // Filter Chips: Todas / Abiertas / Cerradas
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GoalFilterMode.entries.forEach { mode ->
                    val count = when (mode) {
                        GoalFilterMode.ALL -> allCount
                        GoalFilterMode.OPEN -> openCount
                        GoalFilterMode.CLOSED -> closedCount
                    }
                    val selected = filterMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { filterMode = mode },
                        label = {
                            Text(
                                text = "${mode.labelEs} ($count)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        colors = financeFilterChipColors(),
                        border = financeFilterChipBorder(selected),
                        modifier = Modifier.testTag("goals_filter_${mode.name.lowercase()}"),
                    )
                }
            }
        }

        // Goals List or Empty State
        if (filteredSummaries.isEmpty()) {
            item {
                val (title, subtitle, actionLabel) = when (filterMode) {
                    GoalFilterMode.ALL -> Triple(
                        "Crea tu primera meta de ahorro",
                        "Define un objetivo, elige la cuenta donde guardarás tu dinero y programa aportes semanales, quincenales o mensuales visibles en tu calendario.",
                        "Crear meta de ahorro",
                    )
                    GoalFilterMode.OPEN -> Triple(
                        "No tienes metas abiertas",
                        "Crea una nueva meta o reabre una meta cerrada para seguir programando tus aportes.",
                        "Nueva meta",
                    )
                    GoalFilterMode.CLOSED -> Triple(
                        "No tienes metas cerradas",
                        "Cuando completes una meta o decidas cerrarla desde su detalle, aparecerá en este historial.",
                        null,
                    )
                }
                EmptyFinanceCard(
                    icon = Icons.Rounded.Flag,
                    title = title,
                    subtitle = subtitle,
                    actionLabel = actionLabel,
                    actionTestTag = "goals_empty_create_button",
                    onActionClick = if (actionLabel != null) onCreateGoal else null,
                )
            }
        } else {
            items(filteredSummaries, key = { "goal_${it.goal.id}" }) { summary ->
                SavingsGoalCard(
                    summary = summary,
                    hideBalances = state.hideBalances,
                    onClick = { onGoalClick(summary.goal.id) },
                )
            }
        }
    }
}

@Composable
private fun GoalOverviewMetric(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        modifier = modifier,
        color = financeColors.elevatedSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, financeColors.subtleBorder),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SavingsGoalCard(
    summary: SavingsGoalSummary,
    hideBalances: Boolean,
    onClick: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val goal = summary.goal

    val statusText = when {
        goal.isClosed -> "Cerrada"
        summary.isGoalReached -> "Meta alcanzada"
        else -> "Abierta"
    }
    val statusIcon = when {
        goal.isClosed -> Icons.Rounded.Lock
        summary.isGoalReached -> Icons.Rounded.CheckCircle
        else -> Icons.Rounded.Flag
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("goal_card_${goal.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (summary.isGoalReached && !goal.isClosed) 1.5.dp else 1.dp,
            color = if (summary.isGoalReached && !goal.isClosed) financeColors.activeBorder else financeColors.interactiveBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top Row: Icon + Name + Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(financeColors.elevatedSurface)
                        .border(1.dp, financeColors.subtleBorder, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = statusText,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = goal.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PillBadge(
                            text = statusText,
                            containerColor = financeColors.raisedSurface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                        PillBadge(
                            text = goal.contributionFrequency.shortLabelEs,
                            containerColor = financeColors.elevatedSurface,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (goal.isVariableAmount) {
                            PillBadge(
                                text = "Variable",
                                containerColor = financeColors.elevatedSurface,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    text = "${summary.progressPercent}%",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = if (summary.progressPercent >= 100) financeColors.income
                    else MaterialTheme.colorScheme.onSurface,
                )
            }

            // Progress Bar + Saved vs Target
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { summary.progressRatio.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = financeColors.raisedSurface,
                    strokeCap = StrokeCap.Round,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Ahorrado: ${FinanceFormatters.currency(summary.paidTotal, hideBalances)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.Bold,
                        color = if (summary.paidTotal > 0.004) financeColors.income else financeColors.neutral,
                    )
                    Text(
                        text = if (summary.effectiveTarget > 0.0) {
                            "Meta: ${FinanceFormatters.currency(summary.effectiveTarget, hideBalances)}"
                        } else {
                            "Sin monto fijo"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Account + Paid/Pending Counts
            Surface(
                color = financeColors.elevatedSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, financeColors.subtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = summary.account?.let { accountTypeIcon(it.accountType) }
                                    ?: Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = summary.account?.name ?: "Cuenta no encontrada",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (goal.startDateMillis != null || goal.endDateMillis != null) {
                            val dateRange = when {
                                goal.startDateMillis != null && goal.endDateMillis != null ->
                                    "${FinanceFormatters.shortDate(goal.startDateMillis)} – ${FinanceFormatters.shortDate(goal.endDateMillis)}"
                                goal.startDateMillis != null ->
                                    "Desde ${FinanceFormatters.shortDate(goal.startDateMillis)}"
                                else ->
                                    "Hasta ${FinanceFormatters.shortDate(goal.endDateMillis!!)}"
                            }
                            Text(
                                text = dateRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Realizados: ${summary.paidCount} · Pendientes: ${summary.pendingCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (summary.overdueCount > 0) {
                            Text(
                                text = "${summary.overdueCount} atrasado${if (summary.overdueCount > 1) "s" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = financeColors.expense,
                            )
                        }
                    }

                    if (!goal.isClosed && summary.nextPendingContribution != null) {
                        val next = summary.nextPendingContribution
                        HorizontalDivider(color = financeColors.subtleBorder)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Próximo: ${FinanceFormatters.shortDate(next.scheduledDateMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Text(
                                text = FinanceFormatters.currency(next.plannedAmount, hideBalances),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = financeColors.transfer,
                            )
                        }
                    }
                }
            }
        }
    }
}
