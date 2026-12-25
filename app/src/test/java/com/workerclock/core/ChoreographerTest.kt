package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class ChoreographerTest {

    @Test
    fun `idle period displays exact current minute and triggers watch check before shift`() {
        val cfg = ClockConfig(ClockGranularity.MINUTE, HourFormat.H24, minuteTransitionWindowMs = 9_000L)
        val ch = Choreographer(cfg)

        // Mid-minute idle at 12:34:30.000
        val idleScene = ch.evaluate(WallClockTime(12, 34, 30, 0))
        assertFalse(idleScene.isTransitionActive)
        assertEquals(SevenSegment.activeSlots(listOf(1, 2, 3, 4)), litSlotsOf(idleScene))
        assertEquals(1, idleScene.workers.size)
        assertEquals(WorkerAction.IDLE_REST, idleScene.workers[0].action)

        // Coffee break window at 12:34:15.000
        val coffeeScene = ch.evaluate(WallClockTime(12, 34, 15, 0))
        assertEquals(WorkerAction.IDLE_COFFEE, coffeeScene.workers[0].action)

        // Watch check 1.5s before lookahead shift starts (shift starts at :51.000)
        val warnScene = ch.evaluate(WallClockTime(12, 34, 49, 500))
        assertFalse(warnScene.isTransitionActive)
        assertEquals(WorkerAction.IDLE_CHECK_WATCH, warnScene.workers[0].action)
    }

    @Test
    fun `lookahead transition completes exact target display right at rollover boundary`() {
        val cfg = ClockConfig(ClockGranularity.MINUTE, HourFormat.H24, minuteTransitionWindowMs = 9_000L)
        val ch = Choreographer(cfg)

        // Worst-case 4-digit midnight rollover: 23:59 -> 00:00
        val start = ch.evaluate(WallClockTime(23, 59, 51, 0))
        assertTrue(start.isTransitionActive)
        assertEquals(SevenSegment.activeSlots(listOf(2, 3, 5, 9)), litSlotsOf(start))

        // Mid-transition at 23:59:55.500: worker must remain on valid catwalk or ladder
        val mid = ch.evaluate(WallClockTime(23, 59, 55, 500))
        assertTrue(mid.isTransitionActive)
        assertTrue(mid.minuteTransitionProgress in 0.45f..0.55f)
        val w = mid.workers.single()
        val onLevel = w.y.roundToInt() in ch.layout.levelYs
        val onLadder = w.x.roundToInt() in ch.layout.ladderXs
        assertTrue("Worker (${w.x}, ${w.y}) floated off catwalk/ladder!", onLevel || onLadder)

        // Final millisecond before midnight: final bar has clicked into place for 00:00
        val end = ch.evaluate(WallClockTime(23, 59, 59, 999))
        assertEquals(SevenSegment.activeSlots(listOf(0, 0, 0, 0)), litSlotsOf(end))

        // Exact midnight 00:00:00.000
        val midnight = ch.evaluate(WallClockTime(0, 0, 0, 0))
        assertFalse(midnight.isTransitionActive)
        assertEquals(SevenSegment.activeSlots(listOf(0, 0, 0, 0)), litSlotsOf(midnight))
    }

    @Test
    fun `choreographer is strictly deterministic with zero drift after arbitrary time jumps`() {
        val ch = Choreographer(ClockConfig(ClockGranularity.MINUTE, HourFormat.H24))
        val probe = WallClockTime(18, 49, 56, 320)

        val first = ch.evaluate(probe)
        // Jump wildly around the clock
        ch.evaluate(WallClockTime(3, 12, 10, 0))
        ch.evaluate(WallClockTime(23, 59, 58, 900))
        val second = ch.evaluate(probe)

        assertEquals(first, second)
    }

    @Test
    fun `worker walks smoothly back to break bench after transition finishes`() {
        val ch = Choreographer(ClockConfig(ClockGranularity.MINUTE, HourFormat.H24))
        val anchor = ch.layout.idleAnchor(0)

        // At 12:35:00.500 (right after 12:34 -> 12:35 finished on digit 3), worker should be walking back
        val returning = ch.evaluate(WallClockTime(12, 35, 0, 500))
        val w = returning.workers.single()
        assertTrue(
            "Expected WALK or CLIMB during return walk, got ${w.action}",
            w.action == WorkerAction.WALK || w.action == WorkerAction.CLIMB
        )

        // By 12:35:04.000, worker has arrived back at idle anchor
        val settled = ch.evaluate(WallClockTime(12, 35, 4, 0))
        assertEquals(anchor.x.toFloat(), settled.workers.single().x, 0.01f)
        assertEquals(anchor.y.toFloat(), settled.workers.single().y, 0.01f)
    }

    @Test
    fun `second mode runs two independent workers for HHMM and SS simultaneously`() {
        val cfg = ClockConfig(
            granularity = ClockGranularity.SECOND,
            hourFormat = HourFormat.H24,
            minuteTransitionWindowMs = 8_000L,
            secondTransitionWindowMs = 420L
        )
        val ch = Choreographer(cfg)

        // At 12:34:20.100: both workers idle
        val idle = ch.evaluate(WallClockTime(12, 34, 20, 100))
        assertEquals(2, idle.workers.size)
        assertFalse(idle.isTransitionActive)

        // At 12:34:20.800: only Worker 1 (seconds) is transitioning 20 -> 21
        val secOnly = ch.evaluate(WallClockTime(12, 34, 20, 800))
        assertTrue(secOnly.isTransitionActive)
        assertEquals(WorkerAction.IDLE_COFFEE, secOnly.workers[0].action)
        assertTrue(secOnly.workers[1].action != WorkerAction.IDLE_REST)

        // At 12:34:59.999: both HH:MM (34->35) and SS (59->00) have completed!
        val bothDone = ch.evaluate(WallClockTime(12, 34, 59, 999))
        assertEquals(SevenSegment.activeSlots(listOf(1, 2, 3, 5, 0, 0)), litSlotsOf(bothDone))
    }

    private fun litSlotsOf(scene: SceneState): Set<SlotId> =
        scene.slotStates.filterValues { it == SlotVisualState.LIT }.keys
}
