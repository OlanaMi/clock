package com.workerclock.render

import com.workerclock.core.Choreographer
import com.workerclock.core.ClockConfig
import com.workerclock.core.ClockGranularity
import com.workerclock.core.SlotId
import com.workerclock.core.SegmentId
import com.workerclock.core.SlotVisualState
import com.workerclock.core.WallClockTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererAndParticlesTest {

    @Test
    fun `pixel buffer clips out of bounds writes safely and supports sprite flipping`() {
        val buf = PixelBuffer(16, 16)
        buf.clear(0xFF000000.toInt())

        // Out-of-bounds calls should not throw
        buf.setPixel(-5, 0, 0xFFFF0000.toInt())
        buf.setPixel(99, 99, 0xFFFF0000.toInt())
        buf.fillRect(-4, -4, 8, 8, 0xFF00FF00.toInt())
        assertEquals(0xFF00FF00.toInt(), buf.getPixel(0, 0))
        assertEquals(0xFF00FF00.toInt(), buf.getPixel(3, 3))
        assertEquals(0xFF000000.toInt(), buf.getPixel(4, 4))

        // FlipX mirrors sprite horizontally
        val asym = PixelSprite.fromAscii(
            listOf("y."),
            mapOf('.' to Palettes.TRANSPARENT, 'y' to Palettes.WORKER_HELMET)
        )
        buf.clear(0xFF000000.toInt())
        buf.drawSprite(asym, 5, 5, Palettes.WORKSHOP_DAY, flipX = false)
        assertEquals(Palettes.WORKSHOP_DAY.colorAt(Palettes.WORKER_HELMET), buf.getPixel(5, 5))
        assertEquals(0xFF000000.toInt(), buf.getPixel(6, 5))

        buf.clear(0xFF000000.toInt())
        buf.drawSprite(asym, 5, 5, Palettes.WORKSHOP_DAY, flipX = true)
        assertEquals(0xFF000000.toInt(), buf.getPixel(5, 5))
        assertEquals(Palettes.WORKSHOP_DAY.colorAt(Palettes.WORKER_HELMET), buf.getPixel(6, 5))
    }

    @Test
    fun `all worker and creature sprites have consistent crisp dimensions`() {
        val allWorkerSprites = listOf(
            Sprites.WORKER_IDLE_0,
            Sprites.WORKER_IDLE_1,
            Sprites.WORKER_COFFEE_0,
            Sprites.WORKER_COFFEE_1,
            Sprites.WORKER_WATER_0,
            Sprites.WORKER_WATER_1,
            Sprites.WORKER_WATCH_CHECK,
            Sprites.WORKER_SIT_0,
            Sprites.WORKER_SIT_1,
            Sprites.WORKER_STRETCH_0,
            Sprites.WORKER_STRETCH_1,
            Sprites.WORKER_TINKER_0,
            Sprites.WORKER_TINKER_1,
            Sprites.WORKER_WORK
        ) + Sprites.WORKER_WALK_FRAMES + Sprites.WORKER_CARRY_FRAMES + Sprites.WORKER_CLIMB_FRAMES

        for (sprite in allWorkerSprites) {
            assertEquals(12, sprite.width)
            assertEquals(18, sprite.height)
        }

        val allBirdSprites = listOf(
            Sprites.BIRD_FLY_UP, Sprites.BIRD_FLY_DOWN, Sprites.BIRD_PERCH_0, Sprites.BIRD_PERCH_PECK
        )
        for (sprite in allBirdSprites) {
            assertEquals(10, sprite.width)
            assertEquals(8, sprite.height)
        }

        val allCatSprites = listOf(
            Sprites.CAT_WALK_0, Sprites.CAT_WALK_1, Sprites.CAT_SIT_0, Sprites.CAT_SIT_1,
            Sprites.CAT_CURL_0, Sprites.CAT_CURL_1, Sprites.CAT_JUMP, Sprites.CAT_STRETCH
        )
        for (sprite in allCatSprites) {
            assertEquals(16, sprite.width)
            assertEquals(11, sprite.height)
        }
    }

    @Test
    fun `workshop renderer draws lit bars and pure black oled background in night palettes`() {
        val renderer = WorkshopRenderer()
        val ch = Choreographer(ClockConfig(ClockGranularity.MINUTE))
        val scene = ch.evaluate(WallClockTime(12, 34, 20, 0))

        for (palette in Palettes.ALL) {
            renderer.render(scene, palette, 0.05f)
            val barColor = palette.colorAt(Palettes.BAR_CORE)
            val litPixels = renderer.buffer.pixels.count { it == barColor }
            assertTrue("Expected glowing bar pixels for palette ${palette.id}", litPixels > 200)
        }

        // Verify pure OLED black background on NIGHT_AMBER and NIGHT_RED
        assertEquals(0xFF000000.toInt(), Palettes.NIGHT_AMBER.colorAt(Palettes.BG_WALL))
        assertEquals(0xFF000000.toInt(), Palettes.NIGHT_RED.colorAt(Palettes.BG_WALL))
    }

    @Test
    fun `particle system spawns sparks on bar mount and cleans up after lifetime expires`() {
        val ps = ParticleSystem()
        val ch = Choreographer(ClockConfig(ClockGranularity.MINUTE))
        // Second 25 is IDLE_REST (no coffee steam)
        val baseScene = ch.evaluate(WallClockTime(12, 34, 25, 0))

        // Seed previous states
        ps.update(baseScene, 0.05f)
        assertEquals(0, ps.particleCount)

        // Simulate a slot snapping from EMPTY -> LIT
        val targetSlot = SlotId(3, SegmentId.E)
        val mutatedSlots = baseScene.slotStates.toMutableMap().apply {
            this[targetSlot] = SlotVisualState.LIT
        }
        val mountedScene = baseScene.copy(slotStates = mutatedSlots)
        ps.update(mountedScene, 0.05f)
        assertTrue("Expected sparks to spawn on bar mount", ps.particleCount >= 5)

        // Advance time until all sparks expire
        repeat(20) {
            ps.update(mountedScene, 0.05f)
        }
        assertEquals(0, ps.particleCount)
    }

    @Test
    fun `particle system emits coffee steam during coffee break and dust on bar pickup`() {
        val ps = ParticleSystem()
        val ch = Choreographer(ClockConfig(ClockGranularity.MINUTE))

        // Second 15 is IDLE_COFFEE -> emits coffee steam puff
        val coffeeScene = ch.evaluate(WallClockTime(12, 34, 15, 0))
        ps.update(coffeeScene, 0.05f)
        assertEquals(1, ps.particleCount)

        // Simulate a lit slot being picked up (LIT -> EMPTY) -> spawns pickup dust
        val litSlot = SlotId(3, SegmentId.B)
        val unmountedSlots = coffeeScene.slotStates.toMutableMap().apply {
            this[litSlot] = SlotVisualState.EMPTY
        }
        val pickupScene = coffeeScene.copy(slotStates = unmountedSlots)
        ps.update(pickupScene, 0.05f)
        assertTrue("Expected pickup dust particles", ps.particleCount >= 5)
    }
}
