package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SevenSegmentAndConfigTest {

    @Test
    fun `seven segment masks have expected active segment counts for all digits`() {
        val expectedCounts = mapOf(
            null to 0,
            0 to 6,
            1 to 2,
            2 to 5,
            3 to 5,
            4 to 4,
            5 to 5,
            6 to 6,
            7 to 3,
            8 to 7,
            9 to 6
        )
        for ((digit, count) in expectedCounts) {
            assertEquals("Digit $digit segment count", count, SevenSegment.activeSegments(digit).size)
        }
    }

    @Test
    fun `seven segment rejects out of range digits`() {
        assertThrows(IllegalArgumentException::class.java) { SevenSegment.maskFor(-1) }
        assertThrows(IllegalArgumentException::class.java) { SevenSegment.maskFor(10) }
    }

    @Test
    fun `wall clock formats 24h and 12h digits accurately`() {
        val cfg24 = ClockConfig(ClockGranularity.MINUTE, HourFormat.H24)
        val cfg12 = ClockConfig(ClockGranularity.MINUTE, HourFormat.H12)
        val cfgSec = ClockConfig(ClockGranularity.SECOND, HourFormat.H24)

        assertEquals(listOf(0, 0, 0, 5), WallClockTime(0, 5, 0, 0).formatDigits(cfg24))
        assertEquals(listOf(1, 2, 0, 5), WallClockTime(0, 5, 0, 0).formatDigits(cfg12))
        assertEquals(listOf(null, 9, 4, 2), WallClockTime(9, 42, 0, 0).formatDigits(cfg12))
        assertEquals(listOf(null, 1, 0, 0), WallClockTime(13, 0, 0, 0).formatDigits(cfg12))
        assertEquals(listOf(2, 3, 5, 9, 5, 8), WallClockTime(23, 59, 58, 0).formatDigits(cfgSec))
    }

    @Test
    fun `wall clock minute and second rollovers wrap cleanly at midnight`() {
        assertEquals(WallClockTime(0, 0, 0, 0), WallClockTime(23, 59, 45, 500).nextMinute())
        assertEquals(WallClockTime(13, 0, 0, 0), WallClockTime(12, 59, 59, 999).nextSecond())
        assertEquals(WallClockTime(0, 0, 0, 0), WallClockTime(23, 59, 59, 999).nextSecond())
    }

    @Test
    fun `clock config rejects invalid transition windows`() {
        assertThrows(IllegalArgumentException::class.java) {
            ClockConfig(minuteTransitionWindowMs = 500L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ClockConfig(secondTransitionWindowMs = 50L)
        }
    }
}
