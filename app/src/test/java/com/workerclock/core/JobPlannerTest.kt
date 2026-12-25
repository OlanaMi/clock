package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JobPlannerTest {

    private val minuteLayout = WorkshopLayout.createMinuteLayout()
    private val secondLayout = WorkshopLayout.createSecondLayout()

    @Test
    fun `single digit transitions recycle bars via Move jobs to minimize trips`() {
        // 2 -> 3: only moves segment E -> C (1 Move job!)
        val jobs2to3 = JobPlanner.planForDigits(
            listOf(1, 2, 3, 2),
            listOf(1, 2, 3, 3),
            minuteLayout,
            0..3
        )
        assertEquals(1, jobs2to3.size)
        assertEquals(
            SegmentJob.Move(0, SlotId(3, SegmentId.E), SlotId(3, SegmentId.C)),
            jobs2to3.single()
        )

        // 9 -> 0: only moves segment G -> E (1 Move job!)
        val jobs9to0 = JobPlanner.planForDigits(
            listOf(0, 0, 0, 9),
            listOf(0, 0, 0, 0),
            minuteLayout,
            0..3
        )
        assertEquals(1, jobs9to0.size)
        assertEquals(
            SegmentJob.Move(0, SlotId(3, SegmentId.G), SlotId(3, SegmentId.E)),
            jobs9to0.single()
        )

        // 5 -> 6: only adds E (1 Fetch job!)
        val jobs5to6 = JobPlanner.planForDigits(
            listOf(0, 0, 0, 5),
            listOf(0, 0, 0, 6),
            minuteLayout,
            0..3
        )
        assertEquals(1, jobs5to6.size)
        assertTrue(jobs5to6.single() is SegmentJob.Fetch)

        // 8 -> 9: only removes E (1 Discard job!)
        val jobs8to9 = JobPlanner.planForDigits(
            listOf(0, 0, 0, 8),
            listOf(0, 0, 0, 9),
            minuteLayout,
            0..3
        )
        assertEquals(1, jobs8to9.size)
        assertTrue(jobs8to9.single() is SegmentJob.Discard)
    }

    @Test
    fun `all 1440 minute transitions in 24h and 12h produce exact target segments`() {
        for (hourFormat in HourFormat.values()) {
            val cfg = ClockConfig(ClockGranularity.MINUTE, hourFormat)
            for (totalMin in 0 until 24 * 60) {
                val fromTime = WallClockTime(totalMin / 60, totalMin % 60, 0, 0)
                val toTime = fromTime.nextMinute()
                val fromDigits = fromTime.formatDigits(cfg)
                val toDigits = toTime.formatDigits(cfg)

                val jobs = JobPlanner.planForDigits(fromDigits, toDigits, minuteLayout, 0..3)
                val simulated = SevenSegment.activeSlots(fromDigits).toMutableSet()

                for (job in jobs) {
                    when (job) {
                        is SegmentJob.Move -> {
                            assertTrue("Cannot remove missing slot ${job.fromSlot}", simulated.remove(job.fromSlot))
                            assertTrue("Cannot add already-lit slot ${job.toSlot}", simulated.add(job.toSlot))
                        }
                        is SegmentJob.Discard -> {
                            assertTrue("Cannot discard missing slot ${job.fromSlot}", simulated.remove(job.fromSlot))
                        }
                        is SegmentJob.Fetch -> {
                            assertTrue("Cannot fetch into already-lit slot ${job.toSlot}", simulated.add(job.toSlot))
                        }
                    }
                }

                val expected = SevenSegment.activeSlots(toDigits)
                assertEquals(
                    "Mismatch for $hourFormat transition $fromTime -> $toTime",
                    expected,
                    simulated
                )
            }
        }
    }

    @Test
    fun `second mode assigns jobs to separate workers per digit group`() {
        // 12:34:59 -> 12:35:00 changes minute digit 3 AND second digits 4, 5
        val from = listOf<Int?>(1, 2, 3, 4, 5, 9)
        val to = listOf<Int?>(1, 2, 3, 5, 0, 0)

        val hmJobs = JobPlanner.planForDigits(from, to, secondLayout, 0..3)
        val secJobs = JobPlanner.planForDigits(from, to, secondLayout, 4..5)

        assertFalse(hmJobs.isEmpty())
        assertFalse(secJobs.isEmpty())
        assertTrue(hmJobs.all { it.workerId == 0 })
        assertTrue(secJobs.all { it.workerId == 1 })
    }
}
