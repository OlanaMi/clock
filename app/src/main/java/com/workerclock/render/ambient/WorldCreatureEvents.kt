package com.workerclock.render.ambient

import com.workerclock.core.SegmentId
import com.workerclock.core.SlotId
import com.workerclock.core.SlotVisualState
import com.workerclock.core.WorkshopLayout
import com.workerclock.render.Palette
import com.workerclock.render.PixelBuffer
import com.workerclock.render.Sprites
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// =============================================================================
// 1. PERCHING / FLYING WORKSHOP BIRD
// Flies in from off-screen, lands on a currently-lit top bar (Segment A),
// hops/pecks, and startles into flight with feather pixels if disturbed!
// =============================================================================

class PerchingBirdEvent(
    private val targetSlot: SlotId,
    private val perchX: Float,
    private val perchY: Float,
    private val enterFromLeft: Boolean,
    private val activeDurationSec: Float
) : AmbientEvent {

    override val id: String = ID
    override val claimedChannels: Set<AmbientChannel> = setOf(
        AmbientChannel.Airspace,
        AmbientChannel.DigitPerch(targetSlot)
    )
    override var phase: LifecyclePhase = LifecyclePhase.ENTER
        private set

    private val startX: Float = if (enterFromLeft) -12f else (WorkshopLayout.VIRTUAL_WIDTH + 12f)
    private val startY: Float = 8f
    private var x: Float = startX
    private var y: Float = startY
    private var facingRight: Boolean = enterFromLeft
    private var timer: Float = 0f
    private var flapPhase: Float = 0f
    private var hopOffsetY: Float = 0f
    private var emittedStartleFeathers: Boolean = false

    override fun update(ctx: AmbientContext, dt: Float) {
        timer += dt
        flapPhase += dt * 11f

        when (phase) {
            LifecyclePhase.ENTER -> {
                val p = (timer / ENTER_DURATION).coerceIn(0f, 1f)
                x = startX + (perchX - startX) * p
                y = startY + (perchY - startY) * p - sin(p * PI).toFloat() * 9f
                facingRight = perchX >= startX
                if (p >= 1f) {
                    x = perchX
                    y = perchY
                    phase = LifecyclePhase.ACTIVE
                    timer = 0f
                }
            }

            LifecyclePhase.ACTIVE -> {
                // Check for disturbance: bar turned off or a worker approached the perch!
                val barStillLit = ctx.scene.slotStates[targetSlot] == SlotVisualState.LIT
                val workerTooClose = ctx.scene.workers.any { w ->
                    hypot((w.x - x).toDouble(), ((w.y - 10f) - y).toDouble()) < STARTLE_RADIUS
                }
                if (!barStillLit || workerTooClose) {
                    interrupt(InterruptReason.STARTLED)
                    if (!emittedStartleFeathers) {
                        ctx.fx.emitFeather(x, y - 4f, count = 3)
                        emittedStartleFeathers = true
                    }
                    return
                }

                // Occasional cute head-turn and micro-hop while perched
                val beat = timer % 3.2f
                hopOffsetY = if (beat in 1.1f..1.35f) {
                    val hp = (beat - 1.1f) / 0.25f
                    -sin(hp * PI).toFloat() * 3f
                } else {
                    0f
                }
                if (beat > 2.0f) {
                    facingRight = !enterFromLeft
                }

                if (timer >= activeDurationSec) {
                    phase = LifecyclePhase.EXIT
                    timer = 0f
                    hopOffsetY = 0f
                    facingRight = enterFromLeft
                }
            }

            LifecyclePhase.EXIT -> {
                val dir = if (facingRight) 1f else -1f
                x += dir * 56f * dt
                y -= 20f * dt
                if (x < -16f || x > WorkshopLayout.VIRTUAL_WIDTH + 16f || y < -14f) {
                    phase = LifecyclePhase.FINISHED
                }
            }

            LifecyclePhase.INTERRUPT -> {
                if (!emittedStartleFeathers) {
                    ctx.fx.emitFeather(x, y - 4f, count = 3)
                    emittedStartleFeathers = true
                }
                val dir = if (facingRight) 1f else -1f
                x += dir * 78f * dt
                y -= 62f * dt
                if (x < -16f || x > WorkshopLayout.VIRTUAL_WIDTH + 16f || y < -14f) {
                    phase = LifecyclePhase.FINISHED
                }
            }

            LifecyclePhase.FINISHED -> Unit
        }
    }

    override fun interrupt(reason: InterruptReason) {
        if (reason == InterruptReason.HARD_RESET) {
            phase = LifecyclePhase.FINISHED
        } else if (phase == LifecyclePhase.ENTER || phase == LifecyclePhase.ACTIVE) {
            phase = LifecyclePhase.INTERRUPT
            timer = 0f
            hopOffsetY = 0f
            facingRight = x < WorkshopLayout.VIRTUAL_WIDTH / 2f
        }
    }

    override fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer) {
        if (layer != RenderLayer.FOREGROUND || phase == LifecyclePhase.FINISHED) return

        val sprite = when (phase) {
            LifecyclePhase.ENTER, LifecyclePhase.EXIT, LifecyclePhase.INTERRUPT -> {
                if ((floor(flapPhase).toInt() % 2) == 0) Sprites.BIRD_FLY_UP else Sprites.BIRD_FLY_DOWN
            }
            LifecyclePhase.ACTIVE -> {
                val beat = timer % 3.2f
                if (beat in 2.2f..2.65f) Sprites.BIRD_PERCH_PECK else Sprites.BIRD_PERCH_0
            }
            LifecyclePhase.FINISHED -> return
        }

        val drawX = x.roundToInt() - sprite.width / 2
        val drawY = (y + hopOffsetY).roundToInt() - sprite.height
        buffer.drawSprite(sprite, drawX, drawY, palette, flipX = !facingRight)
    }

    companion object {
        const val ID = "perching_bird"
        private const val ENTER_DURATION = 1.25f
        private const val STARTLE_RADIUS = 28.0
    }
}

class PerchingBirdFactory : AmbientEventFactory {
    override val id: String = PerchingBirdEvent.ID
    override val defaultFrequency: AmbientFrequency = DEFAULT_FREQUENCY

    override fun canStart(ctx: AmbientContext): Boolean {
        if (AmbientChannel.Airspace in ctx.claimedChannels) return false
        return candidateTopSlots(ctx).isNotEmpty()
    }

    override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
        val candidates = candidateTopSlots(ctx)
        val slot = candidates[rng.nextInt(candidates.size)]
        val barRect = ctx.scene.layout.slotGeometry(slot).barRect
        val perchX = (barRect.x + 6 + rng.nextInt((barRect.w - 12).coerceAtLeast(1))).toFloat()
        val perchY = barRect.y.toFloat()
        return PerchingBirdEvent(
            targetSlot = slot,
            perchX = perchX,
            perchY = perchY,
            enterFromLeft = rng.chance(0.5f),
            activeDurationSec = rng.nextFloat(7f, 15f)
        )
    }

    private fun candidateTopSlots(ctx: AmbientContext): List<SlotId> {
        return ctx.scene.layout.slots.keys.filter { slot ->
            slot.segment == SegmentId.A &&
                ctx.scene.slotStates[slot] == SlotVisualState.LIT &&
                AmbientChannel.DigitPerch(slot) !in ctx.claimedChannels
        }
    }

    companion object {
        /** Tweakable frequency constant (later surfaced in Settings). */
        val DEFAULT_FREQUENCY = AmbientFrequency(eventsPerMinute = 0.45f, minCooldownSec = 55f)
    }
}

// =============================================================================
// 2. WORKSHOP TABBY CAT
// Wanders in along the ground floor. Sometimes hops up and curls up right on top
// of the warm spare bars in the rack; other times sits or curls beside the rack!
// Gracefully hops down and trots away if the worker needs the rack.
// =============================================================================

enum class CatRestStyle {
    /** Hops up onto the stacked spare bars in the rack and curls up warmly! */
    CURL_ON_SPARE_BARS,

    /** Sits beside the spare rack flicking its tail. */
    SIT_BESIDE_RACK,

    /** Curls up on the ground floor beside the warm rack. */
    CURL_BESIDE_RACK
}

class WorkshopCatEvent(
    val restStyle: CatRestStyle,
    private val rackId: Int,
    private val rackX: Int,
    private val rackY: Int,
    private val rackW: Int,
    private val rackH: Int,
    private val groundY: Float,
    private val enterFromLeft: Boolean,
    private val activeDurationSec: Float,
    initialRackStock: Int
) : AmbientEvent {

    override val id: String = ID
    override val claimedChannels: Set<AmbientChannel> = buildSet {
        add(AmbientChannel.GroundFloor)
        if (restStyle == CatRestStyle.CURL_ON_SPARE_BARS) {
            add(AmbientChannel.RackPerch(rackId))
        }
    }
    override var phase: LifecyclePhase = LifecyclePhase.ENTER
        private set

    private enum class SubStage {
        WALK_TO_SPOT,
        HOP_UP,
        RESTING,
        STRETCH,
        HOP_DOWN,
        WALK_OUT
    }

    private val startX: Float = if (enterFromLeft) -16f else (WorkshopLayout.VIRTUAL_WIDTH + 16f)
    private val exitX: Float = if (enterFromLeft) (WorkshopLayout.VIRTUAL_WIDTH + 18f) else -18f

    // Approach point on the ground right beside the rack
    private val approachX: Float = if (enterFromLeft) (rackX - 10f) else (rackX + rackW + 10f)
    private val rackCenterX: Float = rackX + rackW / 2f

    private var x: Float = startX
    private var y: Float = groundY
    private var hopStartX: Float = approachX
    private var hopStartY: Float = groundY
    private var hopTargetX: Float = rackCenterX
    private var hopTargetY: Float = computeBarStackTopY(initialRackStock)

    private var subStage: SubStage = SubStage.WALK_TO_SPOT
    private var facingRight: Boolean = enterFromLeft
    private var timer: Float = 0f
    private var walkCycle: Float = 0f
    private var initialStock: Int = initialRackStock
    private var hurried: Boolean = false

    val isPerchedOnBars: Boolean
        get() = restStyle == CatRestStyle.CURL_ON_SPARE_BARS &&
            (subStage == SubStage.RESTING || subStage == SubStage.HOP_UP || subStage == SubStage.HOP_DOWN)

    override fun update(ctx: AmbientContext, dt: Float) {
        timer += dt
        val curStock = ctx.scene.rackCounts[rackId] ?: initialStock

        when (phase) {
            LifecyclePhase.ENTER -> updateEnter(dt, curStock)
            LifecyclePhase.ACTIVE -> updateActive(ctx, curStock)
            LifecyclePhase.EXIT -> updateExit(dt)
            LifecyclePhase.INTERRUPT -> updateInterrupt(dt)
            LifecyclePhase.FINISHED -> Unit
        }
    }

    private fun updateEnter(dt: Float, curStock: Int) {
        when (subStage) {
            SubStage.WALK_TO_SPOT -> {
                if (moveHorizontally(approachX, dt, CAT_WALK_SPEED)) {
                    if (restStyle == CatRestStyle.CURL_ON_SPARE_BARS) {
                        hopStartX = x
                        hopStartY = groundY
                        hopTargetX = rackCenterX
                        hopTargetY = computeBarStackTopY(curStock)
                        facingRight = hopTargetX >= hopStartX
                        subStage = SubStage.HOP_UP
                        timer = 0f
                    } else {
                        facingRight = rackCenterX >= x
                        subStage = SubStage.RESTING
                        phase = LifecyclePhase.ACTIVE
                        timer = 0f
                    }
                }
            }
            SubStage.HOP_UP -> {
                val p = (timer / HOP_DURATION).coerceIn(0f, 1f)
                x = hopStartX + (hopTargetX - hopStartX) * p
                y = hopStartY + (hopTargetY - hopStartY) * p - sin(p * PI).toFloat() * 11f
                if (p >= 1f) {
                    x = hopTargetX
                    y = hopTargetY
                    initialStock = curStock
                    subStage = SubStage.RESTING
                    phase = LifecyclePhase.ACTIVE
                    timer = 0f
                }
            }
            else -> Unit
        }
    }

    private fun updateActive(ctx: AmbientContext, curStock: Int) {
        if (restStyle == CatRestStyle.CURL_ON_SPARE_BARS) {
            y = computeBarStackTopY(curStock)
            // If worker approaches the rack or stock changes, cat hops off startled!
            val stockChanged = curStock != initialStock
            val workerNearRack = ctx.scene.workers.any { w ->
                abs(w.x - rackCenterX) < 22f && abs(w.y - groundY) < 14f
            }
            if (stockChanged || workerNearRack) {
                interrupt(InterruptReason.STARTLED)
                ctx.fx.emitDust(x, y, count = 3)
                return
            }
        }

        if (timer >= activeDurationSec) {
            phase = LifecyclePhase.EXIT
            timer = 0f
            if (restStyle == CatRestStyle.CURL_ON_SPARE_BARS) {
                // Hop down off the spare bars before stretching & leaving
                beginHopDown()
            } else {
                subStage = SubStage.STRETCH
            }
        }
    }

    private fun updateExit(dt: Float) {
        when (subStage) {
            SubStage.HOP_DOWN -> {
                val p = (timer / HOP_DURATION).coerceIn(0f, 1f)
                x = hopStartX + (hopTargetX - hopStartX) * p
                y = hopStartY + (hopTargetY - hopStartY) * p - sin(p * PI).toFloat() * 9f
                if (p >= 1f) {
                    x = hopTargetX
                    y = groundY
                    subStage = SubStage.STRETCH
                    timer = 0f
                }
            }
            SubStage.STRETCH -> {
                if (timer >= 0.95f) {
                    subStage = SubStage.WALK_OUT
                    timer = 0f
                }
            }
            SubStage.WALK_OUT -> {
                if (moveHorizontally(exitX, dt, CAT_WALK_SPEED)) {
                    phase = LifecyclePhase.FINISHED
                }
            }
            else -> {
                subStage = SubStage.WALK_OUT
            }
        }
    }

    private fun updateInterrupt(dt: Float) {
        when (subStage) {
            SubStage.HOP_DOWN -> {
                val p = (timer / (HOP_DURATION * 0.7f)).coerceIn(0f, 1f)
                x = hopStartX + (hopTargetX - hopStartX) * p
                y = hopStartY + (hopTargetY - hopStartY) * p - sin(p * PI).toFloat() * 10f
                if (p >= 1f) {
                    x = hopTargetX
                    y = groundY
                    subStage = SubStage.WALK_OUT
                    timer = 0f
                }
            }
            SubStage.WALK_OUT -> {
                if (moveHorizontally(exitX, dt, CAT_TROT_SPEED)) {
                    phase = LifecyclePhase.FINISHED
                }
            }
            else -> {
                subStage = SubStage.WALK_OUT
            }
        }
    }

    override fun interrupt(reason: InterruptReason) {
        if (reason == InterruptReason.HARD_RESET) {
            phase = LifecyclePhase.FINISHED
            return
        }
        if (phase == LifecyclePhase.FINISHED || phase == LifecyclePhase.INTERRUPT) return
        phase = LifecyclePhase.INTERRUPT
        hurried = true
        timer = 0f
        if (y < groundY - 1f) {
            beginHopDown()
        } else {
            subStage = SubStage.WALK_OUT
        }
    }

    override fun render(buffer: PixelBuffer, palette: Palette, layer: RenderLayer) {
        if (phase == LifecyclePhase.FINISHED) return
        // When perched on top of the spare bars, draw in FOREGROUND so the cat sits crisply on top;
        // when on the ground floor, draw in ON_FLOOR.
        val expectedLayer = if (isPerchedOnBars) RenderLayer.FOREGROUND else RenderLayer.ON_FLOOR
        if (layer != expectedLayer) return

        val sprite = when (subStage) {
            SubStage.WALK_TO_SPOT, SubStage.WALK_OUT -> {
                if ((floor(walkCycle).toInt() % 2) == 0) Sprites.CAT_WALK_0 else Sprites.CAT_WALK_1
            }
            SubStage.HOP_UP, SubStage.HOP_DOWN -> Sprites.CAT_JUMP
            SubStage.STRETCH -> Sprites.CAT_STRETCH
            SubStage.RESTING -> when (restStyle) {
                CatRestStyle.CURL_ON_SPARE_BARS, CatRestStyle.CURL_BESIDE_RACK -> {
                    if ((floor(timer / 1.3f).toInt() % 2) == 0) Sprites.CAT_CURL_0 else Sprites.CAT_CURL_1
                }
                CatRestStyle.SIT_BESIDE_RACK -> {
                    if ((floor(timer / 0.75f).toInt() % 2) == 0) Sprites.CAT_SIT_0 else Sprites.CAT_SIT_1
                }
            }
        }

        val drawX = x.roundToInt() - sprite.width / 2
        // CAT_CURL / CAT_SIT have 1px bottom padding row; offset slightly so paws rest cleanly on surface
        val yPad = if (sprite === Sprites.CAT_CURL_0 || sprite === Sprites.CAT_CURL_1 || sprite === Sprites.CAT_SIT_0 || sprite === Sprites.CAT_SIT_1) 1 else 0
        val drawY = y.roundToInt() - sprite.height + yPad
        buffer.drawSprite(sprite, drawX, drawY, palette, flipX = !facingRight)
    }

    private fun beginHopDown() {
        hopStartX = x
        hopStartY = y
        val landingX = if (exitX > x) (rackX + rackW + 10f) else (rackX - 10f)
        hopTargetX = landingX
        hopTargetY = groundY
        facingRight = hopTargetX >= hopStartX
        subStage = SubStage.HOP_DOWN
        timer = 0f
    }

    private fun computeBarStackTopY(stock: Int): Float {
        // Matches WorkshopRenderer's spare bar stacking formula: barY = r.y + r.h - 6 - i * 3
        val clamped = stock.coerceIn(0, 6)
        if (clamped == 0) return (rackY + rackH - 3).toFloat()
        val topBarY = (rackY + rackH - 6 - (clamped - 1) * 3).coerceAtLeast(rackY + 5)
        return topBarY.toFloat()
    }

    private fun moveHorizontally(targetX: Float, dt: Float, speed: Float): Boolean {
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
        walkCycle += step / 5.0f
        return false
    }

    companion object {
        const val ID = "workshop_cat"
        private const val CAT_WALK_SPEED = 20f
        private const val CAT_TROT_SPEED = 46f
        private const val HOP_DURATION = 0.48f
    }
}

class WorkshopCatFactory : AmbientEventFactory {
    override val id: String = WorkshopCatEvent.ID
    override val defaultFrequency: AmbientFrequency = DEFAULT_FREQUENCY

    override fun canStart(ctx: AmbientContext): Boolean {
        if (AmbientChannel.GroundFloor in ctx.claimedChannels) return false
        return ctx.scene.layout.racks.isNotEmpty()
    }

    override fun create(ctx: AmbientContext, rng: DeterministicRng): AmbientEvent {
        val racks = ctx.scene.layout.racks
        val rack = racks[rng.nextInt(racks.size)]
        val rackFree = AmbientChannel.RackPerch(rack.rackId) !in ctx.claimedChannels

        val style = when {
            rackFree && rng.chance(ON_SPARE_BARS_CHANCE) -> CatRestStyle.CURL_ON_SPARE_BARS
            rng.chance(0.5f) -> CatRestStyle.CURL_BESIDE_RACK
            else -> CatRestStyle.SIT_BESIDE_RACK
        }

        val stock = ctx.scene.rackCounts[rack.rackId] ?: 4
        return WorkshopCatEvent(
            restStyle = style,
            rackId = rack.rackId,
            rackX = rack.rect.x,
            rackY = rack.rect.y,
            rackW = rack.rect.w,
            rackH = rack.rect.h,
            groundY = ctx.scene.layout.groundY.toFloat(),
            enterFromLeft = rng.chance(0.5f),
            activeDurationSec = rng.nextFloat(11f, 20f),
            initialRackStock = stock
        )
    }

    companion object {
        /** Tweakable frequency constant (later surfaced in Settings). */
        val DEFAULT_FREQUENCY = AmbientFrequency(eventsPerMinute = 0.35f, minCooldownSec = 70f)

        /** Probability the cat chooses to hop up and curl on top of the warm spare bars. */
        const val ON_SPARE_BARS_CHANCE = 0.55f
    }
}
