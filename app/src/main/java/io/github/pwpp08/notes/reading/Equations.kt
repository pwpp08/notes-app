package io.github.pwpp08.notes.reading

import java.math.BigInteger

/**
 * An equation with one unknown, solved. [steps] are the lines somebody would write on the way and
 * [answer] the last ones, one for each solution. All of it is exact: a third stays 1/3.
 */
data class Solution(val steps: List<String>, val answer: List<String>) {
    /** Everything, as it goes on the page. */
    val lines get() = steps + answer
}

/**
 * Solves a written line such as "5x - 3 = 12". Null for whatever is not plainly an equation with one
 * unknown, has no solution, or says already what the unknown is.
 */
fun solutionOf(line: String): Solution? = try {
    Equation.of(line)?.solved()
} catch (_: ArithmeticException) {
    null
}

/** What may stand for a number. Letters that look like digits are left out: l, o, s, and i and e mean numbers. */
private const val UNKNOWNS = "xyzabckmnpqtuvw"

private val BIG = BigInteger.TEN.pow(9)

/** A fraction, always in lowest terms and with the sign above. */
private class Ratio(above: BigInteger, below: BigInteger = BigInteger.ONE) {
    val above: BigInteger
    val below: BigInteger

    init {
        if (below.signum() == 0) throw ArithmeticException("Divided by zero")
        val by = above.gcd(below).max(BigInteger.ONE).let { if (below.signum() < 0) it.negate() else it }
        this.above = above / by
        this.below = below / by
    }

    constructor(whole: Long) : this(BigInteger.valueOf(whole))

    val sign get() = above.signum()
    val whole get() = below == BigInteger.ONE
    operator fun plus(o: Ratio) = Ratio(above * o.below + o.above * below, below * o.below)
    operator fun minus(o: Ratio) = this + -o
    operator fun times(o: Ratio) = Ratio(above * o.above, below * o.below)
    operator fun div(o: Ratio) = Ratio(above * o.below, below * o.above)
    operator fun unaryMinus() = Ratio(above.negate(), below)
    override fun equals(other: Any?) = other is Ratio && above == other.above && below == other.below
    override fun hashCode() = 31 * above.hashCode() + below.hashCode()

    /** With a [comma] the way a decimal number was written in the equation, or as a fraction when that is null or never ends. */
    fun text(comma: Char?): String {
        if (whole) return above.toString().replace('-', MINUS)
        if (comma != null) for (digits in 1..4) {
            val ten = BigInteger.TEN.pow(digits)
            if ((ten % below).signum() != 0) continue
            val all = (above.abs() * ten / below).toString().padStart(digits + 1, '0')
            return (if (sign < 0) "$MINUS" else "") + all.dropLast(digits) + comma + all.takeLast(digits)
        }
        return "${above.toString().replace('-', MINUS)}/$below"
    }

    companion object {
        val ZERO = Ratio(0)
        val ONE = Ratio(1)
    }
}

private const val MINUS = '\u2212'

/** A sum of powers of the unknown. [parts] starts with what stands alone. */
private class Powers(parts: List<Ratio>) {
    val parts = parts.dropLastWhile { it.sign == 0 }
    val degree get() = parts.size - 1
    operator fun get(i: Int) = parts.getOrElse(i) { Ratio.ZERO }
    operator fun plus(o: Powers) = Powers(List(maxOf(parts.size, o.parts.size)) { this[it] + o[it] })
    operator fun minus(o: Powers) = Powers(List(maxOf(parts.size, o.parts.size)) { this[it] - o[it] })
    operator fun times(o: Powers): Powers {
        if (parts.isEmpty() || o.parts.isEmpty()) return Powers(emptyList())
        val out = MutableList(parts.size + o.parts.size - 1) { Ratio.ZERO }
        for ((i, a) in parts.withIndex()) for ((j, b) in o.parts.withIndex()) out[i + j] = out[i + j] + a * b
        if (out.size > 7) throw ArithmeticException("Too many powers")
        return Powers(out)
    }

    fun times(by: Ratio) = Powers(parts.map { it * by })
    fun at(x: Ratio) = parts.foldRight(Ratio.ZERO) { part, sum -> sum * x + part }

    /** Without the factor (x - [root]). */
    fun without(root: Ratio): Powers {
        val out = MutableList(degree) { Ratio.ZERO }
        var carried = Ratio.ZERO
        for (i in degree downTo 1) {
            carried = this[i] + carried * root
            out[i - 1] = carried
        }
        return Powers(out)
    }

    /** As small whole numbers, the highest positive. */
    fun plain(): Powers {
        val below = parts.fold(BigInteger.ONE) { a, p -> a / a.gcd(p.below) * p.below }
        val shared = parts.fold(BigInteger.ZERO) { a, p -> a.gcd((p * Ratio(below)).above) }.max(BigInteger.ONE)
        return times(Ratio(below, shared).let { if (parts.last().sign < 0) -it else it })
    }

    fun text(unknown: Char, comma: Char?): String {
        if (parts.isEmpty()) return "0"
        return buildString {
            for (i in degree downTo 0) {
                val part = this@Powers[i]
                if (part.sign == 0) continue
                if (isNotEmpty()) append(if (part.sign < 0) " $MINUS " else " + ") else if (part.sign < 0) append(MINUS)
                val much = if (part.sign < 0) -part else part
                val x = if (i == 0) "" else "$unknown" + if (i == 1) "" else raised(i)
                val said = much.text(comma)
                append(
                    when {
                        i == 0 -> said
                        much == Ratio.ONE -> x
                        // x/3 is how people write a third of x.
                        '/' in said -> (if (much.above == BigInteger.ONE) "" else "${much.above}") + "$x/${much.below}"
                        else -> said + x
                    },
                )
            }
        }
    }
}

private fun raised(n: Int) = "$n".map { "\u2070\u00B9\u00B2\u00B3\u2074\u2075\u2076\u2077\u2078\u2079"[it - '0'] }.joinToString("")

/** One side of an equation as a fraction, since the unknown may stand below the line too. */
private class Side(val above: Powers, val below: Powers = ONE) {
    operator fun plus(o: Side) = Side(above * o.below + o.above * below, below * o.below).light()
    operator fun minus(o: Side) = Side(above * o.below - o.above * below, below * o.below).light()
    operator fun times(o: Side) = Side(above * o.above, below * o.below).light()
    operator fun div(o: Side): Side {
        if (o.above.parts.isEmpty()) throw ArithmeticException("Divided by zero")
        return Side(above * o.below, below * o.above).light()
    }

    /** A number below the line goes into what is above it. */
    private fun light() = if (below.degree == 0) Side(above.times(Ratio.ONE / below[0])) else this

    companion object {
        val ONE = Powers(listOf(Ratio.ONE))
    }
}

private class Equation(private val left: Side, private val right: Side, private val unknown: Char, private val comma: Char?, private val written: String) {
    private fun Powers.text() = text(unknown, comma)
    private val steps = ArrayList<String>()

    private fun step(line: String) {
        val bare = bare(line)
        if (bare != bare(written) && steps.none { bare(it) == bare }) steps += line
    }

    private fun bare(line: String) = line.filterNot(Char::isWhitespace)

    fun solved(): Solution? {
        var l = left.above
        var r = right.above
        val below = left.below * right.below
        if (below.degree > 0) {
            l = left.above * right.below
            r = right.above * left.below
        }
        // Brackets opened and like terms put together.
        step("${l.text()} = ${r.text()}")
        val all = l - r
        if (all.degree < 1) return null
        val answers = if (all.degree == 1) {
            // What has the unknown goes to one side and the numbers to the other, so that no minus is left before it.
            val much = l[1] - r[1]
            val number = r[0] - l[0]
            val turned = much.sign < 0
            val a = if (turned) -much else much
            val b = if (turned) -number else number
            step("${Powers(listOf(Ratio.ZERO, a)).text()} = ${b.text(comma)}")
            val root = b / a
            if (below.at(root).sign == 0) return null
            listOf(root.text(comma))
        } else roots(all.plain(), below) ?: return null
        val answer = if (answers.isEmpty()) listOf("$unknown \u2208 \u2205")
        else if (answers.size == 1) listOf("$unknown = ${answers[0]}")
        else answers.mapIndexed { i, a -> "$unknown${'\u2081' + i} = $a" }
        // A number that long was misread, or is no help.
        if (answer.any { it.length > 24 }) return null
        return Solution(steps.filter { s -> answer.none { bare(it) == bare(s) } }, answer)
    }

    private fun roots(all: Powers, below: Powers): List<String>? {
        val (a, b, c) = Triple(all[2], all[1], all[0])
        if (all.degree == 2 && b.sign == 0) {
            val square = -c / a
            step("$unknown\u00B2 = ${square.text(comma)}")
            if (square.sign < 0) return none()
        } else step("${all.text()} = 0")
        val found = ArrayList<Ratio>()
        var rest = all
        while (rest.degree > 0) {
            val root = wholeRoot(rest) ?: break
            found += root
            rest = rest.without(root)
        }
        if (rest.degree > 2) return null
        if (rest.degree == 2) {
            val odd = rest.plain()
            val under = odd[1] * odd[1] - Ratio(4) * odd[2] * odd[0]
            if (under.sign > 0) return if (found.isEmpty()) surds(odd, under.above) else null
            if (under.sign < 0 && found.isEmpty()) {
                step("D = ${under.text(null)} < 0")
                return none()
            }
        }
        if (found.isEmpty()) return null
        // The product is the clever way, and shows why there are two answers.
        if (rest.degree == 0 && b.sign != 0 && all.degree == 2) step(product(found))
        return found.distinct().filter { below.at(it).sign != 0 }.sortedWith { x, y -> (x - y).sign }.map { it.text(comma) }.ifEmpty { null }
    }

    /** No number that is on the line of numbers. */
    private fun none() = emptyList<String>()

    private fun product(roots: List<Ratio>): String {
        val factors = roots.sortedBy { if (it.sign == 0) 0 else 1 }.map { root -> if (root.sign == 0) "$unknown" else "(${Powers(listOf(-root, Ratio.ONE)).plain().text()})" }
        return (if (factors[0] == factors[1]) factors[0] + "\u00B2" else factors.joinToString("")) + " = 0"
    }

    /** A root that is a fraction: its upper part divides the last number, its lower part the first. */
    private fun wholeRoot(of: Powers): Ratio? {
        val p = of.plain()
        if (p[0].sign == 0) return Ratio.ZERO
        if (p.degree == 1) return -p[0] / p[1]
        if (p.degree == 2) {
            val under = (p[1] * p[1] - Ratio(4) * p[2] * p[0]).above
            if (under.signum() < 0) return null
            val root = BigInteger.valueOf(Math.round(Math.sqrt(under.toDouble())))
            return if (root * root == under) (Ratio(root) - p[1]) / (Ratio(2) * p[2]) else null
        }
        val last = p[0].above.abs()
        val first = p.parts.last().above
        if (last > BigInteger.valueOf(5_000) || first > BigInteger.valueOf(500)) return null
        fun parts(n: Int) = (1..n).filter { n % it == 0 }
        for (below in parts(first.toInt())) for (above in parts(last.toInt())) {
            val root = Ratio(above.toLong()) / Ratio(below.toLong())
            if (p.at(root).sign == 0) return root
            if (p.at(-root).sign == 0) return -root
        }
        return null
    }

    /** Both roots of a square that does not come out even, such as 1 - √2 and 1 + √2, the smaller first. */
    private fun surds(p: Powers, under: BigInteger): List<String> {
        if (under > BIG) throw ArithmeticException("Too large")
        var inside = under.toLong()
        var outside = 1L
        var k = 2L
        while (k * k <= inside) if (inside % (k * k) == 0L) { inside /= k * k; outside *= k } else k++
        val middle = -p[1].above
        val below = p[2].above * BigInteger.valueOf(2)
        val shared = middle.gcd(BigInteger.valueOf(outside)).gcd(below)
        val before = Ratio(middle / shared)
        val many = BigInteger.valueOf(outside) / shared
        val root = (if (many == BigInteger.ONE) "" else "$many") + "\u221A$inside"
        val under2 = below / shared
        return listOf(MINUS, '+').map { sign ->
            val line = if (before.sign == 0) (if (sign == MINUS) "$MINUS$root" else root) else "${before.text(null)} $sign $root"
            if (under2 == BigInteger.ONE) line else if (before.sign == 0) "$line/$under2" else "($line)/$under2"
        }
    }

    /** Reads one side. Anything unexpected ends it with an [IllegalArgumentException]. */
    private class Reader(private val text: String, private val unknown: Char) {
        private var at = 0
        private fun next() = text.getOrNull(at)
        private fun take(c: Char) = (next() == c).also { if (it) at++ }

        fun all() = sum().also { require(at == text.length) }

        private fun sum(): Side {
            var left = product()
            while (true) left = if (take('+')) left + product() else if (take('-')) left - product() else return left
        }

        private fun product(): Side {
            var left = signed()
            while (true) left = when {
                take('*') -> left * signed()
                take('/') -> left / signed()
                // 2x, 3(x + 1) and (x + 1)(x - 1). A number behind the unknown or a bracket was a power or misread.
                next() == '(' || next() == unknown -> left * power()
                else -> return left
            }
        }

        private fun signed(): Side = if (take('-')) Side(Powers(emptyList())) - signed() else if (take('+')) signed() else power()

        private fun power(): Side {
            val base = value()
            if (!take('^')) return base
            val n = next()?.takeIf { it in '0'..'9' }?.digitToInt()
            require(n != null && n in 1..4)
            at++
            require(next().let { it == null || it !in '0'..'9' && it != '^' && it != '.' })
            return (2..n).fold(base) { all, _ -> all * base }
        }

        private fun value(): Side {
            if (take('(')) return sum().also { require(take(')')) }
            if (take(unknown)) return Side(Powers(listOf(Ratio.ZERO, Ratio.ONE)))
            val start = at
            while (next()?.let { it in '0'..'9' || it == '.' } == true) at++
            val digits = text.substring(start, at)
            require(Regex("\\d{1,9}(\\.\\d{1,6})?").matches(digits))
            val after = digits.substringAfter('.', "")
            return Side(Powers(listOf(Ratio(BigInteger(digits.replace(".", "")), BigInteger.TEN.pow(after.length)))))
        }
    }

    companion object {
        fun of(line: String): Equation? {
            // Two numbers with a gap between them may be one number, or a sign that was missed.
            if (Regex("[\\d.,]\\s+[\\d.,]").containsMatchIn(line)) return null
            val plain = signed(line.filterNot(Char::isWhitespace).lowercase())
                // "15x2" where x is also the unknown is a power that was not seen as one, not a product.
                .also { if (Regex("\\d[x\u00D7]\\d").containsMatchIn(it) && Regex("(?<!\\d)[x\u00D7]|[x\u00D7](?!\\d)").containsMatchIn(it)) return null }
                .replace(Regex("(?<=\\d)[x\u00D7](?=\\d)"), "*")
                // Before a sign or at the end nothing can be multiplied, so it was the letter.
                .replace(Regex("\u00D7(?=[-+=)*/^]|$)"), "x").replace('\u00D7', '*')
            val sides = plain.split('=')
            if (sides.size != 2 || sides.any { it.isEmpty() }) return null
            val unknown = plain.filter(Char::isLetter).toSet().singleOrNull()?.takeIf { it in UNKNOWNS } ?: return null
            if (!plain.all { it == unknown || it in '0'..'9' || it in ".,()+-*/^=" }) return null
            // "1,000" may be one or a thousand.
            if (Regex("\\d[.,]\\d{3}(?!\\d)").containsMatchIn(plain) && !Regex("(?<!\\d)0[.,]\\d{3}").containsMatchIn(plain) || '.' in plain && ',' in plain) return null
            // "x = 3" and "x = 5/2" say it already.
            val said = Regex("-?\\d+([.,]\\d+)?(/\\d+)?")
            if (sides.indices.any { sides[it] == "$unknown" && said.matches(sides[1 - it]) }) return null
            return try {
                val (left, right) = sides.map { Reader(it.replace(',', '.'), unknown).all() }
                Equation(left, right, unknown, plain.firstOrNull { it == ',' || it == '.' }, plain.replace('*', '\u00B7').replace('-', MINUS).replace("^2", "\u00B2").replace("^3", "\u00B3"))
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        /** All ways to write a sign as one. */
        private fun signed(text: String) = text.replace(Regex("[\u2212\u2013\u2014]"), "-").replace(Regex("[\u00B7\u2022*]"), "*")
            .replace(Regex("[:\u00F7]"), "/").replace("\u00B2", "^2").replace("\u00B3", "^3").replace(Regex("[\\[{]"), "(").replace(Regex("[\\]}]"), ")")
    }
}
