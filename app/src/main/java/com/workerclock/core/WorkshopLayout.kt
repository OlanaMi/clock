package com.workerclock.core

import kotlin.math.abs

data class GridPoint(val x: Int, val y: Int)

data class PixelRect(val x: Int, val y: Int, val w: Int, val h: Int) {
    val centerX: Int get() = x + w / 2
    val centerY: Int get() = y + h / 2
}

data class SlotGeometry(
    val slotId: SlotId,
    val barRect: PixelRect,
    /** Where the worker's feet stand when picking up or placing this bar. */
    val accessPoint: GridPoint
)

data class RackGeometry(
    val rackId: Int,
    val rect: PixelRect,
    val accessPoint: GridPoint
)

data class ColonGeometry(
    val topDot: PixelRect,
    val bottomDot: PixelRect
)

/**
 * Exact integer-grid geometry (320 x 180) and axis-aligned catwalk/ladder navigation graph.
 *
 * Every movement segment returned by [findPath] is strictly horizontal (walking along a
 * catwalk/floor) or strictly vertical (climbing a ladder).
 */
class WorkshopLayout(
    val granularity: ClockGranularity,
    val virtualWidth: Int = VIRTUAL_WIDTH,
    val virtualHeight: Int = VIRTUAL_HEIGHT,
    val digitCount: Int,
    val digitOrigins: List<GridPoint>,
    val digitWidth: Int,
    val digitHeight: Int,
    val barLength: Int,
    val barThickness: Int,
    val slots: Map<SlotId, SlotGeometry>,
    val colons: List<ColonGeometry>,
    /** Sorted y-coordinates of walkable floors/catwalks (worker feet Y). */
    val levelYs: List<Int>,
    /** Sorted x-coordinates of vertical ladders spanning all levels. */
    val ladderXs: List<Int>,
    val racks: List<RackGeometry>,
    val breakBenchPos: GridPoint,
    private val digitToWorker: Map<Int, Int>,
    private val workerToRack: Map<Int, Int>,
    private val workerIdleAnchors: Map<Int, GridPoint>
) {
    val workerIds: List<Int> = workerIdleAnchors.keys.sorted()

    val groundY: Int get() = levelYs.last()

    fun workerIdForDigit(digitIndex: Int): Int =
        digitToWorker[digitIndex] ?: error("Unknown digitIndex $digitIndex")

    fun rackIdForWorker(workerId: Int): Int =
        workerToRack[workerId] ?: error("Unknown workerId $workerId")

    fun idleAnchor(workerId: Int): GridPoint =
        workerIdleAnchors[workerId] ?: error("Unknown workerId $workerId")

    fun slotGeometry(slotId: SlotId): SlotGeometry =
        slots[slotId] ?: error("Unknown slot $slotId")

    fun slotAccessPoint(slotId: SlotId): GridPoint = slotGeometry(slotId).accessPoint

    fun rackGeometry(rackId: Int): RackGeometry =
        racks.firstOrNull { it.rackId == rackId } ?: error("Unknown rack $rackId")

    fun rackAccessPoint(rackId: Int): GridPoint = rackGeometry(rackId).accessPoint

    /**
     * Shortest axis-aligned path along catwalks and ladders between [start] and [end].
     * Both [start.y] and [end.y] must lie on one of [levelYs].
     */
    fun findPath(start: GridPoint, end: GridPoint): List<GridPoint> {
        if (start == end) return listOf(start)
        if (start.y == end.y) {
            return listOf(start, end)
        }

        // Since every ladder spans all levels, shortest path uses exactly 1 ladder:
        // start -> (ladderX, start.y) -> (ladderX, end.y) -> end
        var bestLadderX = ladderXs.first()
        var bestCost = Int.MAX_VALUE
        for (lx in ladderXs) {
            val cost = abs(start.x - lx) + abs(end.y - start.y) + abs(end.x - lx)
            if (cost < bestCost) {
                bestCost = cost
                bestLadderX = lx
            }
        }

        val pts = mutableListOf(start)
        val p1 = GridPoint(bestLadderX, start.y)
        val p2 = GridPoint(bestLadderX, end.y)
        if (p1 != pts.last()) pts.add(p1)
        if (p2 != pts.last()) pts.add(p2)
        if (end != pts.last()) pts.add(end)
        return pts
    }

    companion object {
        const val VIRTUAL_WIDTH = 320
        const val VIRTUAL_HEIGHT = 180

        fun forGranularity(granularity: ClockGranularity): WorkshopLayout = when (granularity) {
            ClockGranularity.MINUTE -> createMinuteLayout()
            ClockGranularity.SECOND -> createSecondLayout()
        }

        /**
         * Symmetrical 320x180 workshop layout for HH:MM (4 large 46x84 digits, 1 worker).
         *
         * Horizontal symmetry:
         *   Left margin 32 | D0(46) | Gap(18) | D1(46) | Colon(36) | D2(46) | Gap(18) | D3(46) | Right margin 32
         *   Total = 32 + 46 + 18 + 46 + 36 + 46 + 18 + 46 + 32 = 320 px!
         */
        fun createMinuteLayout(): WorkshopLayout {
            val digitW = 46
            val digitH = 84
            val barLen = 30
            val barThick = 8
            val digitY = 20

            val digitXs = listOf(32, 96, 178, 242)
            val origins = digitXs.map { GridPoint(it, digitY) }

            val topCatwalkY = 36
            val midCatwalkY = 72
            val lowCatwalkY = 108
            val groundY = 158
            val levels = listOf(topCatwalkY, midCatwalkY, lowCatwalkY, groundY)
            val ladders = listOf(16, 87, 233, 304)

            val slots = LinkedHashMap<SlotId, SlotGeometry>()
            for ((idx, origin) in origins.withIndex()) {
                val ox = origin.x
                val oy = origin.y
                fun put(seg: SegmentId, dx: Int, dy: Int, w: Int, h: Int, accessX: Int, accessY: Int) {
                    val id = SlotId(idx, seg)
                    slots[id] = SlotGeometry(
                        slotId = id,
                        barRect = PixelRect(ox + dx, oy + dy, w, h),
                        accessPoint = GridPoint(ox + accessX, accessY)
                    )
                }
                put(SegmentId.A, 8, 0, barLen, barThick, digitW / 2, topCatwalkY)
                put(SegmentId.F, 0, 8, barThick, barLen, 4, midCatwalkY)
                put(SegmentId.B, 38, 8, barThick, barLen, digitW - 4, midCatwalkY)
                put(SegmentId.G, 8, 38, barLen, barThick, digitW / 2, midCatwalkY)
                put(SegmentId.E, 0, 46, barThick, barLen, 4, lowCatwalkY)
                put(SegmentId.C, 38, 46, barThick, barLen, digitW - 4, lowCatwalkY)
                put(SegmentId.D, 8, 76, barLen, barThick, digitW / 2, lowCatwalkY)
            }

            val colon = ColonGeometry(
                topDot = PixelRect(156, 44, 8, 8),
                bottomDot = PixelRect(156, 72, 8, 8)
            )

            val mainRack = RackGeometry(
                rackId = 0,
                rect = PixelRect(138, 134, 44, 24),
                accessPoint = GridPoint(160, groundY)
            )

            return WorkshopLayout(
                granularity = ClockGranularity.MINUTE,
                digitCount = 4,
                digitOrigins = origins,
                digitWidth = digitW,
                digitHeight = digitH,
                barLength = barLen,
                barThickness = barThick,
                slots = slots,
                colons = listOf(colon),
                levelYs = levels,
                ladderXs = ladders,
                racks = listOf(mainRack),
                breakBenchPos = GridPoint(54, groundY),
                digitToWorker = mapOf(0 to 0, 1 to 0, 2 to 0, 3 to 0),
                workerToRack = mapOf(0 to 0),
                workerIdleAnchors = mapOf(0 to GridPoint(58, groundY))
            )
        }

        /**
         * Extensible 320x180 workshop layout for HH:MM:SS (6 compact 34x68 digits, 2 workers):
         *   Worker 0 owns HH:MM (digits 0..3) at relaxed pace.
         *   Worker 1 owns SS (digits 4..5) at fast pace with a dedicated spare rack directly below SS.
         */
        fun createSecondLayout(): WorkshopLayout {
            val digitW = 34
            val digitH = 68
            val barLen = 22
            val barThick = 6
            val digitY = 26

            // Layout across 320 px:
            // Left 18 | D0(34) | g(10) | D1(34) | col(20) | D2(34) | g(10) | D3(34) | col(20) | D4(34) | g(10) | D5(34) | Right 28?
            // Let's make it exact: 21 + 34+10+34 + 18 + 34+10+34 + 18 + 34+10+34 + 21 = 312? Wait:
            // 3 pairs of (34+10+34 = 78) = 234. Two colons of 20 = 40. 234 + 40 = 274. Margin = (320 - 274)/2 = 23!
            val digitXs = listOf(23, 67, 121, 165, 219, 263)
            val origins = digitXs.map { GridPoint(it, digitY) }

            val topCatwalkY = 38
            val midCatwalkY = 66
            val lowCatwalkY = 98
            val groundY = 158
            val levels = listOf(topCatwalkY, midCatwalkY, lowCatwalkY, groundY)
            val ladders = listOf(12, 111, 209, 308)

            val slots = LinkedHashMap<SlotId, SlotGeometry>()
            for ((idx, origin) in origins.withIndex()) {
                val ox = origin.x
                val oy = origin.y
                fun put(seg: SegmentId, dx: Int, dy: Int, w: Int, h: Int, accessX: Int, accessY: Int) {
                    val id = SlotId(idx, seg)
                    slots[id] = SlotGeometry(
                        slotId = id,
                        barRect = PixelRect(ox + dx, oy + dy, w, h),
                        accessPoint = GridPoint(ox + accessX, accessY)
                    )
                }
                put(SegmentId.A, 6, 0, barLen, barThick, digitW / 2, topCatwalkY)
                put(SegmentId.F, 0, 6, barThick, barLen, 3, midCatwalkY)
                put(SegmentId.B, 28, 6, barThick, barLen, digitW - 3, midCatwalkY)
                put(SegmentId.G, 6, 31, barLen, barThick, digitW / 2, midCatwalkY)
                put(SegmentId.E, 0, 37, barThick, barLen, 3, lowCatwalkY)
                put(SegmentId.C, 28, 37, barThick, barLen, digitW - 3, lowCatwalkY)
                put(SegmentId.D, 6, 62, barLen, barThick, digitW / 2, lowCatwalkY)
            }

            val colon1 = ColonGeometry(
                topDot = PixelRect(108, 44, 6, 6),
                bottomDot = PixelRect(108, 68, 6, 6)
            )
            val colon2 = ColonGeometry(
                topDot = PixelRect(206, 44, 6, 6),
                bottomDot = PixelRect(206, 68, 6, 6)
            )

            val rackHM = RackGeometry(
                rackId = 0,
                rect = PixelRect(90, 134, 42, 24),
                accessPoint = GridPoint(111, groundY)
            )
            val rackSec = RackGeometry(
                rackId = 1,
                rect = PixelRect(238, 134, 42, 24),
                accessPoint = GridPoint(259, groundY)
            )

            return WorkshopLayout(
                granularity = ClockGranularity.SECOND,
                digitCount = 6,
                digitOrigins = origins,
                digitWidth = digitW,
                digitHeight = digitH,
                barLength = barLen,
                barThickness = barThick,
                slots = slots,
                colons = listOf(colon1, colon2),
                levelYs = levels,
                ladderXs = ladders,
                racks = listOf(rackHM, rackSec),
                breakBenchPos = GridPoint(42, groundY),
                digitToWorker = mapOf(0 to 0, 1 to 0, 2 to 0, 3 to 0, 4 to 1, 5 to 1),
                workerToRack = mapOf(0 to 0, 1 to 1),
                workerIdleAnchors = mapOf(
                    0 to GridPoint(46, groundY),
                    1 to GridPoint(259, lowCatwalkY)
                )
            )
        }
    }
}
