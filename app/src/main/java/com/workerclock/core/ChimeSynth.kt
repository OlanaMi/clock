package com.workerclock.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin PCM felt-mallet / soft-bell chime synthesizer for [ReminderType] alerts.
 *
 * Prepends [LEAD_SILENCE_MS] of zero samples so hardware speaker amplifiers
 * (e.g. Nexus 7 `audio_hw_primary`, ~88ms wake latency) power up before the
 * first audible note begins. Two notes overlap with a gentle raised-cosine
 * attack and fast-fading harmonic warmth for a calm, non-brassy ring.
 */
object ChimeSynth {
    const val SAMPLE_RATE = 22_050
    const val LEAD_SILENCE_MS = 180

    private const val NOTE_GAP_MS = 240
    private const val NOTE1_DURATION_MS = 850
    private const val NOTE2_DURATION_MS = 950
    private const val NOTE1_TAU_SEC = 0.28
    private const val NOTE2_TAU_SEC = 0.34
    private const val ATTACK_MS = 22
    private const val RELEASE_MS = 40
    private const val HARMONIC_WEIGHT = 0.12
    private const val HARMONIC_TAU_SEC = 0.06
    private const val NOTE_AMPLITUDE_SCALE = 0.40

    fun leadSilenceSamples(): Int = SAMPLE_RATE * LEAD_SILENCE_MS / 1000

    fun synthesize(type: ReminderType): ShortArray {
        val (freq1, freq2) = when (type) {
            ReminderType.WATER -> 659.25 to 587.33 // Gentle descending whole step: E5 -> D5
            ReminderType.MOVE -> 392.00 to 493.88  // Warm mellow major third: G4 -> B4
        }

        val leadSamples = leadSilenceSamples()
        val gapSamples = SAMPLE_RATE * NOTE_GAP_MS / 1000
        val note1Samples = SAMPLE_RATE * NOTE1_DURATION_MS / 1000
        val note2Samples = SAMPLE_RATE * NOTE2_DURATION_MS / 1000
        val totalSamples = leadSamples + gapSamples + note2Samples

        val mix = DoubleArray(totalSamples)
        mixSoftNote(mix, leadSamples, note1Samples, freq1, NOTE1_TAU_SEC)
        mixSoftNote(mix, leadSamples + gapSamples, note2Samples, freq2, NOTE2_TAU_SEC)

        val out = ShortArray(totalSamples)
        val maxAmp = Short.MAX_VALUE.toDouble()
        for (i in 0 until totalSamples) {
            out[i] = (mix[i] * maxAmp).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    private fun mixSoftNote(
        mix: DoubleArray,
        offset: Int,
        length: Int,
        freqHz: Double,
        tauSec: Double
    ) {
        val attackSamples = (SAMPLE_RATE * ATTACK_MS / 1000).coerceAtLeast(1)
        val releaseSamples = (SAMPLE_RATE * RELEASE_MS / 1000).coerceAtLeast(1)

        for (i in 0 until length) {
            val dst = offset + i
            if (dst >= mix.size) break
            val tSec = i.toDouble() / SAMPLE_RATE.toDouble()

            val attackEnv = if (i < attackSamples) {
                0.5 * (1.0 - cos(PI * i.toDouble() / attackSamples.toDouble()))
            } else {
                1.0
            }
            val decayEnv = exp(-tSec / tauSec)
            val remaining = length - 1 - i
            val releaseEnv = if (remaining < releaseSamples) {
                remaining.toDouble() / releaseSamples.toDouble()
            } else {
                1.0
            }

            val phase = 2.0 * PI * freqHz * tSec
            val shimmer = HARMONIC_WEIGHT * sin(2.0 * phase) * exp(-tSec / HARMONIC_TAU_SEC)
            val wave = sin(phase) + shimmer
            mix[dst] += wave * attackEnv * decayEnv * releaseEnv * NOTE_AMPLITUDE_SCALE
        }
    }
}
