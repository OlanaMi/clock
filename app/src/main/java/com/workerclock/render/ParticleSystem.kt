package com.workerclock.render

import com.workerclock.core.SceneState
import com.workerclock.core.SlotId
import com.workerclock.core.SlotVisualState
import com.workerclock.core.WorkerAction
import com.workerclock.render.ambient.AmbientFxEmitter
import kotlin.math.roundToInt

/**
 * Presentation-layer stateful FX system (Hybrid Option 3 — Animation Layer).
 *
 * Reacts purely to state edges observed in [SceneState] (e.g., EMPTY -> LIT bar snap,
 * LIT -> EMPTY pickup dust, IDLE_COFFEE steam) and serves as the [AmbientFxEmitter]
 * for pluggable ambient animations (wrench sparks, startled bird feathers, dust).
 */
class ParticleSystem : AmbientFxEmitter {
    data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var gravity: Float,
        var life: Float,
        var maxLife: Float,
        val colorIndex: Int
    )

    private val activeParticles = mutableListOf<Particle>()
    private var previousSlotStates: Map<SlotId, SlotVisualState>? = null
    private var steamCooldown = 0f
    private var rngState: Int = 0x51A7C0DE

    val particleCount: Int get() = activeParticles.size

    fun reset() {
        activeParticles.clear()
        previousSlotStates = null
        steamCooldown = 0f
    }

    override fun emitSpark(x: Float, y: Float, count: Int) {
        for (i in 0 until count) {
            val life = nextFloat(0.22f, 0.48f)
            activeParticles.add(
                Particle(
                    x = x + nextFloat(-4f, 4f),
                    y = y + nextFloat(-2f, 2f),
                    vx = nextFloat(-36f, 36f),
                    vy = nextFloat(-48f, -8f),
                    gravity = 115f,
                    life = life,
                    maxLife = life,
                    colorIndex = if (i % 2 == 0) Palettes.SPARK_BRIGHT else Palettes.BAR_HIGHLIGHT
                )
            )
        }
    }

    override fun emitSteam(x: Float, y: Float) {
        val life = 0.85f
        activeParticles.add(
            Particle(
                x = x + nextFloat(-1f, 1f),
                y = y,
                vx = nextFloat(-2.5f, 2.5f),
                vy = -8f,
                gravity = -2f,
                life = life,
                maxLife = life,
                colorIndex = Palettes.STEEL_LIGHT
            )
        )
    }

    override fun emitFeather(x: Float, y: Float, count: Int) {
        for (i in 0 until count) {
            val life = nextFloat(0.55f, 0.95f)
            activeParticles.add(
                Particle(
                    x = x + nextFloat(-3f, 3f),
                    y = y + nextFloat(-2f, 2f),
                    vx = nextFloat(-14f, 14f),
                    vy = nextFloat(-18f, -4f),
                    gravity = 18f,
                    life = life,
                    maxLife = life,
                    colorIndex = if (i % 2 == 0) Palettes.SPARK_BRIGHT else Palettes.STEEL_LIGHT
                )
            )
        }
    }

    override fun emitDust(x: Float, y: Float, count: Int) {
        for (i in 0 until count) {
            val life = nextFloat(0.20f, 0.38f)
            activeParticles.add(
                Particle(
                    x = x + nextFloat(-3f, 3f),
                    y = y + nextFloat(-2f, 2f),
                    vx = nextFloat(-16f, 16f),
                    vy = nextFloat(-18f, -4f),
                    gravity = 30f,
                    life = life,
                    maxLife = life,
                    colorIndex = Palettes.STEEL_LIGHT
                )
            )
        }
    }

    override fun emitDroplet(x: Float, y: Float, count: Int) {
        for (i in 0 until count) {
            val life = nextFloat(0.40f, 0.65f)
            activeParticles.add(
                Particle(
                    x = x + nextFloat(-2f, 2f),
                    y = y + nextFloat(-1f, 1f),
                    vx = nextFloat(-10f, 10f),
                    vy = nextFloat(-22f, -10f),
                    gravity = 55f,
                    life = life,
                    maxLife = life,
                    colorIndex = if (i % 2 == 0) Palettes.ACCENT_WATER_HI else Palettes.ACCENT_WATER
                )
            )
        }
    }

    fun update(scene: SceneState, dtSeconds: Float, suppressDefaultCoffeeSteam: Boolean = false) {
        val dt = dtSeconds.coerceIn(0f, 0.25f)

        // 1. Detect bar mount / unmount state edges to trigger sparks or dust puffs
        val prev = previousSlotStates
        if (prev != null && prev.size == scene.slotStates.size) {
            for ((slotId, nowState) in scene.slotStates) {
                val oldState = prev[slotId]
                if (oldState != null && oldState != nowState) {
                    val rect = scene.layout.slotGeometry(slotId).barRect
                    if (nowState == SlotVisualState.LIT) {
                        emitSpark(rect.centerX.toFloat(), rect.centerY.toFloat(), count = 7)
                    } else {
                        emitDust(rect.centerX.toFloat(), rect.centerY.toFloat(), count = 4)
                    }
                }
            }
        }
        previousSlotStates = LinkedHashMap(scene.slotStates)

        // 2. Fallback coffee steam when Choreographer drives IDLE_COFFEE directly
        steamCooldown -= dt
        if (!suppressDefaultCoffeeSteam && steamCooldown <= 0f) {
            for (w in scene.workers) {
                if (w.action == WorkerAction.IDLE_COFFEE) {
                    emitSteam(w.x + 6f, w.y - 12f)
                    steamCooldown = 0.45f
                }
            }
        }

        // 3. Step existing particles
        val iter = activeParticles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.life -= dt
            if (p.life <= 0f) {
                iter.remove()
            } else {
                p.vy += p.gravity * dt
                p.x += p.vx * dt
                p.y += p.vy * dt
            }
        }
    }

    fun render(buffer: PixelBuffer, palette: Palette) {
        for (p in activeParticles) {
            val px = p.x.roundToInt()
            val py = p.y.roundToInt()
            val idx = if (p.life / p.maxLife < 0.35f && p.colorIndex == Palettes.SPARK_BRIGHT) {
                Palettes.BAR_CORE
            } else {
                p.colorIndex
            }
            buffer.setPixel(px, py, palette.colorAt(idx))
        }
    }

    private fun nextFloat(min: Float, max: Float): Float {
        // Simple deterministic xorshift32 for reproducible visual polish
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        val norm = ((x ushr 1) and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat()
        return min + norm * (max - min)
    }
}
