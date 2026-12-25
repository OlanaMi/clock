package com.workerclock.core

import kotlin.math.abs

/**
 * Atomic unit of work for a worker rebuilding the display.
 */
sealed class SegmentJob {
    abstract val workerId: Int

    /** Pick up an obsolete bar from [fromSlot] and mount it directly into [toSlot]. */
    data class Move(
        override val workerId: Int,
        val fromSlot: SlotId,
        val toSlot: SlotId
    ) : SegmentJob()

    /** Fetch a spare bar from [rackId] and mount it into [toSlot]. */
    data class Fetch(
        override val workerId: Int,
        val rackId: Int,
        val toSlot: SlotId
    ) : SegmentJob()

    /** Remove an obsolete bar from [fromSlot] and return it to [rackId]. */
    data class Discard(
        override val workerId: Int,
        val fromSlot: SlotId,
        val rackId: Int
    ) : SegmentJob()
}

/**
 * Computes minimal-trip segment rebuilding jobs between two digit states.
 *
 * Strategy per worker group:
 * 1. Pair removed slots with added slots greedily by proximity -> [SegmentJob.Move] (recycles bars!)
 * 2. Remaining removed slots -> [SegmentJob.Discard]
 * 3. Remaining added slots -> [SegmentJob.Fetch]
 * 4. Order jobs smoothly using nearest-neighbor chaining from the worker's idle position.
 */
object JobPlanner {

    fun planForDigits(
        fromDigits: List<Int?>,
        toDigits: List<Int?>,
        layout: WorkshopLayout,
        digitIndices: IntRange
    ): List<SegmentJob> {
        require(fromDigits.size == toDigits.size) { "Digit list sizes must match" }

        val byWorker = LinkedHashMap<Int, MutableList<Int>>()
        for (idx in digitIndices) {
            val workerId = layout.workerIdForDigit(idx)
            byWorker.getOrPut(workerId) { mutableListOf() }.add(idx)
        }

        val allJobs = mutableListOf<SegmentJob>()
        for ((workerId, ownedDigits) in byWorker) {
            val toRemove = mutableListOf<SlotId>()
            val toAdd = mutableListOf<SlotId>()

            for (d in ownedDigits) {
                val oldMask = SevenSegment.maskFor(fromDigits[d])
                val newMask = SevenSegment.maskFor(toDigits[d])
                val changed = oldMask xor newMask
                if (changed == 0) continue

                for (seg in SegmentId.values()) {
                    if ((changed and seg.bitMask) != 0) {
                        if ((oldMask and seg.bitMask) != 0) {
                            toRemove.add(SlotId(d, seg))
                        } else {
                            toAdd.add(SlotId(d, seg))
                        }
                    }
                }
            }

            if (toRemove.isEmpty() && toAdd.isEmpty()) continue

            val rackId = layout.rackIdForWorker(workerId)
            val unsortedJobs = mutableListOf<SegmentJob>()

            // Step 1: Greedily match closest (remove, add) pairs into Move jobs.
            val remainingRem = toRemove.toMutableList()
            val remainingAdd = toAdd.toMutableList()

            while (remainingRem.isNotEmpty() && remainingAdd.isNotEmpty()) {
                var bestRemIdx = 0
                var bestAddIdx = 0
                var bestDist = Int.MAX_VALUE

                for (ri in remainingRem.indices) {
                    val rPos = layout.slotAccessPoint(remainingRem[ri])
                    for (ai in remainingAdd.indices) {
                        val aPos = layout.slotAccessPoint(remainingAdd[ai])
                        val dist = abs(rPos.x - aPos.x) + abs(rPos.y - aPos.y)
                        if (dist < bestDist) {
                            bestDist = dist
                            bestRemIdx = ri
                            bestAddIdx = ai
                        }
                    }
                }

                val remSlot = remainingRem.removeAt(bestRemIdx)
                val addSlot = remainingAdd.removeAt(bestAddIdx)
                unsortedJobs.add(SegmentJob.Move(workerId, remSlot, addSlot))
            }

            // Step 2: Unpaired removals become Discard jobs.
            for (rem in remainingRem) {
                unsortedJobs.add(SegmentJob.Discard(workerId, rem, rackId))
            }

            // Step 3: Unpaired additions become Fetch jobs.
            for (add in remainingAdd) {
                unsortedJobs.add(SegmentJob.Fetch(workerId, rackId, add))
            }

            // Step 4: Chain jobs by nearest pickup point from current cursor to avoid backtracking.
            var cursor = layout.idleAnchor(workerId)
            val pending = unsortedJobs.toMutableList()
            while (pending.isNotEmpty()) {
                var bestIdx = 0
                var bestDist = Int.MAX_VALUE
                for (i in pending.indices) {
                    val startPt = pickupPoint(pending[i], layout)
                    val dist = abs(cursor.x - startPt.x) + abs(cursor.y - startPt.y)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestIdx = i
                    }
                }
                val chosen = pending.removeAt(bestIdx)
                allJobs.add(chosen)
                cursor = dropoffPoint(chosen, layout)
            }
        }

        return allJobs
    }

    fun pickupPoint(job: SegmentJob, layout: WorkshopLayout): GridPoint = when (job) {
        is SegmentJob.Move -> layout.slotAccessPoint(job.fromSlot)
        is SegmentJob.Discard -> layout.slotAccessPoint(job.fromSlot)
        is SegmentJob.Fetch -> layout.rackAccessPoint(job.rackId)
    }

    fun dropoffPoint(job: SegmentJob, layout: WorkshopLayout): GridPoint = when (job) {
        is SegmentJob.Move -> layout.slotAccessPoint(job.toSlot)
        is SegmentJob.Fetch -> layout.slotAccessPoint(job.toSlot)
        is SegmentJob.Discard -> layout.rackAccessPoint(job.rackId)
    }
}
