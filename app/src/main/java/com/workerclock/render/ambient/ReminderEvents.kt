package com.workerclock.render.ambient

import com.workerclock.core.ReminderType
import com.workerclock.render.Palette
import com.workerclock.render.PixelBuffer
import com.workerclock.render.Sprites
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Reminder skit for [ReminderType.WATER]: Worker 0 lifts and sips from a glowing
 * water canteen at the break anchor with subtle droplet particles (no overhead icon).
 */
class WorkerWaterReminderEvent(
    private val anchorX: Float,
    private val groundY: Float
) : AmbientEvent {
    override val id: String = ID
    override val claimedChannels: Set<AmbientChannel> = setOf(AmbientChannel.Worker(0))
    override var phase: LifecyclePhase = LifecyclePhase.ACTIVE
        private set

    private var timer: Float = 0f
    private var dropletCd: Float = 0.25f

    override fun update(ctx: AmbientContext, dt: Float) {
        if (phase == LifecyclePhase.FINISHED) return
        if (ctx.activeReminder != ReminderType.WATER) {
            phase = LifecyclePhase.FINISHED
            return
        }
        timer += dt
        dropletCd -= dt
        if (dropletCd <= 0f) {
            ctx.fx.emitDroplet(anchorX + 5f, groundY - 12f, count = 2)
            dropletCd = 0.70f
        }
    }

    override fun interrupt(reason: InterruptReason) {
        phase = LifecyclePhase.FINISHED
    }

    override fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer) {
        if (layer != RenderLayer.WORKER_OVERRIDE || phase == LifecyclePhase.FINISHED) return
        val sprite = if ((floor(timer / 0.75f).toInt() % 2) == 0) {
            Sprites.WORKER_WATER_0
        } else {
            Sprites.WORKER_WATER_1
        }
        buffer.drawSprite(
            sprite,
            anchorX.roundToInt() - sprite.width / 2,
            groundY.roundToInt() - sprite.height,
            palette,
            flipX = false
        )
    }

    companion object {
        const val ID = "reminder_water"
    }
}

/**
 * Reminder skit for [ReminderType.MOVE]: Worker 0 runs brisk continuous laps
 * between the worktable ([anchorX]) and spare bar pile ([pileX]) with a quick
 * arms-up stretch at the table each lap (no overhead icon).
 */
class WorkerMoveReminderEvent(
    private val anchorX: Float,
    private val groundY: Float,
    private val pileX: Float
) : AmbientEvent {
    override val id: String = ID
    override val claimedChannels: Set<AmbientChannel> = setOf(AmbientChannel.Worker(0))
    override var phase: LifecyclePhase = LifecyclePhase.ACTIVE
        private set

    private enum class LapSubState {
        WALK_TO_PILE,
        PAUSE_AT_PILE,
        WALK_TO_TABLE,
        STRETCH_AT_TABLE
    }

    private var subState: LapSubState = LapSubState.WALK_TO_PILE
    private var x: Float = anchorX
    private var facingRight: Boolean = pileX >= anchorX
    private var subTimer: Float = 0f
    private var walkCycle: Float = 0f
    private var interruptTimer: Float = 0f

    override fun update(ctx: AmbientContext, dt: Float) {
        if (phase == LifecyclePhase.FINISHED) return

        when (phase) {
            LifecyclePhase.ACTIVE -> {
                if (ctx.activeReminder != ReminderType.MOVE) {
                    phase = LifecyclePhase.EXIT
                    return
                }
                stepLap(ctx, dt)
            }
            LifecyclePhase.EXIT -> {
                if (moveToward(anchorX, dt, EXIT_SPEED)) {
                    x = anchorX
                    phase = LifecyclePhase.FINISHED
                }
            }
            LifecyclePhase.INTERRUPT -> {
                interruptTimer += dt
                if (moveToward(anchorX, dt, HURRY_SPEED) || interruptTimer >= MAX_INTERRUPT_SEC) {
                    x = anchorX
                    phase = LifecyclePhase.FINISHED
                }
            }
            LifecyclePhase.ENTER -> {
                phase = LifecyclePhase.ACTIVE
            }
            LifecyclePhase.FINISHED -> Unit
        }
    }

    private fun stepLap(ctx: AmbientContext, dt: Float) {
        when (subState) {
            LapSubState.WALK_TO_PILE -> {
                if (moveToward(pileX, dt, LAP_SPEED)) {
                    ctx.fx.emitDust(x, groundY - 1f, count = 3)
                    subState = LapSubState.PAUSE_AT_PILE
                    subTimer = 0f
                }
            }
            LapSubState.PAUSE_AT_PILE -> {
                subTimer += dt
                if (subTimer >= PILE_PAUSE_SEC) {
                    subState = LapSubState.WALK_TO_TABLE
                    subTimer = 0f
                }
            }
            LapSubState.WALK_TO_TABLE -> {
                if (moveToward(anchorX, dt, LAP_SPEED)) {
                    ctx.fx.emitDust(x, groundY - 1f, count = 3)
                    subState = LapSubState.STRETCH_AT_TABLE
                    subTimer = 0f
                }
            }
            LapSubState.STRETCH_AT_TABLE -> {
                subTimer += dt
                if (subTimer >= TABLE_STRETCH_SEC) {
                    subState = LapSubState.WALK_TO_PILE
                    subTimer = 0f
                }
            }
        }
    }

    override fun interrupt(reason: InterruptReason) {
        if (reason == InterruptReason.HARD_RESET) {
            phase = LifecyclePhase.FINISHED
        } else if (phase != LifecyclePhase.FINISHED && phase != LifecyclePhase.INTERRUPT) {
            phase = LifecyclePhase.INTERRUPT
            interruptTimer = 0f
        }
    }

    override fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer) {
        if (layer != RenderLayer.WORKER_OVERRIDE || phase == LifecyclePhase.FINISHED) return

        val sprite = if (phase == LifecyclePhase.ACTIVE && subState == LapSubState.STRETCH_AT_TABLE) {
            if ((floor(subTimer / 0.37f).toInt() % 2) == 0) {
                Sprites.WORKER_STRETCH_0
            } else {
                Sprites.WORKER_STRETCH_1
            }
        } else if (phase == LifecyclePhase.ACTIVE && subState == LapSubState.PAUSE_AT_PILE) {
            Sprites.WORKER_IDLE_0
        } else {
            Sprites.WORKER_WALK_FRAMES[floor(walkCycle).toInt() % Sprites.WORKER_WALK_FRAMES.size]
        }

        val flip = if (phase == LifecyclePhase.ACTIVE && subState == LapSubState.STRETCH_AT_TABLE) {
            false
        } else {
            !facingRight
        }
        buffer.drawSprite(
            sprite,
            x.roundToInt() - sprite.width / 2,
            groundY.roundToInt() - sprite.height,
            palette,
            flipX = flip
        )
    }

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
        walkCycle += step / 4.2f
        return false
    }

    companion object {
        const val ID = "reminder_move"
        const val LAP_SPEED = 46f
        private const val EXIT_SPEED = 42f
        private const val HURRY_SPEED = 95f
        private const val MAX_INTERRUPT_SEC = 1.35f
        private const val PILE_PAUSE_SEC = 0.20f
        private const val TABLE_STRETCH_SEC = 0.75f
    }
}
