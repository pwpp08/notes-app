package io.github.pwpp08.notes.ui.widgets

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** Reads what people write for a graph, such as "y = 2sin(x)" or "x^2/3 - 1". Angles are in radians. */
object Formula {
    private val functions = mapOf<String, (Double) -> Double>(
        "arcsin" to Math::asin, "arccos" to Math::acos, "arctan" to Math::atan,
        "asin" to Math::asin, "acos" to Math::acos, "atan" to Math::atan,
        "sinh" to Math::sinh, "cosh" to Math::cosh, "tanh" to Math::tanh,
        "sqrt" to ::sqrt, "sin" to Math::sin, "cos" to Math::cos, "tan" to Math::tan,
        "log" to Math::log10, "exp" to Math::exp, "abs" to { v -> abs(v) }, "ln" to Math::log,
        "√" to ::sqrt,
    )
    private val constants = mapOf("pi" to Math.PI, "π" to Math.PI, "e" to Math.E)

    /** Null when it cannot be read. */
    fun read(text: String): ((Double) -> Double)? {
        val plain = text.lowercase().filterNot(Char::isWhitespace)
            .replace('−', '-').replace('·', '*').replace('×', '*').replace('÷', '/').replace(',', '.')
            .replace("²", "^2").replace("³", "^3")
            .removePrefix("y=").removePrefix("f(x)=")
        return try {
            Reader(plain).all()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private class Reader(private val text: String) {
        private var at = 0

        private fun next() = text.getOrNull(at)
        private fun take(c: Char) = (next() == c).also { if (it) at++ }

        fun all(): (Double) -> Double = sum().also { require(at == text.length) }

        private fun sum(): (Double) -> Double {
            var left = product()
            while (true) {
                val a = left
                left = when {
                    take('+') -> product().let { b -> { x -> a(x) + b(x) } }
                    take('-') -> product().let { b -> { x -> a(x) - b(x) } }
                    else -> return left
                }
            }
        }

        private fun product(): (Double) -> Double {
            var left = signed()
            while (true) {
                val a = left
                left = when {
                    take('*') -> signed().let { b -> { x -> a(x) * b(x) } }
                    take('/') -> signed().let { b -> { x -> a(x) / b(x) } }
                    // Things side by side are multiplied: 2x, 3sin(x), (x+1)(x-1).
                    next()?.let { it == '(' || it.isLetterOrDigit() || it == '.' || it == '√' } == true ->
                        power().let { b -> { x -> a(x) * b(x) } }
                    else -> return left
                }
            }
        }

        /** The sign counts for less than a power: -x^2 is -(x^2). */
        private fun signed(): (Double) -> Double = when {
            take('-') -> signed().let { a -> { x -> -a(x) } }
            take('+') -> signed()
            else -> power()
        }

        private fun power(): (Double) -> Double {
            val base = value()
            if (!take('^')) return base
            val exponent = signed()
            return { x -> base(x).pow(exponent(x)) }
        }

        private fun value(): (Double) -> Double {
            if (take('(')) return sum().also { require(take(')')) }
            if (take('|')) return sum().let { a -> require(take('|')); { x -> abs(a(x)) } }
            val start = at
            while (next()?.let { it.isDigit() || it == '.' } == true) at++
            if (at > start) {
                val number = requireNotNull(text.substring(start, at).toDoubleOrNull())
                return { number }
            }
            for ((name, function) in functions) if (text.startsWith(name, at)) {
                at += name.length
                // sin x and sin 2x need no brackets, and sin^2(x) is (sin x)^2.
                val exponent = if (take('^')) value() else null
                val inner = if (next() == '(') value() else factor()
                return if (exponent == null) { x -> function(inner(x)) } else { x -> function(inner(x)).pow(exponent(x)) }
            }
            for ((name, constant) in constants) if (text.startsWith(name, at)) {
                at += name.length
                return { constant }
            }
            require(take('x'))
            return { it }
        }

        private fun factor(): (Double) -> Double {
            var left = signed()
            while (next()?.let { it.isDigit() || it == 'x' || it == 'π' } == true) {
                val a = left
                val b = power()
                left = { x -> a(x) * b(x) }
            }
            return left
        }
    }
}
