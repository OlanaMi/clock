package com.workerclock.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Pure-Kotlin ambient-light brightness controller with a continuous log-lux curve,
 * exponential temporal filtering, hysteresis deadband, and slew-rate limiting.
 *
 * Designed for Android's on-change [android.hardware.Sensor.TYPE_LIGHT]: callers
 * push readings via [onLuxSample] and tick [step] on a timer while [isSettled] is false.
 */
class AutoDimController {

    private var initialized: Boolean = false
    private var latestRawLogLux: Float = 0f
    private var filteredLogLux: Float = 0f
    private var latchedTarget: Float = MIN_BRIGHTNESS
    private var currentBrightness: Float = MIN_BRIGHTNESS
    private var lastAppliedBrightness: Float = MIN_BRIGHTNESS
    private var lastStepMs: Long = 0L
    private var pendingDir: Int = 0
    private var pendingSinceMs: Long = 0L
    private var trackingActive: Boolean = false

    /**
     * Records a new ambient light sample (in lux). Non-finite or negative values are ignored.
     * Returns a new window brightness value if one should be applied, or null otherwise.
     */
    fun onLuxSample(lux: Float, nowMs: Long): Float? {
        if (!lux.isFinite() || lux < 0f) return null

        val clampedLux = lux.coerceAtMost(MAX_LUX)
        val rawLogLux = ln(1f + clampedLux)

        if (!initialized) {
            initialized = true
            latestRawLogLux = rawLogLux
            filteredLogLux = rawLogLux
            val initial = targetBrightnessForLogLux(rawLogLux)
            latchedTarget = initial
            currentBrightness = initial
            lastAppliedBrightness = initial
            lastStepMs = nowMs
            pendingDir = 0
            pendingSinceMs = 0L
            trackingActive = false
            return currentBrightness
        }

        val update = step(nowMs)
        latestRawLogLux = rawLogLux
        updatePendingState(nowMs)
        return update
    }

    /**
     * Advances the temporal filter and slew-rate limiter to [nowMs].
     * Returns a new window brightness value if one should be applied, or null otherwise.
     */
    fun step(nowMs: Long): Float? {
        if (!initialized) return null

        val dtMs = (nowMs - lastStepMs).coerceIn(0L, MAX_DT_MS)
        lastStepMs = nowMs
        val dtSec = dtMs / 1000f

        if (dtSec > 0f) {
            val alpha = 1f - exp(-dtSec / LUX_TAU_SEC)
            filteredLogLux += (latestRawLogLux - filteredLogLux) * alpha
            if (abs(latestRawLogLux - filteredLogLux) < LOG_LUX_SETTLE_EPS) {
                filteredLogLux = latestRawLogLux
            }
        }

        updatePendingState(nowMs)
        if (trackingActive) {
            latchedTarget = targetBrightnessForLogLux(filteredLogLux)
        }

        if (dtSec > 0f) {
            val maxDelta = MAX_SLEW_PER_SEC * dtSec
            val delta = latchedTarget - currentBrightness
            currentBrightness = if (abs(delta) <= maxDelta) {
                latchedTarget
            } else {
                currentBrightness + if (delta > 0f) maxDelta else -maxDelta
            }
        }

        if (trackingActive &&
            abs(filteredLogLux - latestRawLogLux) < LOG_LUX_SETTLE_EPS &&
            abs(currentBrightness - latchedTarget) < BRIGHTNESS_SETTLE_EPS
        ) {
            trackingActive = false
        }

        val shouldApply = abs(currentBrightness - lastAppliedBrightness) >= APPLY_EPSILON ||
            (currentBrightness == latchedTarget && lastAppliedBrightness != currentBrightness)
        return if (shouldApply) {
            lastAppliedBrightness = currentBrightness
            currentBrightness
        } else {
            null
        }
    }

    private fun updatePendingState(nowMs: Long) {
        if (trackingActive) return
        val rawCandidate = targetBrightnessForLogLux(latestRawLogLux)
        val diff = rawCandidate - latchedTarget
        val atExtreme = rawCandidate <= MIN_BRIGHTNESS + EXTREME_EPS ||
            rawCandidate >= MAX_BRIGHTNESS - EXTREME_EPS
        val outside = abs(diff) >= DEADBAND || (atExtreme && abs(diff) >= APPLY_EPSILON)
        if (!outside) {
            pendingDir = 0
            return
        }
        val dir = if (diff > 0f) 1 else -1
        if (dir != pendingDir) {
            pendingDir = dir
            pendingSinceMs = nowMs
        } else if (nowMs - pendingSinceMs >= HOLD_MS) {
            trackingActive = true
            pendingDir = 0
        }
    }

    /** Returns true when no further [step] ticks are needed until the next [onLuxSample]. */
    fun isSettled(): Boolean {
        if (!initialized) return true
        return !trackingActive &&
            pendingDir == 0 &&
            abs(filteredLogLux - latestRawLogLux) < LOG_LUX_SETTLE_EPS &&
            abs(currentBrightness - latchedTarget) < BRIGHTNESS_SETTLE_EPS
    }

    /** Clears filter state so the next [onLuxSample] snaps immediately. */
    fun reset() {
        initialized = false
        latestRawLogLux = 0f
        filteredLogLux = 0f
        latchedTarget = MIN_BRIGHTNESS
        currentBrightness = MIN_BRIGHTNESS
        lastAppliedBrightness = MIN_BRIGHTNESS
        lastStepMs = 0L
        pendingDir = 0
        pendingSinceMs = 0L
        trackingActive = false
    }

    companion object {
        const val MIN_BRIGHTNESS = 0.04f
        const val MAX_BRIGHTNESS = 0.70f
        const val MAX_LUX = 500f
        const val LUX_GAMMA = 1.4f
        const val LUX_TAU_SEC = 2.5f
        const val DEADBAND = 0.04f
        const val HOLD_MS = 800L
        const val MAX_SLEW_PER_SEC = 0.12f
        const val APPLY_EPSILON = 0.004f

        private const val EXTREME_EPS = 0.005f
        private const val LOG_LUX_SETTLE_EPS = 1e-2f
        private const val BRIGHTNESS_SETTLE_EPS = 1e-4f
        private const val MAX_DT_MS = 500L
        private val MAX_LOG_LUX = ln(1f + MAX_LUX)

        fun targetBrightnessForLux(lux: Float): Float {
            val clampedLux = lux.coerceIn(0f, MAX_LUX)
            return targetBrightnessForLogLux(ln(1f + clampedLux))
        }

        fun targetBrightnessForLogLux(logLux: Float): Float {
            val u = (logLux / MAX_LOG_LUX).coerceIn(0f, 1f)
            val curved = u.pow(LUX_GAMMA)
            return MIN_BRIGHTNESS + (MAX_BRIGHTNESS - MIN_BRIGHTNESS) * curved
        }
    }
}
