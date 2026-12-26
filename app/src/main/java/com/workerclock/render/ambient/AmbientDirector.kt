package com.workerclock.render.ambient

import com.workerclock.core.ClockGranularity
import com.workerclock.core.ReminderType
import com.workerclock.core.SceneState
import com.workerclock.core.WorkerAction
import com.workerclock.render.Palette
import com.workerclock.render.PixelBuffer
import kotlin.math.abs

/**
 * Presentation-layer director that schedules, updates, preempts, and renders
 * pluggable [AmbientEvent]s without ever affecting clock timekeeping accuracy.
 *
 * Each registered [AmbientEventFactory] is scheduled independently according to its
 * [AmbientFrequency] (or per-id override / [globalFrequencyMultiplier] for a future
 * Settings screen), so adding new animations never distorts the frequency of existing ones.
 */
class AmbientDirector(
    val factories: List<AmbientEventFactory>,
    private val rng: DeterministicRng = DeterministicRng(),
    private val minuteTransitionWindowMs: Long = 9_000L
) {
    private val active = mutableListOf<AmbientEvent>()
    private val cooldowns = mutableMapOf<String, Float>()
    private val frequencyOverrides = mutableMapOf<String, AmbientFrequency>()
    private var lastGranularity: ClockGranularity? = null

    /** Global density multiplier (0f = all ambient off, 0.5f = subtle, 1f = default, 2f = lively). */
    var globalFrequencyMultiplier: Float = 1.0f
        set(value) {
            require(value >= 0f) { "globalFrequencyMultiplier must be >= 0" }
            field = value
        }

    val activeEvents: List<AmbientEvent> get() = active.toList()

    /** Overrides a specific animation's frequency at runtime (pass null to restore its default constant). */
    fun setFrequencyOverride(factoryId: String, frequency: AmbientFrequency?) {
        if (frequency == null) {
            frequencyOverrides.remove(factoryId)
        } else {
            frequencyOverrides[factoryId] = frequency
        }
    }

    fun effectiveFrequency(factory: AmbientEventFactory): AmbientFrequency =
        frequencyOverrides[factory.id] ?: factory.defaultFrequency

    fun remainingCooldownSec(factoryId: String): Float = cooldowns[factoryId] ?: 0f

    fun hasWorkerOverride(workerId: Int): Boolean {
        val ch = AmbientChannel.Worker(workerId)
        return active.any { it.phase != LifecyclePhase.FINISHED && ch in it.claimedChannels }
    }

    fun hardReset() {
        for (ev in active) {
            ev.interrupt(InterruptReason.HARD_RESET)
        }
        active.clear()
        cooldowns.clear()
    }

    fun update(
        scene: SceneState,
        dtSeconds: Float,
        fx: AmbientFxEmitter,
        activeReminder: ReminderType? = null
    ) {
        val dt = dtSeconds.coerceIn(0f, 0.25f)

        if (lastGranularity != null && lastGranularity != scene.layout.granularity) {
            hardReset()
        }
        lastGranularity = scene.layout.granularity

        // Tick per-factory cooldowns
        val cdIter = cooldowns.entries.iterator()
        while (cdIter.hasNext()) {
            val e = cdIter.next()
            val rem = e.value - dt
            if (rem <= 0f) cdIter.remove() else e.setValue(rem)
        }

        val ctx = buildContext(scene, fx, activeReminder)

        // Preempt any non-reminder WORKER_0 idle skit while a reminder is active
        if (activeReminder != null) {
            val w0 = AmbientChannel.Worker(0)
            for (ev in active) {
                if (w0 in ev.claimedChannels &&
                    ev.id != WorkerWaterReminderEvent.ID &&
                    ev.id != WorkerMoveReminderEvent.ID &&
                    (ev.phase == LifecyclePhase.ENTER || ev.phase == LifecyclePhase.ACTIVE)
                ) {
                    ev.interrupt(InterruptReason.SHIFT_STARTING)
                }
            }
        }

        // Preempt any WORKER_0 ambient skit as soon as Worker 0 leaves idle or shift approaches
        if (!ctx.isWorker0IdleAtAnchor || ctx.secondsUntilWorker0Shift <= SHIFT_PREEMPT_LEAD_SEC) {
            val w0 = AmbientChannel.Worker(0)
            for (ev in active) {
                if (w0 in ev.claimedChannels &&
                    (ev.phase == LifecyclePhase.ENTER || ev.phase == LifecyclePhase.ACTIVE)
                ) {
                    ev.interrupt(InterruptReason.SHIFT_STARTING)
                }
            }
        }

        // Update all active events & retire FINISHED ones (recording their minCooldownSec)
        val iter = active.iterator()
        while (iter.hasNext()) {
            val ev = iter.next()
            ev.update(ctx, dt)
            if (ev.phase == LifecyclePhase.FINISHED) {
                val factory = factories.firstOrNull { it.id == ev.id }
                val cd = if (factory != null) effectiveFrequency(factory).minCooldownSec else 0f
                if (cd > 0f) {
                    cooldowns[ev.id] = cd
                }
                iter.remove()
            }
        }

        // Spawn active reminder skit if Worker 0 is free and no clock shift is imminent
        if (activeReminder != null) {
            val postCtx = buildContext(scene, fx, activeReminder)
            val w0 = AmbientChannel.Worker(0)
            if (postCtx.isWorker0IdleAtAnchor &&
                postCtx.secondsUntilWorker0Shift > SHIFT_PREEMPT_LEAD_SEC + 0.8f &&
                w0 !in postCtx.claimedChannels
            ) {
                val anchor = scene.layout.idleAnchor(0)
                val event: AmbientEvent = when (activeReminder) {
                    ReminderType.WATER -> WorkerWaterReminderEvent(
                        anchorX = anchor.x.toFloat(),
                        groundY = anchor.y.toFloat()
                    )
                    ReminderType.MOVE -> WorkerMoveReminderEvent(
                        anchorX = anchor.x.toFloat(),
                        groundY = anchor.y.toFloat(),
                        pileX = scene.layout.rackAccessPoint(0).x.toFloat()
                    )
                }
                active.add(event)
            }
        }

        // Independently roll each eligible factory according to its configured AmbientFrequency
        if (globalFrequencyMultiplier > 0f && dt > 0f) {
            evaluateSpawns(scene, dt, fx, activeReminder)
        }
    }

    /**
     * Spawns a specific registered factory on demand (useful for tests & preview buttons).
     * Bypasses frequency roll & cooldown, but still respects [AmbientEventFactory.canStart]
     * and exclusive channel claims.
     */
    fun forceSpawn(factoryId: String, scene: SceneState, fx: AmbientFxEmitter): Boolean {
        val factory = factories.firstOrNull { it.id == factoryId } ?: return false
        val ctx = buildContext(scene, fx)
        if (!factory.canStart(ctx)) return false
        val candidate = factory.create(ctx, rng)
        if (candidate.claimedChannels.any { it in ctx.claimedChannels }) return false
        active.add(candidate)
        return true
    }

    fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer) {
        for (ev in active) {
            if (ev.phase != LifecyclePhase.FINISHED) {
                ev.render(buffer, palette, layer)
            }
        }
    }

    private fun evaluateSpawns(
        scene: SceneState,
        dt: Float,
        fx: AmbientFxEmitter,
        activeReminder: ReminderType?
    ) {
        val ctx = buildContext(scene, fx, activeReminder)
        val triggered = mutableListOf<AmbientEventFactory>()

        for (factory in factories) {
            if ((cooldowns[factory.id] ?: 0f) > 0f) continue
            val freq = effectiveFrequency(factory)
            if (!freq.isEnabled) continue
            if (activeReminder != null && factory.id.startsWith("worker_")) continue
            if (!factory.canStart(ctx)) continue

            val prob = freq.triggerProbability(dt, globalFrequencyMultiplier)
            if (prob > 0f && rng.chance(prob)) {
                triggered.add(factory)
            }
        }

        if (triggered.isEmpty()) return

        // Randomize tie-break order if multiple factories happen to trigger on the same frame
        if (triggered.size > 1) {
            for (i in triggered.size - 1 downTo 1) {
                val j = rng.nextInt(i + 1)
                val tmp = triggered[i]
                triggered[i] = triggered[j]
                triggered[j] = tmp
            }
        }

        val claimedNow = ctx.claimedChannels.toMutableSet()
        for (factory in triggered) {
            val currentCtx = ctx.copy(claimedChannels = claimedNow)
            if (!factory.canStart(currentCtx)) continue
            val candidate = factory.create(currentCtx, rng)
            if (candidate.claimedChannels.none { it in claimedNow }) {
                active.add(candidate)
                claimedNow.addAll(candidate.claimedChannels)
            }
        }
    }

    private fun buildContext(
        scene: SceneState,
        fx: AmbientFxEmitter,
        activeReminder: ReminderType? = null
    ): AmbientContext {
        val msUntilShift = (scene.time.msRemainingInMinute - minuteTransitionWindowMs).coerceAtLeast(0L)
        val secUntilShift = if (scene.minuteTransitionProgress > 0f) 0f else msUntilShift / 1000f

        val w0 = scene.workers.firstOrNull { it.workerId == 0 }
        val anchor = scene.layout.idleAnchor(0)
        val isIdleAtAnchor = w0 != null &&
            (w0.action == WorkerAction.IDLE_REST || w0.action == WorkerAction.IDLE_COFFEE) &&
            abs(w0.x - anchor.x) < 1.5f &&
            abs(w0.y - anchor.y) < 1.5f

        val claimed = active
            .filter { it.phase != LifecyclePhase.FINISHED }
            .flatMapTo(HashSet()) { it.claimedChannels }

        return AmbientContext(
            scene = scene,
            secondsUntilWorker0Shift = secUntilShift,
            isWorker0IdleAtAnchor = isIdleAtAnchor,
            claimedChannels = claimed,
            fx = fx,
            activeReminder = activeReminder
        )
    }

    companion object {
        /** Interrupt worker idle skits slightly before the watch-check warning. */
        const val SHIFT_PREEMPT_LEAD_SEC = 2.6f

        fun createDefault(rng: DeterministicRng = DeterministicRng()): AmbientDirector {
            return AmbientDirector(
                factories = listOf(
                    WorkerCoffeeFactory(),
                    WorkerBenchSitFactory(),
                    WorkerTinkerFactory(),
                    WorkerStretchFactory(),
                    PerchingBirdFactory(),
                    WorkshopCatFactory()
                ),
                rng = rng
            )
        }
    }
}
