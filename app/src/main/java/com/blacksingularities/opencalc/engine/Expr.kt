package com.blacksingularities.opencalc.engine

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh
import kotlin.math.truncate
import kotlin.random.Random

class CalcException(message: String) : Exception(message)

enum class AngleMode { DEG, RAD, GRAD }

/** Kontekst obliczeń: tryb kątów i zmienne (x, Ans, M, A–F). */
class EvalContext(
    val angle: AngleMode = AngleMode.RAD,
    val vars: Map<String, Double> = emptyMap(),
) {
    fun toRad(v: Double) = when (angle) {
        AngleMode.RAD -> v
        // Pełne obroty odejmujemy przed zamianą na radiany – dzięki temu tan(36090°) dalej jest nieokreślony.
        AngleMode.DEG -> v.rem(360.0) * PI / 180.0
        AngleMode.GRAD -> v.rem(400.0) * PI / 200.0
    }

    fun fromRad(v: Double) = when (angle) {
        AngleMode.RAD -> v
        AngleMode.DEG -> v * 180.0 / PI
        AngleMode.GRAD -> v * 200.0 / PI
    }

    fun with(name: String, value: Double) = EvalContext(angle, vars + (name to value))
}

/** Precyzja dokładnej arytmetyki dziesiętnej (34 cyfry, jak decimal128). */
val EXACT: MathContext = MathContext.DECIMAL128

/**
 * Drzewo wyrażenia liczymy rekurencyjnie, a wątki w tle mają na Androidzie około 1 MB stosu.
 * Długi łańcuch działań może go przepełnić – ma to być błąd wyrażenia, nie zamknięcie aplikacji.
 */
inline fun <T> stackSafe(block: () -> T): T = try {
    block()
} catch (_: StackOverflowError) {
    throw CalcException("Zbyt złożone wyrażenie")
}

/** Największa liczba cyfr, na jakiej liczymy dokładnie; powyżej BigDecimal zająłby całą pamięć. */
private const val MAX_EXACT_DIGITS = 60_000L

/** Czy rozpisanie liczby cyfra po cyfrze ma rozsądny rozmiar (1E999999999 miałoby miliard cyfr). */
private fun BigDecimal.expandable(): Boolean {
    val scale = scale().toLong()
    return abs(scale) <= MAX_EXACT_DIGITS && abs(precision() - scale) <= MAX_EXACT_DIGITS
}

/**
 * Węzeł drzewa wyrażenia – parsowanie raz, liczenie wiele razy (wykresy).
 * [eval] liczy na liczbach zmiennoprzecinkowych, [exact] dokładnie w systemie dziesiętnym
 * (null, gdy działanie nie ma dokładnego wyniku, np. sin albo π), a [cx] na liczbach zespolonych.
 */
sealed interface Node {
    fun eval(c: EvalContext): Double
    fun exact(c: EvalContext): BigDecimal? = null
    fun cx(c: EvalContext): Complex = Complex(eval(c))

    data class Num(val v: Double, val text: String? = null) : Node {
        override fun eval(c: EvalContext) = v
        override fun exact(c: EvalContext) = text?.let { BigDecimal(it) }
        override fun cx(c: EvalContext) = Complex(v)
    }

    data class Var(val name: String) : Node {
        override fun eval(c: EvalContext) = c.vars[name] ?: throw CalcException("Nieznana zmienna $name")
        override fun exact(c: EvalContext): BigDecimal? = eval(c).takeIf { !it.isNaN() && !it.isInfinite() }?.let { BigDecimal.valueOf(it) }
    }

    /** Jednostka urojona i. W zwykłych obliczeniach i na wykresach jest błędem dziedziny. */
    object Imag : Node {
        override fun eval(c: EvalContext): Double = throw CalcException("Wynik zespolony")
        override fun cx(c: EvalContext) = Complex.I
    }

    data class Neg(val a: Node) : Node {
        override fun eval(c: EvalContext) = -a.eval(c)
        override fun exact(c: EvalContext) = a.exact(c)?.negate()
        override fun cx(c: EvalContext) = -a.cx(c)
    }

    data class Percent(val a: Node) : Node {
        override fun eval(c: EvalContext) = a.eval(c) / 100.0
        override fun exact(c: EvalContext) = a.exact(c)?.movePointLeft(2)
        override fun cx(c: EvalContext) = a.cx(c) * 0.01
    }

    data class Fact(val a: Node) : Node {
        override fun eval(c: EvalContext) = factorial(a.eval(c))
        override fun exact(c: EvalContext): BigDecimal? {
            val n = a.exact(c) ?: return null
            if (n.signum() < 0 || n.stripTrailingZeros().scale() > 0 || n > BigDecimal(100_000)) return null
            var r = java.math.BigInteger.ONE
            for (i in 2..minOf(n.toInt(), 5000)) r = r.multiply(java.math.BigInteger.valueOf(i.toLong()))
            // Dalej wystarcza 40 cyfr: pełny iloczyn miałby setki tysięcy cyfr.
            var d = BigDecimal(r)
            for (i in 5001..n.toInt()) d = d.multiply(BigDecimal(i), MathContext(40))
            return d
        }
        override fun cx(c: EvalContext): Complex {
            val z = a.cx(c)
            if (!z.isReal) throw CalcException("Silnia liczby zespolonej")
            return Complex(factorial(z.re))
        }
    }

    data class Bin(val op: Char, val a: Node, val b: Node) : Node {
        override fun eval(c: EvalContext): Double {
            val x = a.eval(c)
            // „200 + 10%” = 220: procent przy dodawaniu i odejmowaniu liczy się od lewej strony.
            if ((op == '+' || op == '-') && b is Percent) {
                val p = x * b.eval(c)
                return if (op == '+') x + p else x - p
            }
            val y = b.eval(c)
            return when (op) {
                '+' -> x + y
                '-' -> x - y
                '*' -> x * y
                '/' -> if (y == 0.0) throw CalcException("Dzielenie przez zero") else x / y
                '^' -> power(x, y)
                'm' -> if (y == 0.0) throw CalcException("Dzielenie przez zero") else x - y * floor(x / y)
                else -> throw CalcException("Nieznany operator")
            }
        }

        override fun exact(c: EvalContext): BigDecimal? {
            val x = a.exact(c) ?: return null
            if ((op == '+' || op == '-') && b is Percent) {
                val p = x.multiply(b.exact(c) ?: return null, EXACT)
                return if (op == '+') x.add(p, EXACT) else x.subtract(p, EXACT)
            }
            val y = b.exact(c) ?: return null
            return when (op) {
                '+' -> x.add(y, EXACT)
                '-' -> x.subtract(y, EXACT)
                '*' -> x.multiply(y, EXACT)
                '/' -> if (y.signum() == 0) throw CalcException("Dzielenie przez zero") else x.divide(y, EXACT)
                '^' -> exactPower(x, y)
                'm' -> if (y.signum() == 0) throw CalcException("Dzielenie przez zero") else if (!x.expandable() || !y.expandable()) null else
                    x.subtract(y.multiply(x.divide(y, 0, RoundingMode.FLOOR)))
                else -> null
            }
        }

        override fun cx(c: EvalContext): Complex {
            val x = a.cx(c)
            if ((op == '+' || op == '-') && b is Percent) {
                val p = x * b.cx(c)
                return if (op == '+') x + p else x - p
            }
            val y = b.cx(c)
            return when (op) {
                '+' -> x + y
                '-' -> x - y
                '*' -> x * y
                '/' -> x / y
                '^' -> if (x.isReal && y.isReal && (x.re >= 0 || y.re == Math.rint(y.re))) Complex(power(x.re, y.re)) else Complex.pow(x, y)
                'm' -> if (x.isReal && y.isReal) Complex(eval(c)) else throw CalcException("mod wymaga liczb rzeczywistych")
                else -> throw CalcException("Nieznany operator")
            }
        }
    }

    data class Call(val fn: Fn, val args: List<Node>) : Node {
        override fun eval(c: EvalContext) = fn.impl(c, args.map { it.eval(c) })

        override fun exact(c: EvalContext): BigDecimal? {
            if (fn.name !in EXACT_FNS) return null
            val v = args.map { it.exact(c) ?: return null }
            if (fn.name in ROUNDING_FNS && !v[0].expandable()) return null
            return when (fn.name) {
                "abs" -> v[0].abs()
                "floor" -> v[0].setScale(0, RoundingMode.FLOOR)
                "ceil" -> v[0].setScale(0, RoundingMode.CEILING)
                "trunc" -> v[0].setScale(0, RoundingMode.DOWN)
                "frac" -> v[0].subtract(v[0].setScale(0, RoundingMode.DOWN))
                "round" -> if (v.size == 1) v[0].setScale(0, RoundingMode.HALF_UP) else v[0].setScale(v[1].toInt().coerceIn(-100, 100), RoundingMode.HALF_UP)
                "sign" -> BigDecimal(v[0].signum())
                "min" -> v.min()
                "max" -> v.max()
                "sum" -> v.fold(BigDecimal.ZERO) { s, x -> s.add(x, EXACT) }
                "avg" -> v.fold(BigDecimal.ZERO) { s, x -> s.add(x, EXACT) }.divide(BigDecimal(v.size), EXACT)
                "re", "conj" -> v[0]
                "im" -> BigDecimal.ZERO
                else -> null
            }
        }

        override fun cx(c: EvalContext): Complex {
            val z = args.map { it.cx(c) }
            // Pierwiastek czy logarytm liczby ujemnej mają w trybie zespolonym wynik zespolony.
            val negativeDomain = fn.name in COMPLEX_ON_NEGATIVE && z[0].re < 0
            if (z.all { it.isReal } && !negativeDomain && fn.name != "arg") return Complex(fn.impl(c, z.map { it.re }))
            val x = z[0]
            // Kąty w funkcjach trygonometrycznych liczb zespolonych przeliczamy jak dla rzeczywistych.
            val toRad = c.toRad(1.0)
            return when (fn.name) {
                "sqrt" -> Complex.sqrt(x)
                "cbrt" -> if (x.isReal) Complex(kotlin.math.cbrt(x.re)) else Complex.pow(x, Complex(1.0 / 3))
                "root" -> Complex.pow(x, Complex.ONE / z[1])
                "exp" -> Complex.exp(x)
                "ln" -> Complex.ln(x)
                "log" -> if (z.size == 1) Complex.ln(x) * (1 / kotlin.math.ln(10.0)) else Complex.ln(x) / Complex.ln(z[1])
                "log2" -> Complex.ln(x) * (1 / kotlin.math.ln(2.0))
                "sin" -> Complex.sin(x * toRad)
                "cos" -> Complex.cos(x * toRad)
                "tan" -> Complex.tan(x * toRad)
                "sinh" -> Complex.sinh(x)
                "cosh" -> Complex.cosh(x)
                "tanh" -> Complex.tanh(x)
                "abs" -> Complex(x.abs)
                "arg" -> Complex(c.fromRad(x.arg))
                "re" -> Complex(x.re)
                "im" -> Complex(x.im)
                "conj" -> x.conj()
                "sum" -> z.fold(Complex(0.0)) { s, v -> s + v }
                "avg" -> z.fold(Complex(0.0)) { s, v -> s + v } * (1.0 / z.size)
                else -> throw CalcException("${fn.name}: tylko liczby rzeczywiste")
            }
        }

        private companion object {
            val EXACT_FNS = setOf("abs", "floor", "ceil", "trunc", "frac", "round", "sign", "min", "max", "sum", "avg", "re", "im", "conj")

            /** Funkcje, które rozpisują liczbę do jedności. */
            val ROUNDING_FNS = setOf("floor", "ceil", "trunc", "frac", "round")

            /** Funkcje, które dla ujemnych argumentów rzeczywistych mają wynik zespolony. */
            val COMPLEX_ON_NEGATIVE = setOf("sqrt", "ln", "log", "log2", "root")
        }
    }
}

/** Potęga dokładna dla całkowitego wykładnika; null, gdy wynik byłby ogromny albo niewymierny. */
private fun exactPower(x: BigDecimal, y: BigDecimal): BigDecimal? {
    if (y.stripTrailingZeros().scale() > 0) return null
    val n = runCatching { y.intValueExact() }.getOrNull() ?: return null
    if (abs(n) > 9999 || abs(n).toLong() * maxOf(1, x.precision()) > 50_000) return null
    if (x.signum() == 0 && n < 0) throw CalcException("Dzielenie przez zero")
    return if (n >= 0) x.pow(n) else BigDecimal.ONE.divide(x.pow(-n), EXACT)
}

/** Czy wyrażenie używa jednostki urojonej i – wtedy liczymy na liczbach zespolonych. */
fun Node.hasImag(): Boolean = when (this) {
    is Node.Imag -> true
    is Node.Neg -> a.hasImag()
    is Node.Percent -> a.hasImag()
    is Node.Fact -> a.hasImag()
    is Node.Bin -> a.hasImag() || b.hasImag()
    is Node.Call -> args.any { it.hasImag() }
    else -> false
}

/** Definicja funkcji: nazwa, liczba argumentów (-1 = dowolna), opis do listy funkcji. */
class Fn(
    val name: String,
    val minArgs: Int,
    val maxArgs: Int,
    val usage: String,
    val description: String,
    val impl: (EvalContext, List<Double>) -> Double,
)

object Functions {
    private fun f1(name: String, usage: String, desc: String, g: (EvalContext, Double) -> Double) =
        Fn(name, 1, 1, usage, desc) { c, a -> g(c, a[0]) }

    private fun trig(name: String, desc: String, g: (Double) -> Double) =
        f1(name, "$name(x)", desc) { c, x -> c.toRad(x).let { r -> cleanTrig(g(r), r) } }

    private fun arc(name: String, desc: String, g: (Double) -> Double) =
        f1(name, "$name(x)", desc) { c, x -> c.fromRad(g(x)).also { if (it.isNaN()) throw CalcException("Poza dziedziną $name") } }

    val all: List<Fn> = listOf(
        trig("sin", "Sinus") { sin(it) },
        trig("cos", "Cosinus") { cos(it) },
        f1("tan", "tan(x)", "Tangens") { c, x ->
            val r = c.toRad(x)
            if (nearZero(cos(r), r)) throw CalcException("Tangens nieokreślony") else cleanTrig(tan(r), r)
        },
        f1("cot", "cot(x)", "Cotangens") { c, x ->
            val r = c.toRad(x)
            if (nearZero(sin(r), r)) throw CalcException("Cotangens nieokreślony") else cleanTrig(1 / tan(r), r)
        },
        trig("sec", "Secans") { if (nearZero(cos(it), it)) throw CalcException("Secans nieokreślony") else 1 / cos(it) },
        trig("csc", "Cosecans") { if (nearZero(sin(it), it)) throw CalcException("Cosecans nieokreślony") else 1 / sin(it) },
        arc("asin", "Arcus sinus") { asin(it) },
        arc("acos", "Arcus cosinus") { acos(it) },
        arc("atan", "Arcus tangens") { atan(it) },
        arc("acot", "Arcus cotangens") { PI / 2 - atan(it) },
        Fn("atan2", 2, 2, "atan2(y, x)", "Kąt punktu (x, y)") { c, a -> c.fromRad(atan2(a[0], a[1])) },
        f1("sinh", "sinh(x)", "Sinus hiperboliczny") { _, x -> sinh(x) },
        f1("cosh", "cosh(x)", "Cosinus hiperboliczny") { _, x -> cosh(x) },
        f1("tanh", "tanh(x)", "Tangens hiperboliczny") { _, x -> tanh(x) },
        f1("asinh", "asinh(x)", "Area sinus hiperboliczny") { _, x -> kotlin.math.asinh(x) },
        f1("acosh", "acosh(x)", "Area cosinus hiperboliczny") { _, x ->
            if (x < 1) throw CalcException("acosh wymaga x ≥ 1") else ln(x + sqrt(x * x - 1))
        },
        f1("atanh", "atanh(x)", "Area tangens hiperboliczny") { _, x ->
            if (abs(x) >= 1) throw CalcException("atanh wymaga |x| < 1") else 0.5 * ln((1 + x) / (1 - x))
        },
        f1("ln", "ln(x)", "Logarytm naturalny") { _, x -> if (x <= 0) throw CalcException("Logarytm z liczby ≤ 0") else ln(x) },
        Fn("log", 1, 2, "log(x) · log(x, podstawa)", "Logarytm dziesiętny lub o dowolnej podstawie") { _, a ->
            if (a[0] <= 0) throw CalcException("Logarytm z liczby ≤ 0")
            if (a.size == 1) log10(a[0]) else {
                if (a[1] <= 0 || a[1] == 1.0) throw CalcException("Zła podstawa logarytmu")
                ln(a[0]) / ln(a[1])
            }
        },
        f1("log2", "log2(x)", "Logarytm o podstawie 2") { _, x -> if (x <= 0) throw CalcException("Logarytm z liczby ≤ 0") else log2(x) },
        f1("exp", "exp(x)", "eˣ") { _, x -> exp(x) },
        f1("sqrt", "sqrt(x)", "Pierwiastek kwadratowy") { _, x -> if (x < 0) throw CalcException("Pierwiastek z liczby ujemnej") else sqrt(x) },
        f1("cbrt", "cbrt(x)", "Pierwiastek sześcienny") { _, x -> cbrt(x) },
        Fn("root", 2, 2, "root(x, n)", "Pierwiastek n-tego stopnia") { _, a -> nthRoot(a[0], a[1]) },
        f1("abs", "abs(x)", "Wartość bezwzględna") { _, x -> abs(x) },
        f1("floor", "floor(x)", "Zaokrąglenie w dół") { _, x -> floor(x) },
        f1("ceil", "ceil(x)", "Zaokrąglenie w górę") { _, x -> ceil(x) },
        Fn("round", 1, 2, "round(x) · round(x, miejsca)", "Zaokrąglenie") { _, a ->
            if (a.size == 1) round(a[0]) else {
                val m = 10.0.pow(a[1].toInt())
                round(a[0] * m) / m
            }
        },
        f1("trunc", "trunc(x)", "Część całkowita") { _, x -> truncate(x) },
        f1("frac", "frac(x)", "Część ułamkowa") { _, x -> x - truncate(x) },
        f1("sign", "sign(x)", "Znak liczby") { _, x -> sign(x) },
        f1("deg", "deg(x)", "Radiany → stopnie") { _, x -> x * 180 / PI },
        f1("rad", "rad(x)", "Stopnie → radiany") { _, x -> x * PI / 180 },
        f1("gamma", "gamma(x)", "Funkcja gamma Γ(x)") { _, x -> gamma(x) },
        Fn("mod", 2, 2, "mod(a, b)", "Reszta z dzielenia") { _, a ->
            if (a[1] == 0.0) throw CalcException("Dzielenie przez zero") else a[0] - a[1] * floor(a[0] / a[1])
        },
        Fn("nCr", 2, 2, "nCr(n, k)", "Kombinacje (symbol Newtona)") { _, a -> combinations(a[0], a[1]) },
        Fn("nPr", 2, 2, "nPr(n, k)", "Wariacje bez powtórzeń") { _, a -> permutations(a[0], a[1]) },
        Fn("gcd", 2, -1, "gcd(a, b, …)", "Największy wspólny dzielnik") { _, a -> a.map { integer(it) }.reduce { x, y -> gcd(x, y) }.toDouble() },
        Fn("lcm", 2, -1, "lcm(a, b, …)", "Najmniejsza wspólna wielokrotność") { _, a -> lcm(a.map { integer(it) }) },
        Fn("min", 1, -1, "min(a, b, …)", "Najmniejsza wartość") { _, a -> a.min() },
        Fn("max", 1, -1, "max(a, b, …)", "Największa wartość") { _, a -> a.max() },
        Fn("sum", 1, -1, "sum(a, b, …)", "Suma") { _, a -> a.sum() },
        Fn("avg", 1, -1, "avg(a, b, …)", "Średnia arytmetyczna") { _, a -> a.average() },
        Fn("hypot", 2, 2, "hypot(a, b)", "Przeciwprostokątna √(a²+b²)") { _, a -> kotlin.math.hypot(a[0], a[1]) },
        f1("re", "re(z)", "Część rzeczywista liczby zespolonej") { _, x -> x },
        f1("im", "im(z)", "Część urojona liczby zespolonej") { _, _ -> 0.0 },
        f1("arg", "arg(z)", "Argument (kąt) liczby zespolonej") { c, x -> c.fromRad(atan2(0.0, x)) },
        f1("conj", "conj(z)", "Sprzężenie liczby zespolonej") { _, x -> x },
        Fn("rand", 0, 0, "rand()", "Losowa liczba z [0, 1)") { _, _ -> Random.nextDouble() },
        Fn("randint", 2, 2, "randint(a, b)", "Losowa liczba całkowita z [a, b]") { _, a ->
            val lo = wholeRange(minOf(a[0], a[1]))
            val hi = wholeRange(maxOf(a[0], a[1]))
            Random.nextLong(lo, hi + 1).toDouble()
        },
    )

    private val byName = all.associateBy { it.name.lowercase() }

    fun find(name: String) = byName[name.lowercase()]
}

object Constants {
    val values = linkedMapOf(
        "π" to PI,
        "pi" to PI,
        "e" to E,
        "φ" to (1 + sqrt(5.0)) / 2,
        "phi" to (1 + sqrt(5.0)) / 2,
        "τ" to 2 * PI,
        "tau" to 2 * PI,
        "∞" to Double.POSITIVE_INFINITY,
    )
}

/** Czy sinus lub cosinus kąta [r] jest zerem z dokładnością, na jaką pozwala zapis tego kąta. */
private fun nearZero(v: Double, r: Double) = abs(v) < 1e-15 * maxOf(1.0, abs(r))

/**
 * Usuwa śmieci zmiennoprzecinkowe: sin(180°) to 0, sin(30°) to 0,5. Próg zera zależy od kąta [r],
 * bo z niego bierze się błąd – dzięki temu sinus naprawdę małego kąta zostaje sobą.
 */
private fun cleanTrig(v: Double, r: Double): Double {
    if (abs(v) < 1e-15 * abs(r) && abs(r) > 1) return 0.0
    val half = Math.rint(v * 2) / 2
    return if (half != 0.0 && abs(v - half) < 1e-14) half else v
}

private fun power(x: Double, y: Double): Double {
    if (x < 0 && y != Math.rint(y)) {
        // Nieparzysty pierwiastek z liczby ujemnej, np. (-8)^(1/3) = -2.
        val inv = 1 / y
        if (abs(inv - Math.rint(inv)) < 1e-9 && Math.rint(inv).toLong() % 2 != 0L) return -(-x).pow(y)
        throw CalcException("Potęga ujemnej liczby o niecałkowitym wykładniku")
    }
    if (x == 0.0 && y < 0) throw CalcException("Dzielenie przez zero")
    return x.pow(y)
}

fun nthRoot(x: Double, n: Double): Double {
    if (n == 0.0) throw CalcException("Pierwiastek stopnia 0")
    if (x < 0) {
        if (n == Math.rint(n) && n.toLong() % 2 != 0L) return -nthRoot(-x, n)
        throw CalcException("Parzysty pierwiastek z liczby ujemnej")
    }
    val root = x.pow(1 / n)
    // 1/3 nie ma dokładnego zapisu, więc ∛1000 wychodzi 9,999…; pełny pierwiastek podajemy dokładnie.
    val whole = Math.rint(root)
    return if (whole.pow(n) == x) whole else root
}

private fun integer(v: Double): Long {
    if (v != Math.rint(v)) throw CalcException("Wymagana liczba całkowita")
    return wholeRange(v)
}

/** Powyżej 2⁵³ zapis zmiennoprzecinkowy gubi jedności, więc wynik na liczbach całkowitych byłby przypadkowy. */
private fun wholeRange(v: Double): Long {
    if (v.isNaN() || abs(v) > 9_007_199_254_740_992.0) throw CalcException("Za duże liczby")
    return v.toLong()
}

fun gcd(a: Long, b: Long): Long {
    var x = abs(a)
    var y = abs(b)
    while (y != 0L) {
        val t = x % y
        x = y
        y = t
    }
    return x
}

fun lcm(values: List<Long>): Double = values.map { java.math.BigInteger.valueOf(it).abs() }
    .reduce { x, y -> if (x.signum() == 0 || y.signum() == 0) java.math.BigInteger.ZERO else x / x.gcd(y) * y }
    .toDouble()

fun factorial(v: Double): Double {
    if (v < 0 && v == Math.rint(v)) throw CalcException("Silnia liczby ujemnej")
    if (v == Math.rint(v)) {
        if (v > 170) return Double.POSITIVE_INFINITY
        var r = 1.0
        for (i in 2..v.toInt()) r *= i
        return r
    }
    return gamma(v + 1)
}

/** Przybliżenie Lanczosa (g = 7) z odbiciem dla x < 0.5. */
fun gamma(x: Double): Double {
    if (x == Math.rint(x) && x <= 0) throw CalcException("Γ nieokreślona dla liczb całkowitych ≤ 0")
    if (x < 0.5) return PI / (sin(PI * x) * gamma(1 - x))
    val g = 7.0
    val c = doubleArrayOf(
        0.99999999999980993, 676.5203681218851, -1259.1392167224028, 771.32342877765313,
        -176.61502916214059, 12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6,
        1.5056327351493116e-7,
    )
    val xx = x - 1
    var a = c[0]
    val t = xx + g + 0.5
    for (i in 1 until 9) a += c[i] / (xx + i)
    return sqrt(2 * PI) * t.pow(xx + 0.5) * exp(-t) * a
}

fun combinations(n: Double, k: Double): Double {
    val nn = integer(n)
    val kk = integer(k)
    if (nn < 0 || kk < 0) throw CalcException("nCr wymaga liczb ≥ 0")
    if (kk > nn) return 0.0
    val m = minOf(kk, nn - kk)
    var r = 1.0
    for (i in 1..m) {
        r = r * (nn - m + i) / i
        // Dalsze czynniki są ≥ 1, więc wynik już się nie zmieni – bez tego pętla trwałaby godzinami.
        if (r.isInfinite()) break
    }
    return Math.rint(r)
}

fun permutations(n: Double, k: Double): Double {
    val nn = integer(n)
    val kk = integer(k)
    if (nn < 0 || kk < 0) throw CalcException("nPr wymaga liczb ≥ 0")
    if (kk > nn) return 0.0
    var r = 1.0
    for (i in 0 until kk) {
        r *= (nn - i)
        if (r.isInfinite()) break
    }
    return r
}

/**
 * Parser wyrażeń metodą zejść rekurencyjnych. Obsługuje: + − × ÷ ^ mod, nawiasy, |x|,
 * mnożenie domyślne (2π, 3(4+1), 2x, xsin(x)), procenty, silnię, potęgi ², ³, ⁻¹,
 * √ i ∛ jako przedrostki, notację 1.5E-3 oraz przecinek lub średnik jako separator argumentów.
 */
class Parser private constructor(private val src: String, private val variables: Set<String>) {
    private var pos = 0
    private var depth = 0

    /** Jesteśmy bezpośrednio wewnątrz |…| – kolejna kreska zamyka, a nie zaczyna mnożenia. */
    private var inAbs = false

    /** Pilnuje zagnieżdżenia: tysiące nawiasów przepełniłyby stos i zamknęły aplikację. */
    private inline fun <T> nested(block: () -> T): T {
        if (++depth > MAX_DEPTH) throw CalcException("Zbyt złożone wyrażenie")
        return block().also { depth-- }
    }

    private inline fun <T> insideAbs(value: Boolean, block: () -> T): T {
        val before = inAbs
        inAbs = value
        return block().also { inAbs = before }
    }

    companion object {
        private const val MAX_LENGTH = 2000
        private const val MAX_DEPTH = 200

        fun parse(text: String, variables: Set<String> = emptySet()): Node {
            if (text.length > MAX_LENGTH) throw CalcException("Zbyt złożone wyrażenie")
            val normalized = normalize(text)
            if (normalized.isBlank()) throw CalcException("Puste wyrażenie")
            val p = Parser(normalized, variables)
            val node = stackSafe { p.parseExpr() }
            p.skipSpaces()
            if (p.pos < p.src.length) {
                val ch = p.src[p.pos]
                throw CalcException(if (ch == ')') "Nadmiarowy nawias" else "Nieoczekiwany znak „$ch”")
            }
            return node
        }

        /** Ujednolica zapis z klawiatury aplikacji i z wklejonego tekstu. */
        fun normalize(text: String): String {
            val sb = StringBuilder()
            for (ch in text) {
                when (ch) {
                    '×', '·', '∙', '⋅' -> sb.append('*')
                    '÷', ':' -> sb.append('/')
                    '−', '–', '—' -> sb.append('-')
                    ';' -> sb.append(',')
                    ' ', ' ', ' ' -> {}
                    else -> sb.append(ch)
                }
            }
            // Brakujące nawiasy zamykające dopisujemy na końcu, jak w kalkulatorach naukowych.
            var depth = 0
            for (ch in sb) if (ch == '(') depth++ else if (ch == ')') depth--
            repeat(maxOf(0, depth)) { sb.append(')') }
            return sb.toString()
        }

        private const val SUPERSCRIPTS = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    }

    private fun skipSpaces() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun peek(): Char? {
        skipSpaces()
        return if (pos < src.length) src[pos] else null
    }

    private fun eat(ch: Char): Boolean {
        if (peek() == ch) {
            pos++
            return true
        }
        return false
    }

    private fun parseExpr(): Node = nested {
        var left = parseTerm()
        while (true) {
            left = when {
                eat('+') -> Node.Bin('+', left, parseTerm())
                eat('-') -> Node.Bin('-', left, parseTerm())
                else -> break
            }
        }
        left
    }

    private fun startsOperand(): Boolean {
        val ch = peek() ?: return false
        return ch.isDigit() || ch == '.' || ch == '(' || ch == '√' || ch == '∛' || ch.isLetter() || ch in "πφτ∞" || (ch == '|' && !inAbs)
    }

    private fun parseTerm(): Node {
        var left = parseUnary()
        while (true) {
            left = when {
                eat('*') -> Node.Bin('*', left, parseUnary())
                eat('/') -> Node.Bin('/', left, parseUnary())
                matchMod() -> Node.Bin('m', left, parseUnary())
                startsOperand() -> Node.Bin('*', left, parsePower())
                else -> return left
            }
        }
    }

    /** Po czynniku „mod” jest zawsze operatorem, także przed literą: 7 mod π, 10 mod sin(30). */
    private fun matchMod(): Boolean {
        skipSpaces()
        if (!src.startsWith("mod", pos, ignoreCase = true)) return false
        pos += 3
        return true
    }

    private fun parseUnary(): Node = nested {
        when {
            eat('-') -> Node.Neg(parseUnary())
            eat('+') -> parseUnary()
            else -> parsePower()
        }
    }

    private fun parsePower(): Node {
        val base = parsePostfix()
        if (eat('^')) {
            // Prawostronnie łączne: 2^3^2 = 2^9; wykładnik może mieć znak.
            return Node.Bin('^', base, parseUnary())
        }
        return base
    }

    private fun parsePostfix(): Node {
        var node = parsePrimary()
        while (true) {
            skipSpaces()
            if (pos >= src.length) return node
            val ch = src[pos]
            node = when {
                ch == '!' -> { pos++; Node.Fact(node) }
                ch == '%' -> { pos++; Node.Percent(node) }
                ch == '⁻' && pos + 1 < src.length && src[pos + 1] == '¹' -> { pos += 2; Node.Bin('/', Node.Num(1.0, "1"), node) }
                ch in SUPERSCRIPTS -> {
                    var exp = 0
                    while (pos < src.length && src[pos] in SUPERSCRIPTS) {
                        exp = exp * 10 + SUPERSCRIPTS.indexOf(src[pos])
                        pos++
                    }
                    Node.Bin('^', node, Node.Num(exp.toDouble(), exp.toString()))
                }
                ch == '°' -> { pos++; DegLiteral(Node.Bin('*', node, Node.Num(PI / 180))) }
                else -> return node
            }
        }
    }

    private fun parsePrimary(): Node {
        val ch = peek() ?: throw CalcException("Niekompletne wyrażenie")
        when {
            ch.isDigit() || ch == '.' -> {
                val start = pos
                val v = parseNumber()
                return Node.Num(v, src.substring(start, pos).let { if (it.startsWith(".")) "0$it" else it })
            }
            ch == '(' -> {
                pos++
                if (peek() == ')') throw CalcException("Puste nawiasy")
                val inner = insideAbs(false) { parseExpr() }
                if (!eat(')')) throw CalcException("Brak nawiasu zamykającego")
                return inner
            }
            ch == '|' -> {
                pos++
                val inner = insideAbs(true) { parseExpr() }
                if (!eat('|')) throw CalcException("Brak zamykającego |")
                return Node.Call(Functions.find("abs")!!, listOf(inner))
            }
            ch == '√' -> {
                pos++
                return Node.Call(Functions.find("sqrt")!!, listOf(parsePowerOperand()))
            }
            ch == '∛' -> {
                pos++
                return Node.Call(Functions.find("cbrt")!!, listOf(parsePowerOperand()))
            }
            ch == ')' -> throw CalcException("Nieoczekiwany nawias")
            ch.isLetter() || ch in "πφτ∞" -> return parseIdentifier()
            else -> throw CalcException("Nieoczekiwany znak „$ch”")
        }
    }

    /** Argument √ bez nawiasu: √2π = √(2)·π, √(x) – zwykły nawias, √-4 – błąd dziedziny. */
    private fun parsePowerOperand(): Node = nested {
        if (eat('-')) Node.Neg(parsePowerOperand()) else {
            val base = parsePostfix()
            if (eat('^')) Node.Bin('^', base, parseUnary()) else base
        }
    }

    private fun parseNumber(): Double {
        val start = pos
        while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
        val mantissa = src.substring(start, pos)
        if (mantissa.count { it == '.' } > 1) throw CalcException("Liczba z dwoma przecinkami")
        if (mantissa == ".") throw CalcException("Niepełna liczba")
        var text = mantissa
        // Notacja naukowa: 1.5E3, 2E-4 (wielka litera E, żeby nie mylić ze stałą e).
        if (pos < src.length && src[pos] == 'E') {
            var p = pos + 1
            if (p < src.length && (src[p] == '+' || src[p] == '-')) p++
            if (p < src.length && src[p].isDigit()) {
                while (p < src.length && src[p].isDigit()) p++
                text += src.substring(pos, p)
                pos = p
            }
        }
        return text.toDoubleOrNull() ?: throw CalcException("Niepoprawna liczba")
    }

    private fun parseIdentifier(): Node {
        skipSpaces()
        val start = pos
        while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] in "πφτ∞_")) {
            // Cyfra kończy nazwę, chyba że należy do nazwy funkcji (log2, atan2).
            if (src[pos].isDigit() && !isNamePrefix(src.substring(start, pos + 1))) break
            pos++
        }
        val word = src.substring(start, pos)
        // Najdłuższa znana nazwa od początku słowa; reszta wraca do strumienia (xsin → x·sin).
        for (len in word.length downTo 1) {
            pos = start
            return resolve(word.substring(0, len)) ?: continue
        }
        pos = start
        throw CalcException("Nieznana nazwa „$word”")
    }

    private fun isNamePrefix(s: String) = Functions.all.any { it.name.startsWith(s, ignoreCase = true) }

    /** Rozpoznaje nazwę zaczynającą się w `pos`; przy sukcesie przesuwa `pos` za nią (i za argumenty). */
    private fun resolve(name: String): Node? {
        val start = pos
        val fn = Functions.find(name)
        if (fn != null && peek(afterName = name.length) == '(') {
            pos += name.length
            eat('(')
            val args = mutableListOf<Node>()
            if (peek() != ')') {
                do args += insideAbs(false) { parseExpr() } while (eat(','))
            }
            if (!eat(')')) throw CalcException("Brak nawiasu w ${fn.name}(")
            if (args.size < fn.minArgs || (fn.maxArgs >= 0 && args.size > fn.maxArgs)) {
                throw CalcException("${fn.name}: zła liczba argumentów")
            }
            return Node.Call(fn, args)
        }
        if (fn != null && fn.maxArgs == 1) {
            // sin30, ln2, sinx: argument bez nawiasu obejmuje najbliższy czynnik.
            pos += name.length
            if (startsOperand() || peek() == '-') return Node.Call(fn, listOf(parsePowerOperand()))
            pos = start
        }
        if (name == "i") {
            pos += 1
            return Node.Imag
        }
        val constant = Constants.values[name] ?: if (name != "E") Constants.values[name.lowercase()] else null
        if (constant != null) {
            pos += name.length
            return Node.Num(constant)
        }
        if (name in variables) {
            pos += name.length
            return Node.Var(name)
        }
        return null
    }

    private fun peek(afterName: Int): Char? {
        var p = pos + afterName
        while (p < src.length && src[p].isWhitespace()) p++
        return if (p < src.length) src[p] else null
    }

    /** Liczba z symbolem stopnia: 30° zawsze w stopniach, niezależnie od trybu kątów. */
    private class DegLiteral(val scaled: Node) : Node {
        override fun eval(c: EvalContext): Double = c.fromRad(scaled.eval(c))
    }
}

/** Wygodne liczenie tekstu w jednym kroku. */
fun evaluate(text: String, ctx: EvalContext = EvalContext()): Double =
    Parser.parse(text, ctx.vars.keys).let { stackSafe { it.eval(ctx) } }
