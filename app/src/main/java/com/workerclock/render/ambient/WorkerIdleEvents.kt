package com.workerclock.render.ambient

import com.workerclock.render.Palette
import com.workerclock.render.PixelBuffer
import com.workerclock.render.Sprites
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Shared base helper for WORKER_0 idle skits that walk from the idle anchor to a local prop,
 * perform an idle routine, and cleanly return on EXIT or SHIFT_STARTING interrupt.
 */
abstract class BaseWorkerSkit(
    override val id: String,
    protected val anchorX: Float,
    protected val groundY: Float,
    protected val propX: Float,
    protected val activeDurationSec: Float
) : AmbientEvent {
    override val claimedChannels: Set<AmbientChannel> = setOf(AmbientChannel.Worker(0))
    override var phase: LifecyclePhase = LifecyclePhase.ENTER
        protected set

    protected var x: Float = anchorX
    protected var facingRight: Boolean = propX >= anchorX
    protected var timer: Float = 0f
    protected var walkCycle: Float = 0f

    override fun update(ctx: AmbientContext, dt: Float) {
        timer += dt
        when (phase) {
            LifecyclePhase.ENTER -> {
                if (moveToward(propX, dt, WALK_SPEED)) {
                    phase = LifecyclePhase.ACTIVE
                    timer = 0f
                    onEnteredActive(ctx)
                }
            }
            LifecyclePhase.ACTIVE -> {
                onUpdateActive(ctx, dt)
                if (timer >= activeDurationSec) {
                    phase = LifecyclePhase.EXIT
                    timer = 0f
                }
            }
            LifecyclePhase.EXIT -> {
                if (moveToward(anchorX, dt, WALK_SPEED)) {
                    phase = LifecyclePhase.FINISHED
                }
            }
            LifecyclePhase.INTERRUPT -> {
                // Brisk return to anchor so Choreographer takes over seamlessly
                if (moveToward(anchorX, dt, HURRY_SPEED) || timer >= 0.45f) {
                    x = anchorX
                    phase = LifecyclePhase.FINISHED
                }
            }
            LifecyclePhase.FINISHED -> Unit
        }
    }

    override fun interrupt(reason: InterruptReason) {
        if (reason == InterruptReason.HARD_RESET) {
            phase = LifecyclePhase.FINISHED
        } else if (phase != LifecyclePhase.FINISHED && phase != LifecyclePhase.INTERRUPT) {
            phase = LifecyclePhase.INTERRUPT
            timer = 0f
        }
    }

    override fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer) {
        if (layer != RenderLayer.WORKER_OVERRIDE || phase == LifecyclePhase.FINISHED) return
        when (phase) {
            LifecyclePhase.ENTER, LifecyclePhase.EXIT, LifecyclePhase.INTERRUPT -> {
                val frame = Sprites.WORKER_WALK_FRAMES[floor(walkCycle).toInt() % Sprites.WORKER_WALK_FRAMES.size]
                buffer.drawSprite(
                    frame,
                    x.roundToInt() - frame.width / 2,
                    groundY.roundToInt() - frame.height,
                    palette,
                    flipX = !facingRight
                )
            }
            LifecyclePhase.ACTIVE -> renderActive(buffer, palette)
            LifecyclePhase.FINISHED -> Unit
        }
    }

    protected open fun onEnteredActive(ctx: AmbientContext) = Unit
    protected open fun onUpdateActive(ctx: AmbientContext, dt: Float) = Unit
    protected abstract fun renderActive(buffer: PixelBuffer, palette: Palette)

    private fun moveToward(targetX: Float, dt: Float, speed: Float): Boolean {
        val diff = targetX - x
        if (abs(diff) <= 0.75f) {
            x = targetX
            return true
        }
        facingRight = diff > 0f
        val step = speed * dt
        if (abs(diff) <= step) {
            x = targetX
            return true
        }
        x += if (diff > 0f) step else -step
        walkCycle += step / 4.5f
        return false
    }

    companion object {
        private const val WALK_SPEED = 24f
        private const val HURRY_SPEED = 56f
    }
}

// =============================================================================
// 1. Coffee Break Skit (sips warm mug + rising steam)
// =============================================================================

class WorkerCoffeeEvent(
    anchorX: Float,
    groundY: Float,
    durationSec: Float
) : BaseWorkerSkit(ID, anchorX, groundY, anchorX, durationSec) {

    private var steamCd = 0.25f

    override fun onUpdateActive(ctx: AmbientContext, dt: Float) {
        steamCd -= dt
        if (steamCd <= 0f) {
            ctx.fx.emitSteam(x + 6f, groundY - 12f)
            steamCd = 0.55f
        }
    }

    override fun renderActive(buffer: PixelBuffer, palette: Palette) {
        val sprite = if ((floor(timer / 1.4f).toInt() % 2) == 0) {
            Sprites.WORKER_COFFEE_0
        } else {
            Sprites.WORKER_COFFEE_1
        }
        buffer.drawSprite(
            sprite,
            x.roundToInt() - sprite.width / 2,
            groundY.roundToInt() - sprite.height,
            palette,
            flipX = false
        )
    }

    companion object {
        const val ID = "worker_coffee"
    }
}

class WorkerCoffeeFactory : AmbientEventFactory {
    override val id = WorkerCoffeeEvent.ID
    override val defaultFrequency = DEFAULT_FREQUENCY

    override fun canStart(ctx: AmbientContext): Boolean =
        ctx.isWorker0IdleAtAnchor &&
            ctx.secondsUntilWorker0Shift >= 6.5f &&
            AmbientChannel.Worker(0) !in ctx.claimedChannels

    override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
        val anchor = ctx.scene.layout.idleAnchor(0)
        val maxDur = (ctx.secondsUntilWorker0Shift - 3.5f).coerceIn(4f, 11f)
        return WorkerCoffeeEvent(
            anchorX = anchor.x.toFloat(),
            groundY = anchor.y.toFloat(),
            durationSec = rng.nextFloat(4f, maxDur)
        )
    }

    companion object {
        /** Tweakable frequency constant (later surfaced in Settings). */
        val DEFAULT_FREQUENCY = AmbientFrequency(eventsPerMinute = 1.2f, minCooldownSec = 25f)
    }
}

// =============================================================================
// 2. Bench Sit Skit (walks onto wooden break bench and swings boots gently)
// =============================================================================

class WorkerBenchSitEvent(
    anchorX: Float,
    groundY: Float,
    benchSeatX: Float,
    durationSec: Float
) : BaseWorkerSkit(ID, anchorX, groundY, benchSeatX, durationSec) {

    override fun renderActive(buffer: PixelBuffer, palette: Palette) {
        val sprite = if ((floor(timer / 0.85f).toInt() % 2) == 0) {
            Sprites.WORKER_SIT_0
        } else {
            Sprites.WORKER_SIT_1
        }
        // Seated slightly elevated so hips rest cleanly on the bench top (groundY - 7)
        buffer.drawSprite(
            sprite,
            x.roundToInt() - sprite.width / 2,
            groundY.roundToInt() - sprite.height - 2,
            palette,
            flipX = false
        )
    }

    companion object {
        const val ID = "worker_bench_sit"
    }
}

class WorkerBenchSitFactory : AmbientEventFactory {
    override val id = WorkerBenchSitEvent.ID
    override val defaultFrequency = DEFAULT_FREQUENCY

    override fun canStart(ctx: AmbientContext): Boolean =
        ctx.isWorker0IdleAtAnchor &&
            ctx.secondsUntilWorker0Shift >= 8.0f &&
            AmbientChannel.Worker(0) !in ctx.claimedChannels

    override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
        val anchor = ctx.scene.layout.idleAnchor(0)
        val benchX = ctx.scene.layout.breakBenchPos.x - 5f
        val maxDur = (ctx.secondsUntilWorker0Shift - 4.0f).coerceIn(5f, 12f)
        return WorkerBenchSitEvent(
            anchorX = anchor.x.toFloat(),
            groundY = anchor.y.toFloat(),
            benchSeatX = benchX,
            durationSec = rng.nextFloat(5f, maxDur)
        )
    }

    companion object {
        /** Tweakable frequency constant (later surfaced in Settings). */
        val DEFAULT_FREQUENCY = AmbientFrequency(eventsPerMinute = 1.0f, minCooldownSec = 30f)
    }
}

// =============================================================================
// 3. Toolbox Tinker Skit (crouches by toolbox with wrench + tiny repair sparks)
// =============================================================================

class WorkerTinkerEvent(
    anchorX: Float,
    groundY: Float,
    tinkerX: Float,
    private val toolboxX: Float,
    durationSec: Float
) : BaseWorkerSkit(ID, anchorX, groundY, tinkerX, durationSec) {

    private var sparkCd = 0.55f

    override fun onUpdateActive(ctx: AmbientContext, dt: Float) {
        sparkCd -= dt
        if (sparkCd <= 0f) {
            ctx.fx.emitSpark(toolboxX, groundY - 6f, count = 2)
            sparkCd = 1.15f
        }
    }

    override fun renderActive(buffer: PixelBuffer, palette: Palette) {
        val sprite = if ((floor(timer / 0.45f).toInt() % 2) == 0) {
            Sprites.WORKER_TINKER_0
        } else {
            Sprites.WORKER_TINKER_1
        }
        // Face left toward the toolbox
        buffer.drawSprite(
            sprite,
            x.roundToInt() - sprite.width / 2,
            groundY.roundToInt() - sprite.height,
            palette,
            flipX = true
        )
    }

    companion object {
        const val ID = "worker_tinker"
    }
}

class WorkerTinkerFactory : AmbientEventFactory {
    override val id = WorkerTinkerEvent.ID
    override val defaultFrequency = DEFAULT_FREQUENCY

    override fun canStart(ctx: AmbientContext): Boolean =
        ctx.isWorker0IdleAtAnchor &&
            ctx.secondsUntilWorker0Shift >= 8.5f &&
            AmbientChannel.Worker(0) !in ctx.claimedChannels

    override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
        val anchor = ctx.scene.layout.idleAnchor(0)
        val benchX = ctx.scene.layout.breakBenchPos.x.toFloat()
        val maxDur = (ctx.secondsUntilWorker0Shift - 4.5f).coerceIn(4.5f, 9.5f)
        return WorkerTinkerEvent(
            anchorX = anchor.x.toFloat(),
            groundY = anchor.y.toFloat(),
            tinkerX = benchX - 13f,
            toolboxX = benchX - 21f,
            durationSec = rng.nextFloat(4.5f, maxDur)
        )
    }

    companion object {
        /** Tweakable frequency constant (later surfaced in Settings). */
        val DEFAULT_FREQUENCY = AmbientFrequency(eventsPerMinute = 0.8f, minCooldownSec = 35f)
    }
}

// =============================================================================
// 4. Arms-Up Stretch Skit (quick satisfying stretch between shifts)
// =============================================================================

class WorkerStretchEvent(
    anchorX: Float,
    groundY: Float,
    durationSec: Float
) : BaseWorkerSkit(ID, anchorX, groundY, anchorX, durationSec) {

    override fun renderActive(buffer: PixelBuffer, palette: Palette) {
        val sprite = if ((floor(timer / 0.7f).toInt() % 2) == 0) {
            Sprites.WORKER_STRETCH_0
        } else {
            Sprites.WORKER_STRETCH_1
        }
        buffer.drawSprite(
            sprite,
            x.roundToInt() - sprite.width / 2,
            groundY.roundToInt() - sprite.height,
            palette,
            flipX = false
        )
    }

    companion object {
        const val ID = "worker_stretch"
    }
}

class WorkerStretchFactory : AmbientEventFactory {
    override val id = WorkerStretchEvent.ID
    override val defaultFrequency = DEFAULT_FREQUENCY

    override fun canStart(ctx: AmbientContext): Boolean =
        ctx.isWorker0IdleAtAnchor &&
            ctx.secondsUntilWorker0Shift >= 5.5f &&
            AmbientChannel.Worker(0) !in ctx.claimedChannels

    override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
        val anchor = ctx.scene.layout.idleAnchor(0)
        return WorkerStretchEvent(
            anchorX = anchor.x.toFloat(),
            groundY = anchor.y.toFloat(),
            durationSec = rng.nextFloat(2.8f, 4.2f)
        )
    }

    companion object {
        /** Tweakable frequency constant (later surfaced in Settings). */
        val DEFAULT_FREQUENCY = AmbientFrequency(eventsPerMinute = 0.7f, minCooldownSec = 40f)
    }
}
