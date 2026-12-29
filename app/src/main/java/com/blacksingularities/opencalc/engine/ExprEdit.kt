package com.blacksingularities.opencalc.engine

/** Edycja wyrażenia klawiszami – czyste funkcje na tekście, bez stanu ekranu. */
object ExprEdit {
    private const val POSTFIX = "!%°²³⁻¹"

    /** Czy klawisz wciśnięty po „=” działa na wyniku (operator), a nie zaczyna nowe wyrażenie. */
    fun continuesResult(s: String) = s.isNotEmpty() && s[0] in "+−×÷^%!²³⁻°)" || s == "mod"

    /**
     * Dopisuje operator do wyniku. Potęga i silnia wiążą mocniej niż minus, więc ujemny wynik
     * dostaje nawias: −5 i x² to (−5)² = 25, a nie −5² = −25.
     */
    fun afterResult(result: String, s: String): String =
        if (result.startsWith("−") && s[0] in "^!²³⁻") "($result)$s" else result + s

    /** Zmiana znaku ostatniej liczby, nawiasu lub funkcji przed kursorem; zwraca tekst i nowy kursor. */
    fun negate(expr: String, cursor: Int): Pair<String, Int> {
        val start = operandStart(expr.substring(0, cursor))
        val prev = expr.getOrNull(start - 1)
        val prevPrev = expr.getOrNull(start - 2)
        return if (prev == '−' && (prevPrev == null || prevPrev in "+−×÷^(,d")) {
            expr.removeRange(start - 1, start) to cursor - 1
        } else {
            expr.substring(0, start) + "−" + expr.substring(start) to cursor + 1
        }
    }

    private fun operandStart(before: String): Int {
        var i = before.length
        while (i > 0 && before[i - 1] in POSTFIX) i--
        if (i > 0 && before[i - 1] == ')') {
            var depth = 0
            var j = i
            while (j > 0) {
                j--
                if (before[j] == ')') depth++ else if (before[j] == '(' && --depth == 0) break
            }
            // Nawias bez pary: nie wiadomo, co jest argumentem.
            if (depth != 0) return before.length
            i = j
        }
        val end = i
        while (i > 0 && isOperandChar(before, i - 1)) i--
        // 7mod3: operandem jest samo 3, „mod” to operator.
        val mod = before.substring(i, end).lastIndexOf("mod")
        if (mod > 0) return i + mod + 3
        while (i > 0 && before[i - 1] in "√∛") i--
        return i
    }

    private fun isOperandChar(s: String, i: Int): Boolean =
        s[i].isLetterOrDigit() && s[i] !in POSTFIX || s[i] == '.' || s[i] in "πφτ" ||
            // Znak wykładnika w zapisie naukowym: 2E−5.
            (s[i] in "+−" && i >= 2 && s[i - 1] == 'E' && s[i - 2].isDigit())
}
