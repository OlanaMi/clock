package com.workerclock.render.ambient

import com.workerclock.core.Choreographer
import com.workerclock.core.ClockConfig
import com.workerclock.core.ClockGranularity
import com.workerclock.core.Facing
import com.workerclock.core.SegmentId
import com.workerclock.core.SlotId
import com.workerclock.core.SlotVisualState
import com.workerclock.core.WallClockTime
import com.workerclock.core.WorkerAction
import com.workerclock.core.WorkerSnapshot
import com.workerclock.render.Palettes
import com.workerclock.render.ParticleSystem
import com.workerclock.render.PixelBuffer
import com.workerclock.render.WorkshopRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientLifecycleTest {

    private val choreographer = Choreographer(ClockConfig(ClockGranularity.MINUTE))

    @Test
    fun `worker skit transitions cleanly through ENTER ACTIVE EXIT FINISHED and emits FX`() {
        val fx = ParticleSystem()
        val director = AmbientDirector.createDefault(DeterministicRng(42))
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))

        assertTrue(director.forceSpawn(WorkerTinkerEvent.ID, idleScene, fx))
        assertTrue(director.hasWorkerOverride(0))
        val ev = director.activeEvents.single()
        assertEquals(LifecyclePhase.ENTER, ev.phase)

        // Step until ENTER -> ACTIVE -> emits wrench sparks -> EXIT -> FINISHED
        var sawActive = false
        var sawExit = false
        var sawSparks = false
        var steps = 0
        while (ev.phase != LifecyclePhase.FINISHED && steps < 400) {
            director.update(idleScene, 0.05f, fx)
            if (ev.phase == LifecyclePhase.ACTIVE) sawActive = true
            if (ev.phase == LifecyclePhase.EXIT) sawExit = true
            if (fx.particleCount > 0) sawSparks = true
            steps++
        }

        assertTrue("Expected skit to reach ACTIVE", sawActive)
        assertTrue("Expected skit to reach EXIT", sawExit)
        assertTrue("Expected toolbox tinker skit to emit sparks", sawSparks)
        assertEquals(LifecyclePhase.FINISHED, ev.phase)
        assertFalse(director.hasWorkerOverride(0))
    }

    @Test
    fun `worker idle skit is immediately preempted when clock shift approaches`() {
        val fx = ParticleSystem()
        val director = AmbientDirector.createDefault(DeterministicRng(7))
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 25, 0))

        assertTrue(director.forceSpawn(WorkerBenchSitEvent.ID, idleScene, fx))
        val ev = director.activeEvents.single()

        // Walk onto bench & sit
        repeat(30) { director.update(idleScene, 0.05f, fx) }
        assertEquals(LifecyclePhase.ACTIVE, ev.phase)

        // Clock approaches shift (watch-check at :49.500 -> <= SHIFT_PREEMPT_LEAD_SEC)
        val shiftSoonScene = choreographer.evaluate(WallClockTime(12, 34, 49, 500))
        director.update(shiftSoonScene, 0.05f, fx)
        assertEquals(LifecyclePhase.INTERRUPT, ev.phase)

        // Rapidly wraps up and releases WORKER_0 before the shift begins!
        repeat(15) { director.update(shiftSoonScene, 0.05f, fx) }
        assertEquals(LifecyclePhase.FINISHED, ev.phase)
        assertFalse(director.hasWorkerOverride(0))
    }

    @Test
    fun `channel locking prevents colliding skits while allowing bird and cat concurrently`() {
        val fx = ParticleSystem()
        val director = AmbientDirector.createDefault(DeterministicRng(99))
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))

        assertTrue(director.forceSpawn(WorkerCoffeeEvent.ID, idleScene, fx))
        // Second WORKER_0 skit must be rejected because WORKER_0 is claimed
        assertFalse(director.forceSpawn(WorkerStretchEvent.ID, idleScene, fx))

        // Independent channels (Airspace bird + GroundFloor cat) CAN spawn simultaneously!
        assertTrue(director.forceSpawn(PerchingBirdEvent.ID, idleScene, fx))
        assertTrue(director.forceSpawn(WorkshopCatEvent.ID, idleScene, fx))
        assertEquals(3, director.activeEvents.size)

        // Second bird or cat must be rejected while Airspace / GroundFloor are claimed
        assertFalse(director.forceSpawn(PerchingBirdEvent.ID, idleScene, fx))
        assertFalse(director.forceSpawn(WorkshopCatEvent.ID, idleScene, fx))
    }

    @Test
    fun `perching bird startles with feather particles when perched bar turns off`() {
        val fx = ParticleSystem()
        val director = AmbientDirector.createDefault(DeterministicRng(123))
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))

        assertTrue(director.forceSpawn(PerchingBirdEvent.ID, idleScene, fx))
        val bird = director.activeEvents.single() as PerchingBirdEvent
        val perchedSlot = bird.claimedChannels.filterIsInstance<AmbientChannel.DigitPerch>().single().slotId

        // Fly in until perched (ACTIVE)
        repeat(35) { director.update(idleScene, 0.05f, fx) }
        assertEquals(LifecyclePhase.ACTIVE, bird.phase)

        // Unmount the perched bar -> bird must startle immediately and shed feathers!
        val unlitSlots = idleScene.slotStates.toMutableMap().apply {
            this[perchedSlot] = SlotVisualState.EMPTY
        }
        val disturbedScene = idleScene.copy(slotStates = unlitSlots)
        director.update(disturbedScene, 0.05f, fx)

        assertEquals(LifecyclePhase.INTERRUPT, bird.phase)
        assertTrue("Expected startled bird to drop feather pixels", fx.particleCount >= 3)

        // Flies off-screen cleanly to FINISHED
        repeat(120) { director.update(disturbedScene, 0.05f, fx) }
        assertEquals(LifecyclePhase.FINISHED, bird.phase)
    }

    @Test
    fun `workshop cat sometimes curls up on top of spare bars and hops down startled if worker nears rack`() {
        val fx = ParticleSystem()
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))
        val rack = idleScene.layout.racks.first()

        // Verify randomized factory produces BOTH curling on spare bars AND floor resting across seeds
        val factory = WorkshopCatFactory()
        val ctx = AmbientContext(idleScene, 30f, true, emptySet(), fx)
        val styles = (1..30).map { seed ->
            (factory.create(ctx, DeterministicRng(seed * 7919)) as WorkshopCatEvent).restStyle
        }.toSet()
        assertTrue("Cat should sometimes curl on spare bars", CatRestStyle.CURL_ON_SPARE_BARS in styles)
        assertTrue(
            "Cat should sometimes rest beside the rack",
            CatRestStyle.SIT_BESIDE_RACK in styles || CatRestStyle.CURL_BESIDE_RACK in styles
        )

        // Explicitly test the CURL_ON_SPARE_BARS lifecycle + startled hop-off!
        val catOnBars = WorkshopCatEvent(
            restStyle = CatRestStyle.CURL_ON_SPARE_BARS,
            rackId = rack.rackId,
            rackX = rack.rect.x,
            rackY = rack.rect.y,
            rackW = rack.rect.w,
            rackH = rack.rect.h,
            groundY = idleScene.layout.groundY.toFloat(),
            enterFromLeft = true,
            activeDurationSec = 15f,
            initialRackStock = 4
        )
        assertTrue(AmbientChannel.RackPerch(rack.rackId) in catOnBars.claimedChannels)

        // Walk in from left and hop up onto the warm spare bars
        repeat(240) {
            catOnBars.update(ctx, 0.05f)
            if (catOnBars.phase == LifecyclePhase.ACTIVE) return@repeat
        }
        assertEquals(LifecyclePhase.ACTIVE, catOnBars.phase)
        assertTrue("Cat should be perched on top of spare bars", catOnBars.isPerchedOnBars)

        // Worker walks right up to the spare rack -> cat startles, hops down, and trots off!
        val workerAtRack = WorkerSnapshot(
            workerId = 0,
            x = rack.accessPoint.x.toFloat(),
            y = rack.accessPoint.y.toFloat(),
            facing = Facing.RIGHT,
            action = WorkerAction.WALK,
            carryingBar = false,
            animCycle = 1f
        )
        val disturbedScene = idleScene.copy(workers = listOf(workerAtRack))
        val disturbedCtx = ctx.copy(scene = disturbedScene)
        catOnBars.update(disturbedCtx, 0.05f)

        assertEquals(LifecyclePhase.INTERRUPT, catOnBars.phase)
        assertTrue("Expected dust puff when cat jumps off rack", fx.particleCount >= 3)

        // Finishes hopping down and trotting off-screen
        repeat(160) {
            catOnBars.update(disturbedCtx, 0.05f)
            if (catOnBars.phase == LifecyclePhase.FINISHED) return@repeat
        }
        assertEquals(LifecyclePhase.FINISHED, catOnBars.phase)
    }

    @Test
    fun `workshop cat completes full natural lifecycle and renders crisply across layers`() {
        val fx = ParticleSystem()
        val buf = PixelBuffer(320, 180)
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))
        val rack = idleScene.layout.racks.first()
        val ctx = AmbientContext(idleScene, 30f, true, emptySet(), fx)

        val cat = WorkshopCatEvent(
            restStyle = CatRestStyle.CURL_ON_SPARE_BARS,
            rackId = rack.rackId,
            rackX = rack.rect.x,
            rackY = rack.rect.y,
            rackW = rack.rect.w,
            rackH = rack.rect.h,
            groundY = idleScene.layout.groundY.toFloat(),
            enterFromLeft = false,
            activeDurationSec = 1.5f,
            initialRackStock = 4
        )

        var sawExit = false
        var drewCatPixels = false
        repeat(450) {
            cat.update(ctx, 0.05f)
            if (cat.phase == LifecyclePhase.EXIT) sawExit = true
            buf.clear(0)
            cat.render(buf, Palettes.WORKSHOP_DAY, RenderLayer.ON_FLOOR)
            cat.render(buf, Palettes.WORKSHOP_DAY, RenderLayer.FOREGROUND)
            if (buf.pixels.any { it == Palettes.WORKSHOP_DAY.colorAt(Palettes.BAR_EDGE) }) {
                drewCatPixels = true
            }
            if (cat.phase == LifecyclePhase.FINISHED) return@repeat
        }

        assertTrue("Expected cat to go through EXIT phase naturally", sawExit)
        assertTrue("Expected cat sprite pixels to render", drewCatPixels)
        assertEquals(LifecyclePhase.FINISHED, cat.phase)
    }

    @Test
    fun `hardReset and granularity change clear active ambient events immediately`() {
        val renderer = WorkshopRenderer(ambient = AmbientDirector.createDefault(DeterministicRng(5)))
        val minScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))

        assertTrue(renderer.ambient.forceSpawn(PerchingBirdEvent.ID, minScene, renderer.particles))
        assertTrue(renderer.ambient.forceSpawn(WorkshopCatEvent.ID, minScene, renderer.particles))
        assertEquals(2, renderer.ambient.activeEvents.size)

        // Render one frame to confirm end-to-end integration without throwing
        renderer.render(minScene, Palettes.WORKSHOP_DAY, 0.05f)

        // Switch to SECOND granularity -> director must hard-reset active events
        val secChoreographer = Choreographer(ClockConfig(ClockGranularity.SECOND))
        val secScene = secChoreographer.evaluate(WallClockTime(12, 34, 20, 0))
        renderer.render(secScene, Palettes.NIGHT_AMBER, 0.05f)

        assertTrue(renderer.ambient.activeEvents.isEmpty())
    }

    @Test
    fun `ambient frequency triggerProbability is frame rate independent and respects disabled state`() {
        val freq = AmbientFrequency(eventsPerMinute = 3.0f, minCooldownSec = 10f)

        // Probability of NOT triggering over 60 steps of 1/60s must equal 1 - p(1.0s)
        val p1s = freq.triggerProbability(dtSec = 1.0f)
        val pFrame = freq.triggerProbability(dtSec = 1.0f / 60f)
        val combined1s = 1.0 - Math.pow((1.0 - pFrame), 60.0)
        assertEquals(p1s.toDouble(), combined1s, 1e-4)

        // Disabled frequency and 0x global multiplier yield 0 probability
        assertEquals(0f, AmbientFrequency.DISABLED.triggerProbability(1.0f))
        assertEquals(0f, freq.triggerProbability(1.0f, multiplier = 0f))
    }

    @Test
    fun `director respects disabled frequencies, overrides, global multiplier, and minCooldownSec`() {
        val fx = ParticleSystem()
        val idleScene = choreographer.evaluate(WallClockTime(12, 34, 20, 0))

        // Tiny instant-finishing dummy factory to measure exact spawn counts & cooldowns cleanly
        fun instantFactory(id: String, freq: AmbientFrequency, ch: AmbientChannel): Pair<AmbientEventFactory, () -> Int> {
            var count = 0
            val factory = object : AmbientEventFactory {
                override val id = id
                override val defaultFrequency = freq
                override fun canStart(ctx: AmbientContext) = ch !in ctx.claimedChannels
                override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
                    count++
                    return object : AmbientEvent {
                        override val id = id
                        override val claimedChannels = setOf(ch)
                        override var phase = LifecyclePhase.ACTIVE
                        override fun update(ctx: AmbientContext, dt: Float) {
                            phase = LifecyclePhase.FINISHED
                        }
                        override fun interrupt(reason: InterruptReason) {
                            phase = LifecyclePhase.FINISHED
                        }
                        override fun render(buffer: PixelBuffer, palette: com.workerclock.render.Palette, layer: RenderLayer) = Unit
                    }
                }
            }
            return factory to { count }
        }

        val (fastFactory, fastCount) = instantFactory(
            "fast_anim",
            AmbientFrequency(eventsPerMinute = 60f, minCooldownSec = 2.0f),
            AmbientChannel.Airspace
        )
        val (slowFactory, slowCount) = instantFactory(
            "slow_anim",
            AmbientFrequency(eventsPerMinute = 6f, minCooldownSec = 2.0f),
            AmbientChannel.GroundFloor
        )
        val (disabledFactory, disabledCount) = instantFactory(
            "off_anim",
            AmbientFrequency.DISABLED,
            AmbientChannel.Worker(0)
        )

        val director = AmbientDirector(
            factories = listOf(fastFactory, slowFactory, disabledFactory),
            rng = DeterministicRng(2026)
        )

        // Simulate 60 seconds in 0.1s steps
        repeat(600) {
            director.update(idleScene, 0.1f, fx)
        }

        assertEquals("Disabled animation must never spawn", 0, disabledCount())
        assertTrue("Fast animation (${fastCount()}) should spawn more often than slow (${slowCount()})", fastCount() > slowCount())
        // With 2.0s minCooldownSec over 60s, fast_anim can never exceed 30 spawns
        assertTrue("Cooldown must cap max spawns (got ${fastCount()})", fastCount() <= 30)

        // Setting globalFrequencyMultiplier = 0f pauses all spawning cleanly
        val fastBeforePause = fastCount()
        director.globalFrequencyMultiplier = 0f
        repeat(200) { director.update(idleScene, 0.1f, fx) }
        assertEquals(fastBeforePause, fastCount())

        // Runtime override (for future Settings screen) can enable a disabled animation
        director.globalFrequencyMultiplier = 1f
        director.setFrequencyOverride("off_anim", AmbientFrequency(eventsPerMinute = 120f, minCooldownSec = 0.5f))
        assertEquals(120f, director.effectiveFrequency(disabledFactory).eventsPerMinute, 0.001f)
        repeat(100) { director.update(idleScene, 0.1f, fx) }
        assertTrue("Overridden animation should now spawn", disabledCount() > 0)

        // Passing null restores default constant
        director.setFrequencyOverride("off_anim", null)
        assertEquals(AmbientFrequency.DISABLED, director.effectiveFrequency(disabledFactory))
    }
}
