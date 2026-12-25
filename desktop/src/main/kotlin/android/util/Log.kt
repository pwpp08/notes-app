package android.util

/** Stands in for Android's log, which the shared code writes to. */
object Log {
    fun i(tag: String, message: String, e: Throwable? = null) = say("I", tag, message, e)
    fun w(tag: String, message: String, e: Throwable? = null) = say("W", tag, message, e)
    fun e(tag: String, message: String, e: Throwable? = null) = say("E", tag, message, e)

    private fun say(level: String, tag: String, message: String, e: Throwable?): Int {
        System.err.println("$level $tag: $message${e?.let { " ($it)" }.orEmpty()}")
        return 0
    }
}
