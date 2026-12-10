package com.example.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.AmountCalculatorEngine
import com.example.util.FinanceFormatters
import java.math.BigDecimal

/**
 * Interactive amount input display that replaces the system keyboard with FinanR's
 * built-in calculator keypad. Never opens the Android IME.
 */
@Composable
fun CalculatorAmountField(
    label: String,
    expression: String,
    isCalculatorOpen: Boolean,
    amountAccentColor: Color,
    onOpenCalculator: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "tx_amount_input",
) {
    val financeColors = LocalFinanceColors.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val evaluation = remember(expression) { AmountCalculatorEngine.evaluate(expression) }
    val formattedExpr = remember(expression) { AmountCalculatorEngine.formatDisplayExpression(expression) }

    val numericValue = evaluation.value?.toDouble() ?: 0.0
    val displayAmountColor = when {
        evaluation.errorMessage != null -> financeColors.expense
        expression.isEmpty() || numericValue == 0.0 -> financeColors.neutral
        numericValue < 0.0 -> financeColors.expense
        else -> amountAccentColor
    }

    val mainDisplayText = when {
        expression.isEmpty() -> "$0.00"
        !evaluation.hasOperator -> "$$expression"
        evaluation.value != null -> FinanceFormatters.currency(evaluation.value.toDouble())
        else -> "$0.00"
    }

    Surface(
        color = if (isCalculatorOpen) financeColors.elevatedSurface else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isCalculatorOpen) 1.5.dp else 1.dp,
            color = if (isCalculatorOpen) MaterialTheme.colorScheme.primary else financeColors.interactiveBorder,
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .testTag(testTag)
            .clickable {
                keyboardController?.hide()
                focusManager.clearFocus(force = true)
                onOpenCalculator()
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCalculatorOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (evaluation.hasOperator && formattedExpr.isNotBlank()) {
                    Text(
                        text = formattedExpr,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = if (evaluation.errorMessage != null) evaluation.errorMessage else mainDisplayText,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = displayAmountColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isCalculatorOpen) financeColors.raisedSurface else financeColors.elevatedSurface)
                    .border(
                        width = 1.dp,
                        color = if (isCalculatorOpen) MaterialTheme.colorScheme.primary else financeColors.interactiveBorder,
                        shape = RoundedCornerShape(11.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Calculate,
                    contentDescription = "Abrir calculadora",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

/**
 * Custom dark monochrome bordered financial calculator keypad docked inside transaction sheets.
 * Supports +, −, ×, ÷, %, decimal input, backspace, clear, instant evaluation (=), and done (✓).
 */
@Composable
fun FinanceCalculatorKeypad(
    expression: String,
    amountAccentColor: Color,
    onExpressionChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val financeColors = LocalFinanceColors.current
    val haptic = LocalHapticFeedback.current
    val evaluation = remember(expression) { AmountCalculatorEngine.evaluate(expression) }
    val formattedExpr = remember(expression) { AmountCalculatorEngine.formatDisplayExpression(expression) }
    val trailingOp = expression.lastOrNull()?.takeIf { AmountCalculatorEngine.isOperator(it) }

    fun press(action: () -> String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onExpressionChange(action())
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier
            .fillMaxWidth()
            .testTag("finance_calculator_keypad"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = financeColors.interactiveBorder)

            // Compact live formula & Done bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            evaluation.errorMessage != null -> evaluation.errorMessage
                            formattedExpr.isNotBlank() && evaluation.hasOperator ->
                                "$formattedExpr = ${evaluation.value?.let { FinanceFormatters.currency(it.toDouble()) } ?: ""}"
                            formattedExpr.isNotBlank() -> "$$formattedExpr"
                            else -> "Calculadora FinanR"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            evaluation.errorMessage != null -> financeColors.expense
                            evaluation.hasOperator && (evaluation.value ?: BigDecimal.ZERO) > BigDecimal.ZERO -> amountAccentColor
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (evaluation.hasOperator) {
                            onExpressionChange(AmountCalculatorEngine.commitEquals(expression))
                        }
                        onDone()
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.activeBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.raisedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("calc_done_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardHide,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Listo",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = financeColors.subtleBorder)

            // 5x4 Tactile Bordered Keypad Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Row 1: C, ⌫, %, ÷
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CalcKey(
                        label = "C",
                        kind = CalcKeyKind.UTILITY,
                        testTag = "calc_key_clear",
                        onClick = { press { AmountCalculatorEngine.clear() } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        icon = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "Borrar",
                        kind = CalcKeyKind.UTILITY,
                        testTag = "calc_key_backspace",
                        onClick = { press { AmountCalculatorEngine.backspace(expression) } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "%",
                        kind = CalcKeyKind.UTILITY,
                        testTag = "calc_key_percent",
                        onClick = { press { AmountCalculatorEngine.appendPercent(expression) } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "÷",
                        kind = CalcKeyKind.OPERATOR,
                        highlighted = trailingOp == AmountCalculatorEngine.OP_DIV,
                        testTag = "calc_key_div",
                        onClick = { press { AmountCalculatorEngine.appendOperator(expression, AmountCalculatorEngine.OP_DIV) } },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Row 2: 7, 8, 9, ×
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CalcKey(
                        label = "7",
                        testTag = "calc_key_7",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "7") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "8",
                        testTag = "calc_key_8",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "8") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "9",
                        testTag = "calc_key_9",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "9") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "×",
                        kind = CalcKeyKind.OPERATOR,
                        highlighted = trailingOp == AmountCalculatorEngine.OP_MUL,
                        testTag = "calc_key_mul",
                        onClick = { press { AmountCalculatorEngine.appendOperator(expression, AmountCalculatorEngine.OP_MUL) } },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Row 3: 4, 5, 6, −
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CalcKey(
                        label = "4",
                        testTag = "calc_key_4",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "4") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "5",
                        testTag = "calc_key_5",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "5") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "6",
                        testTag = "calc_key_6",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "6") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "−",
                        kind = CalcKeyKind.OPERATOR,
                        highlighted = trailingOp == AmountCalculatorEngine.OP_SUB,
                        testTag = "calc_key_sub",
                        onClick = { press { AmountCalculatorEngine.appendOperator(expression, AmountCalculatorEngine.OP_SUB) } },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Row 4: 1, 2, 3, +
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CalcKey(
                        label = "1",
                        testTag = "calc_key_1",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "1") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "2",
                        testTag = "calc_key_2",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "2") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "3",
                        testTag = "calc_key_3",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "3") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "+",
                        kind = CalcKeyKind.OPERATOR,
                        highlighted = trailingOp == AmountCalculatorEngine.OP_ADD,
                        testTag = "calc_key_add",
                        onClick = { press { AmountCalculatorEngine.appendOperator(expression, AmountCalculatorEngine.OP_ADD) } },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Row 5: 0, 00, ., = (or ✓ when already evaluated)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CalcKey(
                        label = "0",
                        testTag = "calc_key_0",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "0") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = "00",
                        testTag = "calc_key_00",
                        onClick = { press { AmountCalculatorEngine.appendDigit(expression, "00") } },
                        modifier = Modifier.weight(1f),
                    )
                    CalcKey(
                        label = ".",
                        testTag = "calc_key_dot",
                        onClick = { press { AmountCalculatorEngine.appendDecimalPoint(expression) } },
                        modifier = Modifier.weight(1f),
                    )
                    if (evaluation.hasOperator) {
                        CalcKey(
                            label = "=",
                            kind = CalcKeyKind.PRIMARY,
                            testTag = "calc_key_equals",
                            onClick = { press { AmountCalculatorEngine.commitEquals(expression) } },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        CalcKey(
                            icon = Icons.Rounded.Check,
                            contentDescription = "Confirmar monto",
                            kind = CalcKeyKind.PRIMARY,
                            testTag = "calc_key_confirm",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDone()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private enum class CalcKeyKind {
    DIGIT,
    UTILITY,
    OPERATOR,
    PRIMARY,
}

@Composable
private fun CalcKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    kind: CalcKeyKind = CalcKeyKind.DIGIT,
    highlighted: Boolean = false,
    testTag: String = "",
) {
    val financeColors = LocalFinanceColors.current

    val containerColor = when (kind) {
        CalcKeyKind.DIGIT -> MaterialTheme.colorScheme.surface
        CalcKeyKind.UTILITY -> financeColors.elevatedSurface
        CalcKeyKind.OPERATOR -> if (highlighted) MaterialTheme.colorScheme.primary else financeColors.raisedSurface
        CalcKeyKind.PRIMARY -> MaterialTheme.colorScheme.primary
    }

    val contentColor = when (kind) {
        CalcKeyKind.DIGIT -> MaterialTheme.colorScheme.onSurface
        CalcKeyKind.UTILITY -> MaterialTheme.colorScheme.onSurface
        CalcKeyKind.OPERATOR -> if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        CalcKeyKind.PRIMARY -> MaterialTheme.colorScheme.onPrimary
    }

    val borderColor = when {
        highlighted -> MaterialTheme.colorScheme.primary
        kind == CalcKeyKind.PRIMARY -> MaterialTheme.colorScheme.primary
        kind == CalcKeyKind.OPERATOR -> financeColors.activeBorder
        else -> financeColors.interactiveBorder
    }

    val borderWidth = if (highlighted || kind == CalcKeyKind.PRIMARY) 1.5.dp else 1.dp

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .height(52.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp),
                )
            } else if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMono,
                        fontSize = if (kind == CalcKeyKind.OPERATOR || kind == CalcKeyKind.PRIMARY) 22.sp else 19.sp,
                    ),
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}
