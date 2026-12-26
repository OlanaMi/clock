package com.workerclock.render.ambient

import com.workerclock.core.ReminderType
import com.workerclock.core.SceneState
import com.workerclock.core.SlotId
import com.workerclock.render.Palette
import com.workerclock.render.PixelBuffer
import kotlin.math.exp

/**
 * Controls how often an ambient animation occurs, independent of other animations
 * and independent of frame rate.
 *
 * Once [minCooldownSec] has elapsed after the animation finishes, it triggers at an
 * average Poisson rate of [eventsPerMinute] while eligible. Setting [eventsPerMinute]
 * to `0f` cleanly disables automatic spawning (ready for a future Settings screen).
 */
data class AmbientFrequency(
    /** Target average occurrences per minute while eligible and off cooldown (`0f` = disabled). */
    val eventsPerMinute: Float,
    /** Minimum quiet gap in seconds after this animation finishes before it can trigger again. */
    val minCooldownSec: Float
) {
    init {
        require(eventsPerMinute >= 0f) { "eventsPerMinute must be >= 0, got $eventsPerMinute" }
        require(minCooldownSec >= 0f) { "minCooldownSec must be >= 0, got $minCooldownSec" }
    }

    val isEnabled: Boolean get() = eventsPerMinute > 0f

    /**
     * Exact probability of triggering within [dtSec] seconds under rate [eventsPerMinute] * [multiplier].
     * Using `1 - e^(-lambda * dt)` guarantees identical average frequency at 12 FPS, 24 FPS, or 60 FPS.
     */
    fun triggerProbability(dtSec: Float, multiplier: Float = 1f): Float {
        if (!isEnabled || dtSec <= 0f || multiplier <= 0f) return 0f
        val ratePerSec = (eventsPerMinute * multiplier) / 60.0
        return (1.0 - exp(-ratePerSec * dtSec.toDouble())).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        val DISABLED = AmbientFrequency(eventsPerMinute = 0f, minCooldownSec = 0f)
    }
}

/**
 * Explicit 5-phase lifecycle shared by all worker idle skits and world ambient actors.
 */
enum class LifecyclePhase {
    ENTER,
    ACTIVE,
    EXIT,
    INTERRUPT,
    FINISHED
}

enum class InterruptReason {
    /** Worker 0's clock shift is imminent — release WORKER_0 promptly. */
    SHIFT_STARTING,

    /** External disturbance (worker walked too close, perched bar unmounted, rack touched). */
    STARTLED,

    /** Discontinuous jump (Preview 23:59, mode change) — immediately clear without linger. */
    HARD_RESET
}

enum class RenderLayer {
    BEHIND_DIGITS,
    ON_FLOOR,
    WORKER_OVERRIDE,
    FOREGROUND
}

/**
 * Exclusive resource channels claimed by ambient events to prevent awkward collisions
 * while allowing independent background/world events to run concurrently.
 */
sealed class AmbientChannel {
    data class Worker(val workerId: Int) : AmbientChannel()
    object GroundFloor : AmbientChannel()
    object Airspace : AmbientChannel()
    data class DigitPerch(val slotId: SlotId) : AmbientChannel()
    data class RackPerch(val rackId: Int) : AmbientChannel()
}

/**
 * Lightweight FX callback allowing ambient events to emit crisp pixel particles
 * without depending directly on concrete ParticleSystem internals.
 */
interface AmbientFxEmitter {
    fun emitSpark(x: Float, y: Float, count: Int = 3)
    fun emitSteam(x: Float, y: Float)
    fun emitFeather(x: Float, y: Float, count: Int = 3)
    fun emitDust(x: Float, y: Float, count: Int = 3)
    fun emitDroplet(x: Float, y: Float, count: Int = 2) = Unit
}

/**
 * Per-frame read-only context passed into ambient factories and active events.
 */
data class AmbientContext(
    val scene: SceneState,
    /** Seconds remaining until Worker 0's next minute transition window starts (0 if active). */
    val secondsUntilWorker0Shift: Float,
    /** True when Worker 0 is idle at the break anchor (not transitioning, returning, or watch-checking). */
    val isWorker0IdleAtAnchor: Boolean,
    /** Channels currently occupied by active ambient events. */
    val claimedChannels: Set<AmbientChannel>,
    val fx: AmbientFxEmitter,
    /** Currently active scheduled/preview reminder, or null when idle. */
    val activeReminder: ReminderType? = null
)

/**
 * Fast, seedable xorshift32 PRNG so ambient scheduling and animations are 100% testable.
 */
class DeterministicRng(seed: Int = 0x13579BDF) {
    private var state: Int = if (seed == 0) 0x13579BDF else seed

    fun nextInt(): Int {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        state = x
        return x
    }

    fun nextFloat(): Float =
        ((nextInt() ushr 1) and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat()

    fun nextFloat(min: Float, max: Float): Float = min + nextFloat() * (max - min)

    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive" }
        return ((nextInt() ushr 1) and 0x7FFFFFFF) % bound
    }

    fun chance(probability: Float): Boolean = nextFloat() < probability
}

/**
 * Runtime instance of an active worker idle skit or world ambient actor.
 */
interface AmbientEvent {
    val id: String
    val claimedChannels: Set<AmbientChannel>
    val phase: LifecyclePhase

    fun update(ctx: AmbientContext, dt: Float)
    fun interrupt(reason: InterruptReason)
    fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer)
}

/**
 * Pluggable factory registered with [AmbientDirector].
 * Adding a new idle animation or creature requires implementing this interface
 * with its [defaultFrequency] constant and appending it to the director's factory list.
 */
interface AmbientEventFactory {
    val id: String
    val defaultFrequency: AmbientFrequency

    fun canStart(ctx: AmbientContext): Boolean
    fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent
}
