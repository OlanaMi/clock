package com.workerclock.core

enum class ClockGranularity {
    /** Relaxed HH:MM clock (4 digits, 1 worker, multi-second lookahead before :00). */
    MINUTE,

    /** Fast HH:MM:SS clock (6 digits, 2 workers: one for HH:MM and one for SS). */
    SECOND
}

enum class HourFormat {
    H24,
    H12
}

/**
 * Pure configuration for the clock engine.
 * All time windows are in milliseconds.
 */
data class ClockConfig(
    val granularity: ClockGranularity = ClockGranularity.MINUTE,
    val hourFormat: HourFormat = HourFormat.H24,
    /** Lookahead window for HH:MM minute transitions (finishes exactly at :00.000). */
    val minuteTransitionWindowMs: Long = 9_000L,
    /** Lookahead window for SS second transitions in SECOND mode (finishes at .000). */
    val secondTransitionWindowMs: Long = 420L
) {
    init {
        require(minuteTransitionWindowMs in 1_000L..55_000L) {
            "minuteTransitionWindowMs must be between 1000 and 55000"
        }
        require(secondTransitionWindowMs in 150L..900L) {
            "secondTransitionWindowMs must be between 150 and 900"
        }
    }

    val digitCount: Int
        get() = when (granularity) {
            ClockGranularity.MINUTE -> 4
            ClockGranularity.SECOND -> 6
        }
}

/**
 * Timezone-independent wall-clock reading passed into the pure core.
 */
data class WallClockTime(
    val hour24: Int,
    val minute: Int,
    val second: Int,
    val millis: Int
) {
    init {
        require(hour24 in 0..23) { "hour24 out of range: $hour24" }
        require(minute in 0..59) { "minute out of range: $minute" }
        require(second in 0..59) { "second out of range: $second" }
        require(millis in 0..999) { "millis out of range: $millis" }
    }

    val msIntoMinute: Long
        get() = second * 1_000L + millis

    val msRemainingInMinute: Long
        get() = 60_000L - msIntoMinute

    val msRemainingInSecond: Long
        get() = 1_000L - millis

    fun nextMinute(): WallClockTime {
        val totalMinutes = (hour24 * 60 + minute + 1) % (24 * 60)
        return WallClockTime(
            hour24 = totalMinutes / 60,
            minute = totalMinutes % 60,
            second = 0,
            millis = 0
        )
    }

    fun nextSecond(): WallClockTime {
        val totalSeconds = (hour24 * 3600 + minute * 60 + second + 1) % (24 * 3600)
        return WallClockTime(
            hour24 = totalSeconds / 3600,
            minute = (totalSeconds % 3600) / 60,
            second = totalSeconds % 60,
            millis = 0
        )
    }

    fun formatDigits(config: ClockConfig): List<Int?> {
        val displayHour = when (config.hourFormat) {
            HourFormat.H24 -> hour24
            HourFormat.H12 -> {
                val h = hour24 % 12
                if (h == 0) 12 else h
            }
        }
        val h1: Int? = if (config.hourFormat == HourFormat.H12 && displayHour < 10) {
            null // Blank leading zero in 12-hour mode
        } else {
            displayHour / 10
        }
        val h2 = displayHour % 10
        val m1 = minute / 10
        val m2 = minute % 10
        return when (config.granularity) {
            ClockGranularity.MINUTE -> listOf(h1, h2, m1, m2)
            ClockGranularity.SECOND -> listOf(h1, h2, m1, m2, second / 10, second % 10)
        }
    }
}
