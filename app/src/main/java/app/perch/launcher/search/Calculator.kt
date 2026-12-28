package app.perch.launcher.search

import java.math.BigDecimal
import java.math.MathContext

/** Works out sums typed into search, such as `12*(3+4)`. Returns null for anything that isn't a sum. */
object Calculator {
    fun evaluate(input: String): String? {
        val text = input.replace(" ", "").replace('×', '*').replace('x', '*').replace('÷', '/').replace('−', '-').replace(",", "")
        if (text.length > 100 || text.none { it.isDigit() } || text.drop(1).none { it in "+-*/^%" }) return null
        return try {
            val parser = Parser(text)
            val value = parser.sum()
            if (parser.done) value.round(MathContext(12)).stripTrailingZeros().toPlainString().takeIf { it.length <= 24 } else null
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    private class Parser(private val text: String) {
        private var pos = 0
        val done get() = pos == text.length

        fun sum(): BigDecimal {
            var value = product()
            while (true) {
                value = when {
                    eat('+') -> value + product()
                    eat('-') -> value - product()
                    else -> return value
                }
            }
        }

        private fun product(): BigDecimal {
            var value = signed()
            while (true) {
                value = when {
                    eat('*') -> value * signed()
                    eat('/') -> value.divide(signed(), MathContext.DECIMAL64)
                    else -> return value
                }
            }
        }

        private fun signed(): BigDecimal = when {
            eat('-') -> signed().negate()
            eat('+') -> signed()
            else -> power()
        }

        private fun power(): BigDecimal {
            val base = percent()
            if (!eat('^')) return base
            val exponent = signed().intValueExact()
            if (exponent !in -999..999) throw ArithmeticException("Exponent out of range")
            return base.pow(exponent, MathContext.DECIMAL64)
        }

        private fun percent(): BigDecimal {
            var value = atom()
            while (eat('%')) value = value.movePointLeft(2)
            return value
        }

        private fun atom(): BigDecimal {
            if (eat('(')) return sum().also { if (!eat(')')) throw NumberFormatException("Missing bracket") }
            val start = pos
            while (pos < text.length && (text[pos].isDigit() || text[pos] == '.')) pos++
            return BigDecimal(text.substring(start, pos))
        }

        private fun eat(c: Char) = (pos < text.length && text[pos] == c).also { if (it) pos++ }
    }
}
