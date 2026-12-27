// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

import java.math.BigDecimal
import java.math.MathContext

/** Small, offline calculator for the command palette. It never evaluates scripts. */
object Calculator {
    fun result(query: String): String? {
        val input = query.filterNot(Char::isWhitespace).replace('×', '*').replace('÷', '/').replace('−', '-')
        if (input.length !in 3..100 || input.drop(1).none { it in "+-*/" }) return null
        val math = MathContext.DECIMAL64
        var pos = 0
        fun take(char: Char): Boolean {
            if (input.getOrNull(pos) != char) return false
            pos++
            return true
        }
        fun expression(level: Int): BigDecimal {
            if (level < 2) {
                var amount = expression(level + 1)
                val ops = if (level == 0) "+-" else "*/"
                while (pos < input.length && input[pos] in ops) {
                    val op = input[pos++]
                    val right = expression(level + 1)
                    amount = when (op) {
                        '+' -> amount.add(right, math)
                        '-' -> amount.subtract(right, math)
                        '*' -> amount.multiply(right, math)
                        else -> amount.divide(right, math)
                    }
                }
                return amount
            }
            val negative = take('-')
            val value = if (take('(')) expression(0).also { require(take(')')) } else {
                val start = pos
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
                input.substring(start, pos).toBigDecimal()
            }
            return if (negative) -value else value
        }
        return runCatching {
            expression(0).also { require(pos == input.length) }.stripTrailingZeros().toPlainString()
        }.getOrNull()
    }
}
