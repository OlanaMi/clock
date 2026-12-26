package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderScheduleTest {

    @Test
    fun intervalAndWindowCyclingWrapCleanly() {
        var c = ReminderCadence.OFF
        val waterSequence = mutableListOf<Int>()
        repeat(ReminderCadence.INTERVAL_OPTIONS.size) {
            c = c.cycleWater()
            waterSequence.add(c.waterIntervalMin)
        }
        assertEquals(listOf(30, 45, 60, 90, 0), waterSequence)

        val moveSequence = mutableListOf<Int>()
        repeat(ReminderCadence.INTERVAL_OPTIONS.size) {
            c = c.cycleMove()
            moveSequence.add(c.moveIntervalMin)
        }
        assertEquals(listOf(30, 45, 60, 90, 0), moveSequence)

        assertEquals(ActiveWindow.WORK_8_18, c.window)
        c = c.cycleWindow()
        assertEquals(ActiveWindow.DAY_8_21, c.window)
        c = c.cycleWindow()
        assertEquals(ActiveWindow.ALWAYS, c.window)
        c = c.cycleWindow()
        assertEquals(ActiveWindow.WORK_8_18, c.window)
    }

    @Test
    fun phaseOffsetAvoidsCollisionsAcrossCommonPairings() {
        // 60m Water + 60m Move -> Water at :00, Move at :30
        val both60 = ReminderCadence(60, 60, ActiveWindow.WORK_8_18)
        assertEquals(30, both60.movePhaseOffsetMin())
        assertEquals(ReminderType.WATER, both60.dueReminderAt(8 * 60))
        assertEquals(ReminderType.MOVE, both60.dueReminderAt(8 * 60 + 30))
        assertEquals(ReminderType.WATER, both60.dueReminderAt(9 * 60))
        assertEquals(ReminderType.MOVE, both60.dueReminderAt(9 * 60 + 30))

        // 30m Water + 60m Move -> Water at :00/:30, Move at :15
        val w30m60 = ReminderCadence(30, 60, ActiveWindow.WORK_8_18)
        assertEquals(15, w30m60.movePhaseOffsetMin())
        assertEquals(ReminderType.WATER, w30m60.dueReminderAt(8 * 60))
        assertEquals(ReminderType.MOVE, w30m60.dueReminderAt(8 * 60 + 15))
        assertEquals(ReminderType.WATER, w30m60.dueReminderAt(8 * 60 + 30))
        assertNull(w30m60.dueReminderAt(8 * 60 + 45))

        // Move-only -> offset is 0, triggers at window start and every interval
        val moveOnly = ReminderCadence(0, 60, ActiveWindow.WORK_8_18)
        assertEquals(0, moveOnly.movePhaseOffsetMin())
        assertEquals(ReminderType.MOVE, moveOnly.dueReminderAt(8 * 60))
        assertEquals(ReminderType.MOVE, moveOnly.dueReminderAt(9 * 60))
    }

    @Test
    fun windowBoundariesGateTriggers() {
        val c = ReminderCadence(60, 0, ActiveWindow.WORK_8_18)
        assertNull(c.dueReminderAt(7 * 60 + 45))
        assertNull(c.dueReminderAt(7 * 60))
        assertEquals(ReminderType.WATER, c.dueReminderAt(8 * 60))
        assertEquals(ReminderType.WATER, c.dueReminderAt(18 * 60))
        assertNull(c.dueReminderAt(18 * 60 + 15))
        assertNull(c.dueReminderAt(19 * 60))

        val day = c.copy(window = ActiveWindow.DAY_8_21)
        assertEquals(ReminderType.WATER, day.dueReminderAt(21 * 60))
        assertNull(day.dueReminderAt(22 * 60))

        val always = c.copy(window = ActiveWindow.ALWAYS)
        assertEquals(ReminderType.WATER, always.dueReminderAt(0))
        assertEquals(ReminderType.WATER, always.dueReminderAt(23 * 60))
    }

    @Test
    fun serializeParseRoundTripsAndResistsMalformedOrLegacyInput() {
        val original = ReminderCadence(45, 90, ActiveWindow.DAY_8_21)
        val encoded = original.serialize()
        assertEquals("45,90,day_8_21", encoded)
        assertEquals(original, ReminderCadence.parse(encoded))

        assertEquals(ReminderCadence.OFF, ReminderCadence.parse(null))
        assertEquals(ReminderCadence.OFF, ReminderCadence.parse(""))
        assertEquals(ReminderCadence.OFF, ReminderCadence.parse("0:W,10:M")) // legacy slot format
        assertEquals(
            ReminderCadence(0, 60, ActiveWindow.WORK_8_18),
            ReminderCadence.parse("17,60,unknown_window")
        )
        assertEquals(
            ReminderCadence(0, 60, ActiveWindow.WORK_8_18),
            ReminderCadence.parse("120,60,work_8_18")
        )
    }

    @Test
    fun controllerTriggersOncePerMinuteAndDismissBlocksRetrigger() {
        val ctrl = ReminderController(autoExpireMs = 180_000L)
        ctrl.cadence = ReminderCadence(60, 0, ActiveWindow.WORK_8_18)

        assertNull(ctrl.update(WallClockTime(9, 59, 59, 900), 1_000L))
        assertEquals(ReminderType.WATER, ctrl.update(WallClockTime(10, 0, 0, 0), 1_100L))
        assertNull(ctrl.update(WallClockTime(10, 0, 15, 0), 16_100L))

        assertTrue(ctrl.dismiss())
        assertFalse(ctrl.dismiss())
        assertNull(ctrl.activeReminder)
        assertNull(ctrl.update(WallClockTime(10, 0, 45, 0), 46_100L))
        assertNull(ctrl.activeReminder)
    }

    @Test
    fun controllerAutoExpiresAfterThreeMinutesAndDisablingClearsActive() {
        val ctrl = ReminderController(autoExpireMs = ReminderController.DEFAULT_AUTO_EXPIRE_MS)
        ctrl.cadence = ReminderCadence(0, 60, ActiveWindow.WORK_8_18)

        assertEquals(ReminderType.MOVE, ctrl.update(WallClockTime(9, 0, 0, 0), 10_000L))
        assertNotNull(ctrl.activeReminder)

        assertNull(ctrl.update(WallClockTime(9, 2, 59, 900), 189_900L))
        assertNotNull(ctrl.activeReminder)

        assertNull(ctrl.update(WallClockTime(9, 3, 0, 0), 190_000L))
        assertNull(ctrl.activeReminder)

        // Turning off Move while active clears non-preview reminder immediately
        assertEquals(ReminderType.MOVE, ctrl.update(WallClockTime(10, 0, 0, 0), 200_000L))
        ctrl.cadence = ReminderCadence(0, 0, ActiveWindow.WORK_8_18)
        assertNull(ctrl.activeReminder)

        // Preview activates immediately and clears on dismiss
        assertEquals(ReminderType.WATER, ctrl.triggerPreview(ReminderType.WATER, 210_000L))
        assertTrue(ctrl.activeReminder?.isPreview == true)
        assertTrue(ctrl.dismiss())
        assertNull(ctrl.activeReminder)
    }
}
