package com.workerclock.render.ambient

import com.workerclock.core.Choreographer
import com.workerclock.core.ClockConfig
import com.workerclock.core.ClockGranularity
import com.workerclock.core.ReminderType
import com.workerclock.core.WallClockTime
import com.workerclock.render.Palettes
import com.workerclock.render.ParticleSystem
import com.workerclock.render.WorkshopRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReminderEventsTest {

    private val choreographer = Choreographer(ClockConfig(ClockGranularity.MINUTE))

    @Test
    fun waterReminderSpawnsImmediatelyEmitsDropletsAndClearsWhenDismissed() {
        val fx = ParticleSystem()
        val director = AmbientDirector.createDefault(DeterministicRng(11))
        val idleScene = choreographer.evaluate(WallClockTime(10, 30, 15, 0))

        director.update(idleScene, 0.05f, fx, activeReminder = ReminderType.WATER)
        assertTrue(director.hasWorkerOverride(0))
        assertTrue(director.activeEvents.any { it.id == WorkerWaterReminderEvent.ID })

        // Step until droplet particles emit
        var sawParticles = false
        repeat(20) {
            director.update(idleScene, 0.05f, fx, activeReminder = ReminderType.WATER)
            if (fx.particleCount > 0) sawParticles = true
        }
        assertTrue("Expected water reminder to emit droplet particles", sawParticles)

        // Dismiss -> event exits cleanly
        director.update(idleScene, 0.05f, fx, activeReminder = null)
        assertFalse(director.hasWorkerOverride(0))
        assertTrue(director.activeEvents.none { it.id == WorkerWaterReminderEvent.ID })
    }

    @Test
    fun moveReminderRunsLapsBetweenTableAndPileYieldsToShiftAndResumes() {
        val fx = ParticleSystem()
        val director = AmbientDirector.createDefault(DeterministicRng(17))
        val idleScene = choreographer.evaluate(WallClockTime(10, 30, 15, 0))
        val anchorX = idleScene.layout.idleAnchor(0).x.toFloat()
        val pileX = idleScene.layout.rackAccessPoint(0).x.toFloat()

        director.update(idleScene, 0.05f, fx, activeReminder = ReminderType.MOVE)
        val moveEv = director.activeEvents.firstOrNull { it.id == WorkerMoveReminderEvent.ID } as? WorkerMoveReminderEvent
        assertTrue("Expected WorkerMoveReminderEvent to spawn", moveEv != null)

        // Run ~6s so Worker 0 walks from worktable (58) to pile (160) and returns emitting dust
        val renderer = WorkshopRenderer(ambient = director, particles = fx)
        var maxDistFromAnchor = 0f
        var sawDust = false
        val workerColor = Palettes.WORKSHOP_DAY.colorAt(Palettes.WORKER_HELMET)

        repeat(120) {
            renderer.render(idleScene, Palettes.WORKSHOP_DAY, 0.05f, activeReminder = ReminderType.MOVE)
            // Measure rightmost helmet pixel on ground floor row band to confirm lap movement
            val yStart = idleScene.layout.groundY - 18
            val yEnd = idleScene.layout.groundY - 10
            var rightmost = -1
            for (y in yStart until yEnd) {
                for (x in 0 until renderer.buffer.width) {
                    if (renderer.buffer.getPixel(x, y) == workerColor && x > rightmost) {
                        rightmost = x
                    }
                }
            }
            if (rightmost >= 0) {
                val dist = abs(rightmost - anchorX)
                if (dist > maxDistFromAnchor) maxDistFromAnchor = dist
            }
            if (fx.particleCount > 0) sawDust = true
        }

        assertTrue(
            "Expected worker to travel well toward pile ($pileX), max dist=$maxDistFromAnchor",
            maxDistFromAnchor > 50f
        )
        assertTrue("Expected footstep dust during laps", sawDust)

        // Shift imminent -> preempts cleanly and releases Worker 0
        val shiftSoon = choreographer.evaluate(WallClockTime(10, 30, 49, 500))
        director.update(shiftSoon, 0.05f, fx, activeReminder = ReminderType.MOVE)
        assertEquals(LifecyclePhase.INTERRUPT, moveEv!!.phase)
        repeat(30) {
            director.update(shiftSoon, 0.05f, fx, activeReminder = ReminderType.MOVE)
        }
        assertEquals(LifecyclePhase.FINISHED, moveEv.phase)
        assertFalse(director.hasWorkerOverride(0))

        // After rollover returns to idle -> reminder resumes automatically
        val nextMinuteIdle = choreographer.evaluate(WallClockTime(10, 31, 15, 0))
        director.update(nextMinuteIdle, 0.05f, fx, activeReminder = ReminderType.MOVE)
        assertTrue(director.activeEvents.any { it.id == WorkerMoveReminderEvent.ID })
    }

    @Test
    fun rendererDrawsActiveBeaconColorsAcrossAllPalettes() {
        val scene = choreographer.evaluate(WallClockTime(10, 30, 20, 0))
        val sampleX = WorkshopRenderer.LEFT_BEACON_X
        val sampleY = 8

        for (palette in Palettes.ALL) {
            val idleRenderer = WorkshopRenderer()
            idleRenderer.render(scene, palette, 0.05f, activeReminder = null)
            val idleColor = idleRenderer.buffer.getPixel(sampleX, sampleY)

            val waterRenderer = WorkshopRenderer()
            waterRenderer.render(scene, palette, 0.25f, activeReminder = ReminderType.WATER)
            val waterColor = waterRenderer.buffer.getPixel(sampleX, sampleY)

            val moveRenderer = WorkshopRenderer()
            moveRenderer.render(scene, palette, 0.25f, activeReminder = ReminderType.MOVE)
            val moveColor = moveRenderer.buffer.getPixel(sampleX, sampleY)

            assertNotEquals("Water beacon should differ from idle in ${palette.id}", idleColor, waterColor)
            assertNotEquals("Move beacon should differ from idle in ${palette.id}", idleColor, moveColor)
        }
    }
}
