package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AutoDimControllerTest {

    @Test
    fun logLuxCurveIsBoundedAndStrictlyIncreasing() {
        val b0 = AutoDimController.targetBrightnessForLux(0f)
        val b3 = AutoDimController.targetBrightnessForLux(3f)
        val b15 = AutoDimController.targetBrightnessForLux(15f)
        val b80 = AutoDimController.targetBrightnessForLux(80f)
        val b500 = AutoDimController.targetBrightnessForLux(500f)
        val b2000 = AutoDimController.targetBrightnessForLux(2000f)

        assertEquals(AutoDimController.MIN_BRIGHTNESS, b0, 1e-5f)
        assertEquals(AutoDimController.MAX_BRIGHTNESS, b500, 1e-5f)
        assertEquals(AutoDimController.MAX_BRIGHTNESS, b2000, 1e-5f)
        assertTrue(b0 < b3)
        assertTrue(b3 < b15)
        assertTrue(b15 < b80)
        assertTrue(b80 < b500)
    }

    @Test
    fun initialSampleSnapsAndIsSettled() {
        val controller = AutoDimController()
        val initial = controller.onLuxSample(40f, 1_000L)

        assertNotNull(initial)
        assertEquals(AutoDimController.targetBrightnessForLux(40f), initial!!, 1e-5f)
        assertTrue(controller.isSettled())
        assertNull(controller.step(1_100L))
    }

    @Test
    fun jitterAroundFormerThresholdsProducesNoChanges() {
        val ranges = listOf(
            3f to listOf(2f, 4f, 2.5f, 3.8f, 2.1f, 3.9f),
            15f to listOf(13f, 17f, 14f, 16.5f, 13.5f, 16.8f),
            80f to listOf(75f, 85f, 77f, 83f, 76f, 84f)
        )

        for ((baseline, samples) in ranges) {
            val controller = AutoDimController()
            var now = 0L
            assertNotNull(controller.onLuxSample(baseline, now))

            for (i in 0 until 30) {
                now += 200L
                val sample = samples[i % samples.size]
                assertNull(
                    "Unexpected brightness jump at baseline=$baseline sample=$sample",
                    controller.onLuxSample(sample, now)
                )
            }
        }
    }

    @Test
    fun briefShadowAndSpikeAreFilteredOut() {
        val controller = AutoDimController()
        var now = 0L
        assertNotNull(controller.onLuxSample(100f, now))

        // 0.4s drop to 0 lux
        now += 100L
        assertNull(controller.onLuxSample(0f, now))
        repeat(3) {
            now += 100L
            assertNull(controller.step(now))
        }
        // Return to baseline 100 lux
        now += 100L
        assertNull(controller.onLuxSample(100f, now))
        repeat(130) {
            now += 100L
            assertNull(controller.step(now))
        }
        assertTrue(controller.isSettled())

        // 0.4s bright spike to 500 lux
        now += 100L
        assertNull(controller.onLuxSample(500f, now))
        repeat(3) {
            now += 100L
            assertNull(controller.step(now))
        }
        now += 100L
        assertNull(controller.onLuxSample(100f, now))
        repeat(130) {
            now += 100L
            assertNull(controller.step(now))
        }
        assertTrue(controller.isSettled())
    }

    @Test
    fun singleEventStepChangeRampsSmoothlyToTarget() {
        val controller = AutoDimController()
        var now = 0L
        val start = controller.onLuxSample(150f, now)!!
        val darkTarget = AutoDimController.targetBrightnessForLux(1f)

        // Single on-change event: no more sensor samples follow
        now += 100L
        val onEvent = controller.onLuxSample(1f, now)
        assertNull(onEvent)
        assertFalse(controller.isSettled())

        val applied = mutableListOf(start)
        var lastAppliedMs = now

        for (i in 0 until 200) {
            now += 100L
            val next = controller.step(now)
            if (next != null) {
                val last = applied.last()
                val elapsedSec = (now - lastAppliedMs) / 1000f
                assertTrue(
                    "Expected smooth monotonic decrease: $last -> $next",
                    next < last
                )
                assertTrue(
                    "Slew rate exceeded: delta=${abs(last - next)} elapsedSec=$elapsedSec",
                    abs(last - next) <= AutoDimController.MAX_SLEW_PER_SEC * elapsedSec + 1e-4f
                )
                applied.add(next)
                lastAppliedMs = now
            }
            if (controller.isSettled()) break
        }

        assertTrue("Expected controller to settle", controller.isSettled())
        assertTrue("Expected multiple intermediate steps, got ${applied.size}", applied.size > 5)
        assertEquals(darkTarget, applied.last(), 1e-2f)
    }

    @Test
    fun invalidInputsAreIgnoredAndResetReArmsInitialSnap() {
        val controller = AutoDimController()
        assertNull(controller.onLuxSample(-5f, 0L))
        assertNull(controller.onLuxSample(Float.NaN, 100L))
        assertNull(controller.onLuxSample(Float.POSITIVE_INFINITY, 200L))
        assertTrue(controller.isSettled())

        val first = controller.onLuxSample(200f, 300L)
        assertNotNull(first)
        assertNull(controller.onLuxSample(-1f, 400L))
        assertNull(controller.onLuxSample(Float.NaN, 500L))
        assertTrue(controller.isSettled())

        controller.reset()
        assertTrue(controller.isSettled())
        val afterReset = controller.onLuxSample(5f, 600L)
        assertNotNull(afterReset)
        assertEquals(AutoDimController.targetBrightnessForLux(5f), afterReset!!, 1e-5f)
    }
}
