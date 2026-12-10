package com.example

import com.example.util.AmountCalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AmountCalculatorEngineTest {

    @Test
    fun `basic arithmetic and operator precedence`() {
        assertEquals("0.3", AmountCalculatorEngine.evaluate("0.1+0.2").formattedResult)
        assertEquals("20", AmountCalculatorEngine.evaluate("10+5×2").formattedResult)
        assertEquals("14.5", AmountCalculatorEngine.evaluate("20−5.5").formattedResult)
        assertEquals("33.33", AmountCalculatorEngine.evaluate("100÷3").formattedResult)
    }

    @Test
    fun `financial percentage operations`() {
        // Add 15% tip/tax
        assertEquals("115", AmountCalculatorEngine.evaluate("100+15%").formattedResult)
        // Subtract 20% discount
        assertEquals("160", AmountCalculatorEngine.evaluate("200−20%").formattedResult)
        // Multiply by 15%
        assertEquals("30", AmountCalculatorEngine.evaluate("200×15%").formattedResult)
        // Divide by 25%
        assertEquals("200", AmountCalculatorEngine.evaluate("50÷25%").formattedResult)
        // Standalone percentage
        assertEquals("0.5", AmountCalculatorEngine.evaluate("50%").formattedResult)
        // Chained addition + discount
        assertEquals("135", AmountCalculatorEngine.evaluate("100+50−10%").formattedResult)
    }

    @Test
    fun `division by zero returns error safely`() {
        val result = AmountCalculatorEngine.evaluate("50÷0")
        assertNull(result.value)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun `input editing guards and operator replacement`() {
        var expr = ""
        expr = AmountCalculatorEngine.appendDigit(expr, "1")
        expr = AmountCalculatorEngine.appendDigit(expr, "2")
        expr = AmountCalculatorEngine.appendDecimalPoint(expr)
        expr = AmountCalculatorEngine.appendDecimalPoint(expr) // duplicate ignored
        expr = AmountCalculatorEngine.appendDigit(expr, "5")
        expr = AmountCalculatorEngine.appendOperator(expr, AmountCalculatorEngine.OP_ADD)
        expr = AmountCalculatorEngine.appendOperator(expr, AmountCalculatorEngine.OP_MUL) // replaces +
        expr = AmountCalculatorEngine.appendDigit(expr, "2")
        assertEquals("12.5×2", expr)
        assertEquals("25", AmountCalculatorEngine.commitEquals(expr))
    }
}
