package com.example.util

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Financial calculator engine with exact BigDecimal arithmetic supporting:
 * addition (+), subtraction (−), multiplication (×), division (÷), and percentage (%).
 *
 * Percentage semantics follow standard financial calculator conventions:
 *  - `100 + 15%` -> `100 + (100 * 0.15) = 115`
 *  - `200 - 20%` -> `200 - (200 * 0.20) = 160`
 *  - `200 × 15%` -> `200 * 0.15 = 30`
 *  - `50 ÷ 25%`  -> `50 / 0.25 = 200`
 *  - `50%`       -> `0.5`
 */
object AmountCalculatorEngine {

    const val OP_ADD = '+'
    const val OP_SUB = '−'
    const val OP_MUL = '×'
    const val OP_DIV = '÷'

    private val OPERATORS = setOf(OP_ADD, OP_SUB, OP_MUL, OP_DIV)
    private val MATH_CTX = MathContext(12, RoundingMode.HALF_UP)

    data class EvaluationResult(
        val value: BigDecimal?,
        val formattedResult: String,
        val hasOperator: Boolean,
        val errorMessage: String? = null,
    )

    fun normalizeInitialAmount(raw: String): String {
        val cleaned = raw.trim().replace(',', '.')
        if (cleaned.isEmpty()) return ""
        val parsed = cleaned.toBigDecimalOrNull() ?: return ""
        if (parsed.compareTo(BigDecimal.ZERO) == 0) return ""
        return formatCleanDecimal(parsed, maxDecimals = 2)
    }

    fun isOperator(ch: Char): Boolean = ch in OPERATORS

    fun hasPendingOperation(expression: String): Boolean {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.anyIndexed { index, ch ->
            (index > 0 && ch in OPERATORS) || ch == '%'
        }
    }

    fun appendDigit(expression: String, digit: String): String {
        if (digit.isEmpty() || !digit.all(Char::isDigit)) return expression
        var expr = expression
        if (expr.endsWith('%')) {
            expr += OP_MUL
        }
        val currentToken = currentNumberToken(expr)
        // Avoid leading zeros like "00" or "05" (allow "0." though)
        if (currentToken == "0") {
            if (digit == "0" || digit == "00") return expr
            return expr.dropLast(1) + digit
        }
        if (currentToken.isEmpty() && digit == "00") {
            return expr + "0"
        }
        // Cap individual number token length to prevent absurd overflows
        if (currentToken.replace(".", "").length + digit.length > 11) {
            return expr
        }
        return expr + digit
    }

    fun appendDecimalPoint(expression: String): String {
        var expr = expression
        if (expr.endsWith('%')) {
            expr += OP_MUL
        }
        val currentToken = currentNumberToken(expr)
        if (currentToken.contains('.')) return expr
        return if (currentToken.isEmpty()) {
            expr + "0."
        } else {
            expr + "."
        }
    }

    fun appendOperator(expression: String, operator: Char): String {
        if (operator !in OPERATORS) return expression
        if (expression.isEmpty()) return ""
        val last = expression.last()
        return when {
            last in OPERATORS -> expression.dropLast(1) + operator
            last == '.' -> expression.dropLast(1) + operator
            else -> expression + operator
        }
    }

    fun appendPercent(expression: String): String {
        if (expression.isEmpty()) return ""
        val last = expression.last()
        if (last in OPERATORS || last == '%') return expression
        if (last == '.') return expression.dropLast(1) + '%'
        return expression + '%'
    }

    fun backspace(expression: String): String {
        if (expression.isEmpty()) return ""
        return expression.dropLast(1)
    }

    fun clear(): String = ""

    fun formatDisplayExpression(expression: String): String {
        if (expression.isEmpty()) return ""
        val sb = StringBuilder()
        expression.forEachIndexed { idx, ch ->
            if (idx > 0 && ch in OPERATORS) {
                sb.append(' ').append(ch).append(' ')
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun evaluate(expression: String): EvaluationResult {
        val raw = expression.trim()
        if (raw.isEmpty()) {
            return EvaluationResult(
                value = BigDecimal.ZERO,
                formattedResult = "",
                hasOperator = false,
            )
        }

        // Strip trailing dangling operator or decimal point for smooth live preview
        var working = raw
        while (working.isNotEmpty() && (working.last() in OPERATORS || working.last() == '.')) {
            working = working.dropLast(1)
        }
        if (working.isEmpty()) {
            return EvaluationResult(
                value = BigDecimal.ZERO,
                formattedResult = "",
                hasOperator = hasPendingOperation(raw),
            )
        }

        return try {
            val result = evaluateSanitized(working)
            val rounded = roundForCurrency(result)
            EvaluationResult(
                value = rounded,
                formattedResult = formatCleanDecimal(rounded, maxDecimals = 2),
                hasOperator = hasPendingOperation(raw),
            )
        } catch (_: ArithmeticException) {
            EvaluationResult(
                value = null,
                formattedResult = "",
                hasOperator = hasPendingOperation(raw),
                errorMessage = "No se puede dividir entre 0",
            )
        } catch (_: Exception) {
            EvaluationResult(
                value = null,
                formattedResult = "",
                hasOperator = hasPendingOperation(raw),
                errorMessage = "Expresión no válida",
            )
        }
    }

    fun commitEquals(expression: String): String {
        val eval = evaluate(expression)
        if (eval.value == null || eval.errorMessage != null) return expression
        val nonNegative = if (eval.value < BigDecimal.ZERO) BigDecimal.ZERO else eval.value
        return if (nonNegative.compareTo(BigDecimal.ZERO) == 0) {
            ""
        } else {
            formatCleanDecimal(nonNegative, maxDecimals = 2)
        }
    }

    private data class NumberToken(
        val value: BigDecimal,
        val isPercent: Boolean,
    )

    private fun evaluateSanitized(expr: String): BigDecimal {
        val numbers = mutableListOf<NumberToken>()
        val ops = mutableListOf<Char>()

        var i = 0
        while (i < expr.length) {
            var negativeSign = false
            if (i == 0 && (expr[i] == '-' || expr[i] == OP_SUB)) {
                negativeSign = true
                i++
            }
            val start = i
            while (i < expr.length && (expr[i].isDigit() || expr[i] == '.')) {
                i++
            }
            if (i == start) {
                throw IllegalArgumentException("Número esperado en posición $i")
            }
            var num = BigDecimal(expr.substring(start, i))
            if (negativeSign) num = num.negate()

            var isPct = false
            if (i < expr.length && expr[i] == '%') {
                isPct = true
                i++
            }
            numbers.add(NumberToken(num, isPct))

            if (i < expr.length) {
                val op = expr[i]
                if (op !in OPERATORS) {
                    throw IllegalArgumentException("Operador inválido: $op")
                }
                ops.add(op)
                i++
            }
        }

        if (numbers.isEmpty()) return BigDecimal.ZERO

        // Pass 1: Collapse multiplication and division left-to-right (higher precedence).
        // Percentages inside × or ÷ convert directly to value / 100.
        val addSubNumbers = mutableListOf<NumberToken>()
        val addSubOps = mutableListOf<Char>()

        var accToken = numbers[0]
        for (idx in ops.indices) {
            val op = ops[idx]
            val next = numbers[idx + 1]
            if (op == OP_MUL || op == OP_DIV) {
                val leftVal = if (accToken.isPercent) {
                    accToken.value.divide(BigDecimal(100), MATH_CTX)
                } else {
                    accToken.value
                }
                val rightVal = if (next.isPercent) {
                    next.value.divide(BigDecimal(100), MATH_CTX)
                } else {
                    next.value
                }
                val combined = if (op == OP_MUL) {
                    leftVal.multiply(rightVal, MATH_CTX)
                } else {
                    if (rightVal.compareTo(BigDecimal.ZERO) == 0) {
                        throw ArithmeticException("Division by zero")
                    }
                    leftVal.divide(rightVal, MATH_CTX)
                }
                accToken = NumberToken(combined, isPercent = false)
            } else {
                addSubNumbers.add(accToken)
                addSubOps.add(op)
                accToken = next
            }
        }
        addSubNumbers.add(accToken)

        // Pass 2: Evaluate addition and subtraction left-to-right.
        // For `+ X%` or `− X%`, apply X% relative to the running base total.
        var total = if (addSubNumbers[0].isPercent) {
            addSubNumbers[0].value.divide(BigDecimal(100), MATH_CTX)
        } else {
            addSubNumbers[0].value
        }

        for (idx in addSubOps.indices) {
            val op = addSubOps[idx]
            val next = addSubNumbers[idx + 1]
            val delta = if (next.isPercent) {
                total.multiply(next.value, MATH_CTX).divide(BigDecimal(100), MATH_CTX)
            } else {
                next.value
            }
            total = if (op == OP_ADD) {
                total.add(delta, MATH_CTX)
            } else {
                total.subtract(delta, MATH_CTX)
            }
        }

        return total
    }

    private fun currentNumberToken(expression: String): String {
        val lastOpIdx = expression.indexOfLast { it in OPERATORS }
        return if (lastOpIdx == -1) expression else expression.substring(lastOpIdx + 1)
    }

    private fun roundForCurrency(value: BigDecimal): BigDecimal {
        return value.setScale(2, RoundingMode.HALF_UP)
    }

    private fun formatCleanDecimal(value: BigDecimal, maxDecimals: Int): String {
        val scaled = value.setScale(maxDecimals, RoundingMode.HALF_UP).stripTrailingZeros()
        // Avoid scientific notation like "1E+2"
        return if (scaled.compareTo(BigDecimal.ZERO) == 0) {
            "0"
        } else {
            scaled.toPlainString()
        }
    }

    private inline fun String.anyIndexed(predicate: (Int, Char) -> Boolean): Boolean {
        for (idx in indices) {
            if (predicate(idx, this[idx])) return true
        }
        return false
    }
}
