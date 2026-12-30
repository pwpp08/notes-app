package io.github.pwpp08.notes.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Tracks daily High-Reasoning / 3D calls (gemini-4-hydrogen / gemini-3.8-flash),
 * resetting at midnight Pacific Time (America/Los_Angeles) to match Google AI Studio quotas.
 */
class DailyQuota(
    private val prefs: SharedPreferences,
    val limit: Int = DEFAULT_DAILY_LIMIT,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context, limit: Int = DEFAULT_DAILY_LIMIT) : this(
        context.getSharedPreferences("daily_quota", Context.MODE_PRIVATE),
        limit,
    )

    fun used(): Int {
        val today = pacificDayKey(clock())
        return if (prefs.getString(KEY_DAY, null) == today) prefs.getInt(KEY_COUNT, 0) else 0
    }

    fun remaining(): Int = (limit - used()).coerceAtLeast(0)

    fun record() {
        val today = pacificDayKey(clock())
        val next = if (prefs.getString(KEY_DAY, null) == today) prefs.getInt(KEY_COUNT, 0) + 1 else 1
        prefs.edit {
            putString(KEY_DAY, today)
            putInt(KEY_COUNT, next)
        }
    }

    companion object {
        const val DEFAULT_DAILY_LIMIT = 20
        private const val KEY_DAY = "day_pt"
        private const val KEY_COUNT = "count"
        private val PACIFIC = ZoneId.of("America/Los_Angeles")
        private val FORMAT = DateTimeFormatter.ISO_LOCAL_DATE

        /** Date string in Pacific Time (YYYY-MM-DD) for quota bucket reset. */
        fun pacificDayKey(epochMillis: Long): String =
            Instant.ofEpochMilli(epochMillis).atZone(PACIFIC).toLocalDate().format(FORMAT)
    }
}
