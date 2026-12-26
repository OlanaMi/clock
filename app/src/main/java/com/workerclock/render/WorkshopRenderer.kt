package com.workerclock.render

import com.workerclock.core.BarOrientation
import com.workerclock.core.Facing
import com.workerclock.core.PixelRect
import com.workerclock.core.ReminderType
import com.workerclock.core.SceneState
import com.workerclock.core.SlotVisualState
import com.workerclock.core.WorkerAction
import com.workerclock.core.WorkerSnapshot
import com.workerclock.core.WorkshopLayout
import com.workerclock.render.ambient.AmbientDirector
import com.workerclock.render.ambient.RenderLayer
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Crisp 320x180 pixel-art renderer.
 *
 * Strictly decoupled from timekeeping logic: consumes an immutable [SceneState]
 * and renders everything onto an integer [PixelBuffer] using the active [Palette],
 * layering pluggable [AmbientDirector] worker skits and world creatures at their
 * declared depths.
 */
class WorkshopRenderer(
    val buffer: PixelBuffer = PixelBuffer(WorkshopLayout.VIRTUAL_WIDTH, WorkshopLayout.VIRTUAL_HEIGHT),
    val particles: ParticleSystem = ParticleSystem(),
    val ambient: AmbientDirector = AmbientDirector.createDefault()
) {
    private var beaconPhaseSec: Float = 0f

    fun resetPresentationState() {
        particles.reset()
        ambient.hardReset()
        beaconPhaseSec = 0f
    }

    /** Short celebratory spark burst from the two overhead beacons when a reminder is dismissed. */
    fun emitReminderDismissFx() {
        particles.emitSpark(LEFT_BEACON_X.toFloat(), 10f, count = 8)
        particles.emitSpark(RIGHT_BEACON_X.toFloat(), 10f, count = 8)
    }

    fun render(
        scene: SceneState,
        palette: Palette,
        dtSeconds: Float,
        activeReminder: ReminderType? = null
    ) {
        val dt = dtSeconds.coerceIn(0f, 0.25f)
        if (activeReminder != null) {
            beaconPhaseSec += dt
        } else {
            beaconPhaseSec = 0f
        }

        ambient.update(scene, dtSeconds, particles, activeReminder)
        particles.update(
            scene,
            dtSeconds,
            suppressDefaultCoffeeSteam = ambient.hasWorkerOverride(0)
        )

        drawBackground(palette, scene.layout)
        drawCatwalksAndLadders(palette, scene.layout)
        drawReminderBeacons(palette, activeReminder)
        ambient.render(buffer, palette, RenderLayer.BEHIND_DIGITS)
        drawGroundProps(palette, scene)
        drawDigitsAndColons(palette, scene)
        ambient.render(buffer, palette, RenderLayer.ON_FLOOR)
        drawWorkers(palette, scene)
        ambient.render(buffer, palette, RenderLayer.WORKER_OVERRIDE)
        ambient.render(buffer, palette, RenderLayer.FOREGROUND)
        particles.render(buffer, palette)
    }

    private fun drawReminderBeacons(palette: Palette, activeReminder: ReminderType?) {
        val altA = if (activeReminder != null) 0.5f + 0.5f * sin(beaconPhaseSec * 5.2f) else 0f
        val altB = if (activeReminder != null) 0.5f + 0.5f * sin(beaconPhaseSec * 5.2f + PI.toFloat()) else 0f
        drawSingleBeacon(LEFT_BEACON_X, palette, activeReminder, altA)
        drawSingleBeacon(RIGHT_BEACON_X, palette, activeReminder, altB)
    }

    private fun drawSingleBeacon(
        cx: Int,
        palette: Palette,
        activeReminder: ReminderType?,
        brightness: Float
    ) {
        val dark = palette.colorAt(Palettes.STEEL_DARK)
        val mid = palette.colorAt(Palettes.STEEL_MID)
        val outline = palette.colorAt(Palettes.WORKER_OUTLINE)
        val wallBg = palette.colorAt(Palettes.BG_WALL)

        // Mounting bracket under the top girder
        buffer.fillRect(cx - 4, 5, 8, 2, mid)
        buffer.fillRect(cx - 5, 6, 10, 1, dark)

        val (dimSlot, mainSlot, hiSlot) = when (activeReminder) {
            ReminderType.WATER -> Triple(Palettes.ACCENT_WATER_DIM, Palettes.ACCENT_WATER, Palettes.ACCENT_WATER_HI)
            ReminderType.MOVE -> Triple(Palettes.ACCENT_MOVE_DIM, Palettes.ACCENT_MOVE, Palettes.ACCENT_MOVE_HI)
            null -> Triple(Palettes.SOCKET_BORDER, Palettes.SOCKET_BORDER, Palettes.SOCKET_BORDER)
        }

        val domeColor = if (activeReminder != null && brightness > 0.05f) {
            mixRgb(palette.colorAt(dimSlot), palette.colorAt(mainSlot), brightness)
        } else {
            palette.colorAt(Palettes.SOCKET_BORDER)
        }
        val hiColor = if (activeReminder != null && brightness > 0.55f) {
            palette.colorAt(hiSlot)
        } else {
            domeColor
        }

        buffer.fillRect(cx - 3, 7, 6, 4, outline)
        buffer.fillRect(cx - 2, 7, 4, 3, domeColor)
        buffer.fillRect(cx - 1, 8, 2, 2, hiColor)

        if (activeReminder != null && brightness > 0.65f) {
            val glint = mixRgb(wallBg, palette.colorAt(mainSlot), 0.55f)
            val under = mixRgb(wallBg, palette.colorAt(mainSlot), 0.45f)
            buffer.setPixel(cx - 4, 8, glint)
            buffer.setPixel(cx + 3, 8, glint)
            buffer.fillRect(cx - 1, 11, 2, 1, under)
        }
    }

    private fun mixRgb(colorA: Int, colorB: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val rA = (colorA shr 16) and 0xFF
        val gA = (colorA shr 8) and 0xFF
        val bA = colorA and 0xFF
        val rB = (colorB shr 16) and 0xFF
        val gB = (colorB shr 8) and 0xFF
        val bB = colorB and 0xFF
        val r = (rA + (rB - rA) * k).roundToInt()
        val g = (gA + (gB - gA) * k).roundToInt()
        val b = (bA + (bB - bA) * k).roundToInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    companion object {
        const val LEFT_BEACON_X = 118
        const val RIGHT_BEACON_X = 202
    }

    private fun drawBackground(palette: Palette, layout: WorkshopLayout) {
        val bg = palette.colorAt(Palettes.BG_WALL)
        val seam = palette.colorAt(Palettes.BG_SEAM)
        val floor = palette.colorAt(Palettes.FLOOR_BASE)
        val steelDark = palette.colorAt(Palettes.STEEL_DARK)
        val steelMid = palette.colorAt(Palettes.STEEL_MID)

        buffer.clear(bg)

        // Subtle workshop wall panel / brick seams (strictly behind digits)
        if (seam != bg) {
            var y = 8
            while (y < layout.groundY) {
                buffer.fillRect(0, y, buffer.width, 1, seam)
                val xOffset = if ((y / 16) % 2 == 0) 0 else 16
                var x = xOffset
                while (x < buffer.width) {
                    buffer.fillRect(x, y, 1, 16, seam)
                    x += 32
                }
                y += 16
            }
        }

        // Overhead workshop girder along top ceiling
        buffer.fillRect(0, 0, buffer.width, 5, steelDark)
        buffer.fillRect(0, 5, buffer.width, 1, steelMid)
        var gx = 4
        while (gx < buffer.width) {
            buffer.setPixel(gx, 2, steelMid)
            gx += 12
        }

        // Solid ground workshop floor
        val gy = layout.groundY
        buffer.fillRect(0, gy, buffer.width, 1, steelMid)
        buffer.fillRect(0, gy + 1, buffer.width, 2, steelDark)
        buffer.fillRect(0, gy + 3, buffer.width, buffer.height - (gy + 3), floor)

        // Floor rivet accents
        var rx = 8
        while (rx < buffer.width) {
            buffer.setPixel(rx, gy + 2, steelMid)
            rx += 16
        }
    }

    private fun drawCatwalksAndLadders(palette: Palette, layout: WorkshopLayout) {
        val dark = palette.colorAt(Palettes.STEEL_DARK)
        val mid = palette.colorAt(Palettes.STEEL_MID)
        val light = palette.colorAt(Palettes.STEEL_LIGHT)

        // Draw elevated catwalks (all levels except ground floor)
        val topY = layout.levelYs.first()
        val groundY = layout.groundY
        for (i in 0 until layout.levelYs.size - 1) {
            val cy = layout.levelYs[i]
            // Subtle open steel grating truss behind digits
            buffer.fillRect(8, cy, buffer.width - 16, 1, mid)
            buffer.fillRect(8, cy + 1, buffer.width - 16, 1, dark)
            buffer.fillRect(8, cy + 2, buffer.width - 16, 1, dark)
            var tx = 10
            while (tx < buffer.width - 10) {
                buffer.setPixel(tx, cy, light)
                buffer.setPixel(tx + 2, cy + 1, mid)
                tx += 8
            }
        }

        // Draw vertical ladders spanning top catwalk down to ground floor
        for (lx in layout.ladderXs) {
            val leftRail = lx - 3
            val rightRail = lx + 3
            val h = groundY - topY
            buffer.fillRect(leftRail, topY, 1, h, mid)
            buffer.fillRect(leftRail + 1, topY, 1, h, dark)
            buffer.fillRect(rightRail, topY, 1, h, mid)
            buffer.fillRect(rightRail - 1, topY, 1, h, dark)

            var ry = topY + 3
            while (ry < groundY - 2) {
                buffer.fillRect(leftRail + 1, ry, 5, 1, light)
                buffer.fillRect(leftRail + 1, ry + 1, 5, 1, dark)
                ry += 5
            }
        }
    }

    private fun drawGroundProps(palette: Palette, scene: SceneState) {
        val dark = palette.colorAt(Palettes.STEEL_DARK)
        val mid = palette.colorAt(Palettes.STEEL_MID)
        val light = palette.colorAt(Palettes.STEEL_LIGHT)
        val wood = palette.colorAt(Palettes.PROP_WOOD)
        val outline = palette.colorAt(Palettes.WORKER_OUTLINE)

        // Break bench on the ground floor
        val bx = scene.layout.breakBenchPos.x
        val by = scene.layout.breakBenchPos.y
        // Wooden bench top + steel legs
        buffer.fillRect(bx - 16, by - 7, 22, 2, wood)
        buffer.fillRect(bx - 16, by - 8, 22, 1, outline)
        buffer.fillRect(bx - 14, by - 5, 2, 5, mid)
        buffer.fillRect(bx + 2, by - 5, 2, 5, mid)
        // Little toolbox beside bench
        buffer.drawSprite(Sprites.TOOLBOX, bx - 26, by - 7, palette)

        // Spare bar storage rack(s)
        for (rack in scene.layout.racks) {
            val r = rack.rect
            // Industrial rack frame
            buffer.fillRect(r.x, r.y + 4, 2, r.h - 4, mid)
            buffer.fillRect(r.x + r.w - 2, r.y + 4, 2, r.h - 4, mid)
            buffer.fillRect(r.x + 2, r.y + r.h - 3, r.w - 4, 2, dark)
            buffer.fillRect(r.x, r.y + 4, r.w, 1, light)

            // Draw stacked spare bars reflecting current rack stock
            val stock = (scene.rackCounts[rack.rackId] ?: 4).coerceIn(0, 6)
            val barW = (r.w - 10).coerceAtLeast(16)
            val barX = r.x + (r.w - barW) / 2
            for (i in 0 until stock) {
                val barY = r.y + r.h - 6 - i * 3
                if (barY < r.y + 5) break
                buffer.fillRect(barX, barY, barW, 2, palette.colorAt(Palettes.BAR_EDGE))
                buffer.fillRect(barX + 1, barY, barW - 2, 1, palette.colorAt(Palettes.BAR_CORE))
            }
        }
    }

    private fun drawDigitsAndColons(palette: Palette, scene: SceneState) {
        val layout = scene.layout

        // 1. Draw recessed unlit sockets first, then glowing mounted bars
        for ((slotId, geom) in layout.slots) {
            val state = scene.slotStates[slotId] ?: SlotVisualState.EMPTY
            val isHoriz = slotId.segment.orientation == BarOrientation.HORIZONTAL
            if (state == SlotVisualState.LIT) {
                drawChamferedBar(geom.barRect, isHoriz, lit = true, palette = palette)
            } else {
                drawChamferedBar(geom.barRect, isHoriz, lit = false, palette = palette)
            }
        }

        // 2. Draw crisp colon bulbs
        for (colon in layout.colons) {
            drawColonDot(colon.topDot, scene.colonLit, palette)
            drawColonDot(colon.bottomDot, scene.colonLit, palette)
        }
    }

    /**
     * Draws a precision pixel-art chamfered 7-segment bar (zero diagonal anti-aliasing).
     */
    private fun drawChamferedBar(rect: PixelRect, horizontal: Boolean, lit: Boolean, palette: Palette) {
        val x = rect.x
        val y = rect.y
        val w = rect.w
        val h = rect.h

        val outer = palette.colorAt(if (lit) Palettes.BAR_EDGE else Palettes.SOCKET_BORDER)
        val inner = palette.colorAt(if (lit) Palettes.BAR_CORE else Palettes.SOCKET_FILL)
        val hi = palette.colorAt(Palettes.BAR_HIGHLIGHT)

        if (horizontal) {
            // Chamfered left/right ends: cut 2px on top/bottom rows, 1px on second rows
            for (row in 0 until h) {
                val inset = when {
                    row == 0 || row == h - 1 -> 2
                    row == 1 || row == h - 2 -> 1
                    else -> 0
                }
                val segW = w - inset * 2
                if (segW <= 0) continue
                val color = if (row == 0 || row == h - 1) outer else inner
                buffer.fillRect(x + inset, y + row, segW, 1, color)
                // Left/right border pixels
                buffer.setPixel(x + inset, y + row, outer)
                buffer.setPixel(x + inset + segW - 1, y + row, outer)
            }
            if (lit && w > 6 && h >= 6) {
                // Crisp specular highlight line near top of lit bar
                buffer.fillRect(x + 3, y + 1, w - 6, 1, hi)
            }
        } else {
            // Chamfered top/bottom ends
            for (col in 0 until w) {
                val inset = when {
                    col == 0 || col == w - 1 -> 2
                    col == 1 || col == w - 2 -> 1
                    else -> 0
                }
                val segH = h - inset * 2
                if (segH <= 0) continue
                val color = if (col == 0 || col == w - 1) outer else inner
                buffer.fillRect(x + col, y + inset, 1, segH, color)
                buffer.setPixel(x + col, y + inset, outer)
                buffer.setPixel(x + col, y + inset + segH - 1, outer)
            }
            if (lit && h > 6 && w >= 6) {
                // Crisp specular highlight strip near left edge of lit bar
                buffer.fillRect(x + 1, y + 3, 1, h - 6, hi)
            }
        }
    }

    private fun drawColonDot(rect: PixelRect, lit: Boolean, palette: Palette) {
        val outer = palette.colorAt(if (lit) Palettes.BAR_EDGE else Palettes.SOCKET_BORDER)
        val inner = palette.colorAt(if (lit) Palettes.BAR_CORE else Palettes.SOCKET_FILL)
        val hi = palette.colorAt(Palettes.BAR_HIGHLIGHT)

        buffer.fillRect(rect.x + 1, rect.y, rect.w - 2, rect.h, outer)
        buffer.fillRect(rect.x, rect.y + 1, rect.w, rect.h - 2, outer)
        buffer.fillRect(rect.x + 1, rect.y + 1, rect.w - 2, rect.h - 2, inner)
        if (lit) {
            buffer.fillRect(rect.x + 2, rect.y + 1, (rect.w - 4).coerceAtLeast(1), 1, hi)
        }
    }

    private fun drawWorkers(palette: Palette, scene: SceneState) {
        for (worker in scene.workers) {
            if (!ambient.hasWorkerOverride(worker.workerId)) {
                drawSingleWorker(worker, palette, scene.layout)
            }
        }
    }

    private fun drawSingleWorker(worker: WorkerSnapshot, palette: Palette, layout: WorkshopLayout) {
        val sprite = selectWorkerSprite(worker)
        val drawX = worker.x.roundToInt() - sprite.width / 2
        val drawY = worker.y.roundToInt() - sprite.height
        val flipX = worker.facing == Facing.LEFT && worker.action != WorkerAction.CLIMB

        buffer.drawSprite(sprite, drawX, drawY, palette, flipX = flipX)

        // Draw carried glowing bar crisply overhead (horizontal orientation, never rotated!)
        if (worker.carryingBar) {
            val barW = (layout.barLength - 4).coerceAtLeast(16)
            val barH = (layout.barThickness - 2).coerceAtLeast(4)
            val bobY = if (floor(worker.animCycle).toInt() % 2 == 0) 0 else 1
            val barRect = PixelRect(
                x = worker.x.roundToInt() - barW / 2,
                y = drawY - barH + 1 + bobY,
                w = barW,
                h = barH
            )
            drawChamferedBar(barRect, horizontal = true, lit = true, palette = palette)
        }
    }

    private fun selectWorkerSprite(w: WorkerSnapshot): PixelSprite {
        val step = floor(w.animCycle).toInt().coerceAtLeast(0)
        return when (w.action) {
            WorkerAction.IDLE_REST -> if ((step / 2) % 2 == 0) Sprites.WORKER_IDLE_0 else Sprites.WORKER_IDLE_1
            WorkerAction.IDLE_COFFEE -> if ((step / 2) % 2 == 0) Sprites.WORKER_COFFEE_0 else Sprites.WORKER_COFFEE_1
            WorkerAction.IDLE_CHECK_WATCH -> Sprites.WORKER_WATCH_CHECK
            WorkerAction.WALK -> {
                if (w.carryingBar) {
                    Sprites.WORKER_CARRY_FRAMES[step % Sprites.WORKER_CARRY_FRAMES.size]
                } else {
                    Sprites.WORKER_WALK_FRAMES[step % Sprites.WORKER_WALK_FRAMES.size]
                }
            }
            WorkerAction.CLIMB -> Sprites.WORKER_CLIMB_FRAMES[step % Sprites.WORKER_CLIMB_FRAMES.size]
            WorkerAction.PICKUP, WorkerAction.PLACE -> Sprites.WORKER_WORK
        }
    }
}
