package com.workerclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopLayoutTest {

    @Test
    fun `all geometry in minute and second layouts stays strictly inside 320x180 virtual canvas`() {
        for (granularity in ClockGranularity.values()) {
            val layout = WorkshopLayout.forGranularity(granularity)
            assertEquals(320, layout.virtualWidth)
            assertEquals(180, layout.virtualHeight)

            for (geom in layout.slots.values) {
                val r = geom.barRect
                assertTrue("Bar rect $r out of bounds", r.x >= 0 && r.y >= 0 && r.x + r.w <= 320 && r.y + r.h <= 180)
                assertTrue(
                    "Access point ${geom.accessPoint} not on valid level",
                    geom.accessPoint.y in layout.levelYs
                )
            }

            for (rack in layout.racks) {
                val r = rack.rect
                assertTrue("Rack $r out of bounds", r.x >= 0 && r.y >= 0 && r.x + r.w <= 320 && r.y + r.h <= 180)
                assertTrue("Rack access not on level", rack.accessPoint.y in layout.levelYs)
            }

            for (wid in layout.workerIds) {
                val anchor = layout.idleAnchor(wid)
                assertTrue("Idle anchor $anchor not on level", anchor.y in layout.levelYs)
            }
        }
    }

    @Test
    fun `shortest paths between all workshop points use only horizontal catwalks and vertical ladders`() {
        for (granularity in ClockGranularity.values()) {
            val layout = WorkshopLayout.forGranularity(granularity)
            val allPoints = buildList {
                addAll(layout.slots.values.map { it.accessPoint })
                addAll(layout.racks.map { it.accessPoint })
                addAll(layout.workerIds.map { layout.idleAnchor(it) })
            }.distinct()

            for (start in allPoints) {
                for (end in allPoints) {
                    val path = layout.findPath(start, end)
                    assertEquals(start, path.first())
                    assertEquals(end, path.last())

                    for (i in 0 until path.size - 1) {
                        val a = path[i]
                        val b = path[i + 1]
                        val horizontal = a.y == b.y && a.y in layout.levelYs
                        val verticalOnLadder = a.x == b.x && a.x in layout.ladderXs
                        assertTrue(
                            "Illegal diagonal or off-structure edge $a -> $b in $granularity",
                            horizontal || verticalOnLadder
                        )
                    }
                }
            }
        }
    }
}
