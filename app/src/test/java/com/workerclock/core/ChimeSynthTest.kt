package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ChimeSynthTest {

    @Test
    fun waterAndMoveChimesHaveLeadSilenceGentlePeakAndSmoothTail() {
        val lead = ChimeSynth.leadSilenceSamples()
        assertEquals(ChimeSynth.SAMPLE_RATE * 180 / 1000, lead)

        val water = ChimeSynth.synthesize(ReminderType.WATER)
        val move = ChimeSynth.synthesize(ReminderType.MOVE)

        assertEquals(water.size, move.size)
        assertTrue("Expected resonant PCM buffer > lead + 20000", water.size > lead + 20_000)

        for ((label, pcm) in listOf("water" to water, "move" to move)) {
            for (i in 0 until lead) {
                assertEquals("Expected zero lead sample for $label at $i", 0.toShort(), pcm[i])
            }

            var peak = 0
            for (i in lead until pcm.size) {
                val amp = abs(pcm[i].toInt())
                if (amp > peak) peak = amp
            }
            assertTrue(
                "Expected gentle audible peak in 6000..26000 for $label, got $peak",
                peak in 6_000..26_000
            )

            var tailPeak = 0
            for (i in (pcm.size - 100) until pcm.size) {
                val amp = abs(pcm[i].toInt())
                if (amp > tailPeak) tailPeak = amp
            }
            assertTrue("Expected smooth tail < 500 for $label, got $tailPeak", tailPeak < 500)
        }

        assertFalse("Expected distinct waveforms for WATER and MOVE", water.contentEquals(move))
    }
}
