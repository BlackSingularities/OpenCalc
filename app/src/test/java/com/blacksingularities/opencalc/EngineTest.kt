package com.blacksingularities.opencalc

import com.blacksingularities.opencalc.engine.Analysis
import com.blacksingularities.opencalc.engine.Calc
import com.blacksingularities.opencalc.engine.AngleMode
import com.blacksingularities.opencalc.engine.CalcException
import com.blacksingularities.opencalc.engine.EvalContext
import com.blacksingularities.opencalc.engine.ExprEdit
import com.blacksingularities.opencalc.engine.Finance
import com.blacksingularities.opencalc.engine.Func
import com.blacksingularities.opencalc.engine.NumMode
import com.blacksingularities.opencalc.engine.solveLinear
import com.blacksingularities.opencalc.ui.splitMoney
import com.blacksingularities.opencalc.update.parseRelease
import com.blacksingularities.opencalc.engine.Fmt
import com.blacksingularities.opencalc.engine.Fraction
import com.blacksingularities.opencalc.engine.Matrix
import com.blacksingularities.opencalc.engine.NumberStyle
import com.blacksingularities.opencalc.engine.Roman
import com.blacksingularities.opencalc.engine.Stats
import com.blacksingularities.opencalc.engine.Units
import com.blacksingularities.opencalc.engine.convert
import com.blacksingularities.opencalc.engine.evaluate
import com.blacksingularities.opencalc.i18n.I18n
import com.blacksingularities.opencalc.i18n.tr
import com.blacksingularities.opencalc.ui.PolishWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EngineTest {
    private val deg = EvalContext(AngleMode.DEG)
    private fun ev(s: String, c: EvalContext = EvalContext()) = evaluate(s, c)

    @Test fun arithmetic() {
        assertEquals(14.0, ev("2+3×4"), 1e-12)
        assertEquals(20.0, ev("(2+3)×4"), 1e-12)
        assertEquals(-4.0, ev("−2^2"), 1e-12)
        assertEquals(512.0, ev("2^3^2"), 1e-12)
        assertEquals(2.5, ev("5÷2"), 1e-12)
        assertEquals(1.0, ev("7 mod 3"), 1e-12)
        assertEquals(0.0015, ev("1.5E−3"), 1e-15)
    }

    @Test fun implicitAndPostfix() {
        assertEquals(2 * Math.PI, ev("2π"), 1e-12)
        assertEquals(15.0, ev("3(4+1)"), 1e-12)
        assertEquals(120.0, ev("5!"), 1e-12)
        assertEquals(9.0, ev("3²"), 1e-12)
        assertEquals(0.25, ev("4⁻¹"), 1e-12)
        assertEquals(6.0, ev("|−6|"), 1e-12)
        assertEquals(4.0, ev("√16"), 1e-12)
        assertEquals(5.0, ev("(2+3"), 1e-12)
    }

    @Test fun percent() {
        assertEquals(220.0, ev("200+10%"), 1e-9)
        assertEquals(180.0, ev("200−10%"), 1e-9)
        assertEquals(20.0, ev("200×10%"), 1e-9)
    }

    @Test fun trigonometry() {
        assertEquals(0.5, ev("sin(30)", deg), 1e-12)
        assertEquals(0.0, ev("sin(180)", deg), 0.0)
        assertEquals(1.0, ev("sin(π/2)"), 1e-12)
        assertEquals(30.0, ev("asin(0.5)", deg), 1e-9)
        assertEquals(0.5, ev("sin30", deg), 1e-12)
        assertEquals(0.5, ev("sin(30°)"), 1e-12)
    }

    @Test fun functionsAndVariables() {
        assertEquals(3.0, ev("log(1000)"), 1e-12)
        assertEquals(3.0, ev("log(8, 2)"), 1e-12)
        assertEquals(10.0, ev("nCr(5, 2)"), 1e-12)
        assertEquals(12.0, ev("gcd(36, 48)"), 1e-12)
        assertEquals(-2.0, ev("∛(−8)"), 1e-12)
        val c = EvalContext(vars = mapOf("x" to 3.0, "Ans" to 10.0))
        assertEquals(9.0 * Math.sin(3.0) / 2 + 9.0, ev("3xsin(x)/2 + x²", c), 1e-12)
        assertEquals(20.0, ev("2Ans", c), 1e-12)
    }

    @Test fun errors() {
        assertThrows(CalcException::class.java) { ev("1/0") }
        assertThrows(CalcException::class.java) { ev("2+") }
        assertThrows(CalcException::class.java) { ev("foo(2)") }
        assertThrows(CalcException::class.java) { ev("ln(−1)") }
    }

    @Test fun formatting() {
        val s = NumberStyle()
        assertEquals("1 234,5", Fmt.number(1234.5, s))
        assertEquals("0,3", Fmt.number(0.1 + 0.2, s))
        assertEquals("−2", Fmt.number(-2.0, s))
        assertEquals("1,5×10⁻¹²", Fmt.number(1.5e-12, s))
        assertEquals("3/8", Fraction.of(0.375).toString())
        assertEquals("1 3/4", Fraction.of(1.75)!!.mixed())
    }

    @Test fun analysis() {
        val roots = Analysis.solve("x^2 − 2", AngleMode.RAD, -5.0, 5.0)
        assertEquals(2, roots.size)
        assertEquals(Math.sqrt(2.0), roots[1], 1e-9)
        assertEquals(1.0 / 3, Analysis.integral({ it * it }, 0.0, 1.0), 1e-9)
        assertEquals(3.0, Analysis.derivative({ it * it * it }, 1.0), 1e-6)
        val q = Analysis.quadratic(1.0, -3.0, 2.0)
        assertEquals(listOf(1.0, 2.0), q.map { it.re })
        val c = Analysis.cubic(1.0, -6.0, 11.0, -6.0)
        assertEquals(listOf(1.0, 2.0, 3.0), c.map { Math.rint(it.re * 1e6) / 1e6 })
    }

    @Test fun tools() {
        val st = Stats.of(listOf(1.0, 2.0, 3.0, 4.0))
        assertEquals(2.5, st.mean, 1e-12)
        assertEquals(2.5, st.median, 1e-12)
        val m = Matrix(2, 2, arrayOf(doubleArrayOf(4.0, 7.0), doubleArrayOf(2.0, 6.0)))
        assertEquals(10.0, m.determinant(), 1e-12)
        assertEquals(0.6, m.inverse()[0, 0], 1e-12)
        assertEquals("MMXXVI", Roman.toRoman(2026))
        assertEquals(1994, Roman.fromRoman("MCMXCIV"))
        val loan = Finance.loan(100_000.0, 6.0, 120, decreasing = false)
        assertEquals(1110.21, loan.firstPayment, 0.01)
        val temp = Units.categories.first { it.id == "temperature" }
        assertEquals(212.0, convert(100.0, temp.units[0], temp.units[1]), 1e-9)
        assertEquals("dwa tysiące dwadzieścia sześć", PolishWords.say(2026))
        assertEquals("milion pięćset tysięcy", PolishWords.say(1_500_000))
    }

    @Test
    fun exactDecimal() {
        val s = NumberStyle(digits = 15)
        fun shown(e: String) = Calc.compute(e, EvalContext()).shown(s)
        assertEquals("0,3", shown("0.1+0.2"))
        assertEquals("1", shown("1/3*3"))
        assertEquals("2432902008176640000", Calc.compute("20!", EvalContext()).exact!!.toPlainString())
        assertEquals("220", shown("200+10%"))
    }

    @Test
    fun complexNumbers() {
        val s = NumberStyle()
        fun shown(e: String) = Calc.compute(e, EvalContext()).shown(s)
        assertEquals("−1", shown("i^2"))
        assertEquals("2i", shown("sqrt(-4)+0i"))
        assertEquals("3 + 4i", shown("(1+2i)^2+6"))
        assertEquals("5", shown("abs(3+4i)"))
        assertEquals("1 − i", shown("conj(1+i)"))
    }

    @Test
    fun englishDictionaryTemplates() {
        I18n.setting = "en"
        assertEquals("Memory: 12", tr("Pamięć: 12"))
        assertEquals("Unknown name “qq”", tr("Nieznana nazwa „qq”"))
        assertEquals("Copied: 5", tr("Skopiowano: {}", "5"))
        I18n.setting = "pl"
        assertEquals("Pamięć: 12", tr("Pamięć: 12"))
    }

    private fun calc(s: String, style: NumberStyle = NumberStyle()) = Calc.compute(s, deg).shown(style)

    @Test(timeout = 5000) fun hugeInputsFinish() {
        assertEquals("∞", calc("nPr(99999999999,99999999999)"))
        assertEquals("∞", calc("nCr(99999999999,50000000000)"))
        runCatching { calc("9E9999999mod7") }
        runCatching { calc("floor(9E9999999)") }
        assertEquals("1×10⁹⁹⁹⁹⁹⁹⁹⁹⁹", calc("1E999999999", NumberStyle(mode = NumMode.FIXED)))
        assertEquals("1", calc("(".repeat(90) + "1"))
        listOf("(", "−", "√", "sin(", "|", "2^").forEach { p ->
            assertThrows(CalcException::class.java) { calc(p.repeat(900) + "1") }
        }
        assertThrows(CalcException::class.java) { calc("(".repeat(50_000)) }
        // Wątek z małym stosem, jak na Androidzie: przepełnienie to błąd wyrażenia, nie awaria.
        var small: Throwable? = null
        Thread(null, { small = runCatching { calc("1" + "+1".repeat(998)) }.exceptionOrNull() }, "small", 128 * 1024).apply { start(); join() }
        assertEquals(true, small == null || small is CalcException)
        assertEquals("999", calc("1" + "+1".repeat(998)))
        listOf("%", "°", "²").forEach { runCatching { calc("1" + it.repeat(1990)) } }
        assertThrows(CalcException::class.java) { calc("randint(1,1E19)") }
    }

    @Test fun integerFunctions() {
        assertEquals(9999999999.0 * 9999999998.0, ev("lcm(9999999999,9999999998)"), 1e6)
        assertEquals(12.0, ev("lcm(−4,6)"), 0.0)
        assertEquals(0.0, ev("lcm(0,6)"), 0.0)
        assertThrows(CalcException::class.java) { ev("gcd(1E30,7)") }
        assertEquals(20.0, ev("nPr(5,2)"), 0.0)
    }

    @Test fun trigonometryEdges() {
        listOf("sec(90)", "csc(180)", "tan(90)", "tan(270)", "tan(36090)", "cot(720)").forEach { s ->
            assertThrows(s, CalcException::class.java) { ev(s, deg) }
        }
        assertEquals(2.0, ev("sec(60)", deg), 1e-12)
        assertEquals(0.5, ev("sin(−330)", deg), 1e-12)
        assertEquals(-19.11382792451231, ev("asinh(−100000000)"), 1e-9)
    }

    @Test fun modAndAbsSyntax() {
        assertEquals(7 - 2 * Math.PI, ev("7mod π"), 1e-12)
        assertEquals("0", calc("10mod sin(30)"))
        assertEquals("10", calc("floor(root(1000,3))"))
        assertEquals("−2", calc("root(−8,3)"))
        assertEquals(1e-13 * Math.PI / 180, ev("sin(1E−13)", deg), 1e-28)
        assertEquals(0.0, ev("sin(180)", deg), 0.0)
        assertEquals("1×10⁻²⁰i", calc("1E−20×i").replace(" ", ""))
        assertEquals("0", calc("e^(i×π)+1"))
        assertEquals("∞", Fmt.plain(Double.POSITIVE_INFINITY))
        assertEquals(true, calc("5001!").endsWith("×10¹⁶³²⁹"))
        assertEquals(1.0, ev("mod(7,3)"), 0.0)
        assertEquals(6.0, ev("2|3|"), 0.0)
        assertEquals(6.0, ev("|−3|2"), 0.0)
        assertEquals(8.0, ev("|2(1−|−5|)|"), 0.0)
        assertEquals(12.0, ev("|2(3|2|)|"), 0.0)
    }

    @Test fun editingKeys() {
        assertEquals("(−5)²", ExprEdit.afterResult("−5", "²"))
        assertEquals(25.0, ev(ExprEdit.afterResult("−5", "²")), 0.0)
        assertEquals("5²", ExprEdit.afterResult("5", "²"))
        assertEquals("−5+", ExprEdit.afterResult("−5", "+"))
        listOf("mod", "°", "+").forEach { assertEquals(it, true, ExprEdit.continuesResult(it)) }
        assertEquals(false, ExprEdit.continuesResult("7"))
        fun neg(s: String) = ExprEdit.negate(s, s.length).first
        mapOf(
            "12" to "−12", "−12" to "12", "5−12" to "5−−12", "(2+3)" to "−(2+3)", "−(2+3)" to "(2+3)",
            "1+sin(30)" to "1+−sin(30)", "4×5²" to "4×−5²", "2E−5" to "−2E−5", "7mod3" to "7mod−3", "7mod−3" to "7mod3", "√(9)" to "−√(9)", "" to "−",
        ).forEach { (from, to) -> assertEquals(from, to, neg(from)) }
    }

    @Test fun decimalCommaInFields() {
        assertEquals("0.5x", Fmt.inputExpr("0,5x", true))
        assertEquals("sin(0.5x)", Fmt.inputExpr("sin(0,5x)", true))
        assertEquals("max(1,2)", Fmt.inputExpr("max(1,2)", true))
        assertEquals("max(1,2)+x", Fmt.inputExpr("max(1,2)+x", true))
        assertEquals("y<=max(1,2)+x", Fmt.inputExpr("y<=max(1,2)+x", true))
        assertEquals("y≥0.5θ", Fmt.inputExpr("y≥0,5θ", true))
        assertEquals("y=max(1,2)·t", Fmt.inputExpr("y=max(1,2)·t", true))
        assertEquals("max(0.5;x)", Fmt.inputExpr("max(0,5;x)", true))
        assertEquals("y=0.5·x+1.25", Fmt.inputExpr("y=0,5·x+1,25", true))
        assertEquals("max(x,2)", Fmt.inputExpr("max(x,2)", true))
        assertEquals("log(8,2)", Fmt.inputExpr("log(8,2)", false))
        assertEquals("≈ ", Fraction.of(Math.PI)!!.mark(Math.PI))
        assertEquals("", Fraction.of(1.0 / 3)!!.mark(1.0 / 3))
    }

    @Test(timeout = 20000) fun integrals() {
        fun int(e: String, a: Double, b: Double) = Func.parse(e).let { f -> Analysis.integral({ f(it) }, a, b) }
        listOf("1/x", "1/x^2", "1/(x−0.3)", "rand()").forEach { assertEquals(it, true, int(it, -1.0, 2.0).isNaN()) }
        assertEquals(Math.exp(50.0) - 1, int("exp(x)", 0.0, 50.0), 1e12)
        assertEquals(Math.PI / 2, int("√(1−x²)", -1.0, 1.0), 1e-6)
        assertEquals(1.0, int("floor(x)", 0.5, 2.0), 1e-4)
        assertEquals(0.0, int("sin(200x)", -10.0, 10.0), 1e-6)
        assertEquals(-10000.0, int("x^3 − 2x − 5", -1000.0, 1000.0), 1e-2)
    }

    @Test fun smallAndLargeCoefficients() {
        fun roots(a: Double, b: Double, c: Double, d: Double) = Analysis.cubic(a, b, c, d)
        val s = roots(1.0, 0.0, -1e-6, 0.0)
        assertEquals(3, s.size)
        assertEquals(listOf(-0.001, 0.0, 0.001), s.map { it.re })
        val d = roots(1.0, -4000.0, 5e6, -2e9)
        assertEquals(setOf(1000.0, 2000.0), d.map { Math.rint(it.re * 1e4) / 1e4 }.toSet())
        assertEquals(true, d.all { it.im == 0.0 })
        assertEquals(1, roots(1.0, -3.0, 3.0, -1.0).size)
        assertEquals(1, roots(1.0, -0.3, 0.03, -0.001).size)
        fun m(vararg r: DoubleArray) = Matrix(r.size, r.size, arrayOf(*r))
        assertEquals(1e-12, m(doubleArrayOf(1e-6, 0.0), doubleArrayOf(0.0, 1e-6)).determinant(), 1e-24)
        val singular = m(doubleArrayOf(1.0, 2.0, 3.0), doubleArrayOf(4.0, 5.0, 6.0), doubleArrayOf(7.0, 8.0, 9.0))
        assertEquals(0.0, singular.determinant(), 0.0)
        assertEquals(2, singular.rank())
        assertThrows(CalcException::class.java) { singular.inverse() }
        assertEquals(1e-11, m(doubleArrayOf(1e11, 0.0), doubleArrayOf(0.0, 1.0)).inverse()[0, 0], 1e-22)
        assertEquals(1e-11, solveLinear(arrayOf(doubleArrayOf(1e11)), doubleArrayOf(1.0))[0], 1e-22)
        assertThrows(CalcException::class.java) { solveLinear(arrayOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(2.0, 4.0)), doubleArrayOf(1.0, 2.0)) }
    }

    @Test fun moneyRounding() {
        assertEquals(2L to 0, splitMoney(1.999))
        assertEquals(1234L to 56, splitMoney(-1234.56))
        assertEquals(1L to 1, splitMoney(1.005))
    }

    @Test fun releaseParsing() {
        fun json(url: String, digest: String) = """{"tag_name":"v2.0.0","assets":[{"name":"a.apk","size":5,"browser_download_url":"$url"$digest}]}"""
        assertEquals("ab12", parseRelease(json("https://x/a.apk", ""","digest":"sha256:AB12"""")).sha256)
        assertEquals("", parseRelease(json("https://x/a.apk", "")).sha256)
        assertThrows(IllegalStateException::class.java) { parseRelease(json("http://x/a.apk", "")) }
    }
}
