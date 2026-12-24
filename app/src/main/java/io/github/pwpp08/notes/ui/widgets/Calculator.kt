package io.github.pwpp08.notes.ui.widgets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.pow

/** A pocket calculator: numbers and operators are worked out as they are typed, × before +. */
class Calculator {
    var display by mutableStateOf("0")
        private set
    var degrees by mutableStateOf(true)

    /** The operator waiting for its second number. */
    var waiting by mutableStateOf<Char?>(null)
        private set

    private val pending = ArrayDeque<Pair<Double, Char>>()
    private var value = 0.0
    private var typing = false
    private var repeat: Pair<Char, Double>? = null

    fun press(key: String) {
        if (display == ERROR && key != "AC") press("AC")
        when (key) {
            in "0".."9", "." -> type(key)
            "⌫" -> if (typing) typed(display.dropLast(1).ifEmpty { "0" }.let { if (it == "-") "0" else it })
            "AC" -> {
                pending.clear()
                waiting = null
                repeat = null
                typing = false
                show(0.0)
            }
            "±" -> if (typing) typed(if (display.startsWith("-")) display.drop(1) else "-$display") else show(-value)
            // After + or − it is a part of what came before: 50 + 10 % is 55.
            "%" -> show(if (pending.lastOrNull()?.second in listOf('+', '−')) pending.last().first * value / 100 else value / 100)
            "+", "−", "×", "÷", "^" -> operator(key[0])
            "=" -> equals()
            "π" -> show(Math.PI)
            "e" -> show(Math.E)
            else -> show(function(key, value))
        }
    }

    private fun type(key: String) {
        val now = if (typing) display else "0"
        if (key == "." && '.' in now || now.count(Char::isDigit) >= 15) return
        waiting = null
        typing = true
        typed(if (now == "0" && key != ".") key else if (now == "-0" && key != ".") "-$key" else now + key)
    }

    private fun typed(text: String) {
        display = text
        value = text.toDouble()
    }

    private fun show(result: Double) {
        value = if (result == 0.0) 0.0 else result
        typing = false
        waiting = null
        display = write(value)
    }

    private fun operator(op: Char) {
        // A second operator in a row takes the place of the first.
        if (waiting != null) {
            val (first, _) = pending.removeLast()
            value = first
        }
        settle(weight(op))
        pending.addLast(value to op)
        show(value)
        waiting = op
        repeat = null
    }

    private fun equals() {
        val again = repeat
        if (pending.isEmpty() && again != null) return show(work(value, again.first, again.second)).also { repeat = again }
        repeat = pending.lastOrNull()?.let { it.second to value }
        settle(0)
        show(value)
    }

    /** Works out everything that binds at least this strongly. Powers go from right to left. */
    private fun settle(weight: Int) {
        while (pending.isNotEmpty() && weight(pending.last().second).let { it >= weight && !(it == 3 && weight == 3) }) {
            val (first, op) = pending.removeLast()
            value = work(first, op, value)
        }
    }

    private fun weight(op: Char) = when (op) {
        '+', '−' -> 1
        '×', '÷' -> 2
        else -> 3
    }

    private fun work(a: Double, op: Char, b: Double) = when (op) {
        '+' -> a + b
        '−' -> a - b
        '×' -> a * b
        '÷' -> if (b == 0.0) Double.NaN else a / b
        else -> a.pow(b)
    }

    private fun function(key: String, v: Double): Double {
        val angle = if (degrees) Math.toRadians(v) else v
        return when (key) {
            // Without this, sin 180° would be 0.0000000000000001 and tan 90° a very large number.
            "sin" -> round(Math.sin(angle))
            "cos" -> round(Math.cos(angle))
            "tan" -> if (round(Math.cos(angle)) == 0.0) Double.NaN else round(Math.tan(angle))
            "ln" -> if (v > 0) Math.log(v) else Double.NaN
            "log" -> if (v > 0) Math.log10(v) else Double.NaN
            "√" -> Math.sqrt(v)
            "x²" -> v * v
            "1/x" -> if (v == 0.0) Double.NaN else 1 / v
            "x!" -> if (v < 0 || v != Math.floor(v) || v > 170) Double.NaN else (1..v.toInt()).fold(1.0) { a, b -> a * b }
            else -> error("No key $key")
        }
    }

    private fun round(v: Double) = Math.rint(v * 1e14) / 1e14

    companion object {
        const val ERROR = "Error"

        fun write(v: Double): String {
            if (v.isNaN() || v.isInfinite()) return ERROR
            // Twelve digits hide the tail of 0.1 + 0.2.
            val rounded = BigDecimal(v).round(MathContext(12)).stripTrailingZeros()
            if (rounded.signum() == 0) return "0"
            return if (abs(v) >= 1e12 || abs(v) < 1e-7) {
                rounded.round(MathContext(8)).stripTrailingZeros().let {
                    val power = it.precision() - it.scale() - 1
                    "${it.movePointLeft(power).stripTrailingZeros().toPlainString()}e$power"
                }
            } else {
                rounded.toPlainString()
            }
        }
    }
}
