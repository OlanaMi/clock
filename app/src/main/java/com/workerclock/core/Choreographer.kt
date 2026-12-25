package com.workerclock.core

import kotlin.math.abs
import kotlin.math.max

/**
 * Deterministic lookahead choreographer (Hybrid Option 3 — Pure Core).
 *
 * Guarantees zero time drift: given any [WallClockTime], [evaluate] produces the exact
 * deterministic segment states and worker coordinates so the final segment snaps into
 * place at exact tick boundary (:00.000 for minutes, .000 for seconds).
 */
class Choreographer(
    private val config: ClockConfig = ClockConfig(),
    val layout: WorkshopLayout = WorkshopLayout.forGranularity(config.granularity)
) {
    private sealed class TimelineStep(val weight: Float) {
        class MoveStep(
            val from: GridPoint,
            val to: GridPoint,
            val isClimb: Boolean,
            val carrying: Boolean,
            weight: Float
        ) : TimelineStep(weight)

        class ActionStep(
            val at: GridPoint,
            val action: WorkerAction,
            val slotId: SlotId?,
            val rackId: Int?,
            /** True = bar appears in slot / leaves hand; False = bar removed from slot / enters hand. */
            val isPlace: Boolean,
            weight: Float
        ) : TimelineStep(weight)
    }

    private data class WorkerTrack(
        val workerId: Int,
        val steps: List<TimelineStep>,
        val totalWeight: Float
    )

    private data class CachedPlan(
        val key: String,
        val fromDigits: List<Int?>,
        val toDigits: List<Int?>,
        val tracks: Map<Int, WorkerTrack>
    )

    private var cachedMinutePlan: CachedPlan? = null
    private var cachedSecondPlan: CachedPlan? = null

    fun evaluate(time: WallClockTime): SceneState {
        val currentDigits = time.formatDigits(config)
        val slotStates = LinkedHashMap<SlotId, SlotVisualState>(layout.slots.size)
        val rackCounts = LinkedHashMap<Int, Int>()
        for (rack in layout.racks) {
            rackCounts[rack.rackId] = BASE_RACK_STOCK
        }

        // Start from the current wall-clock digits as baseline.
        for (slotId in layout.slots.keys) {
            val mask = SevenSegment.maskFor(currentDigits[slotId.digitIndex])
            slotStates[slotId] = if ((mask and slotId.segment.bitMask) != 0) {
                SlotVisualState.LIT
            } else {
                SlotVisualState.EMPTY
            }
        }

        val workerSnapshots = mutableListOf<WorkerSnapshot>()
        var anyTransitionActive = false
        var minuteProgress = 0f

        // 1. Evaluate HH:MM track (digits 0..3, owned by Worker 0)
        val msLeftMin = time.msRemainingInMinute
        if (msLeftMin <= config.minuteTransitionWindowMs) {
            val nextMinTime = time.nextMinute()
            val nextDigits = nextMinTime.formatDigits(config)
            val plan = getOrBuildPlan(
                cacheSlot = true,
                fromDigits = currentDigits,
                toDigits = nextDigits,
                digitRange = 0..3
            )
            val track = plan.tracks[0]
            if (track != null && track.steps.isNotEmpty()) {
                val progress = (1.0 - (msLeftMin.toDouble() / config.minuteTransitionWindowMs.toDouble()))
                    .toFloat()
                    .coerceIn(0f, 1f)
                minuteProgress = progress
                anyTransitionActive = true
                val snap = evaluateTrack(track, progress, slotStates, rackCounts, time)
                workerSnapshots.add(snap)
            } else {
                workerSnapshots.add(evaluateIdleWorker(0, time, isWatchWarning = false))
            }
        } else {
            val secondsUntilShift = (msLeftMin - config.minuteTransitionWindowMs) / 1000f
            val nextMinDigits = time.nextMinute().formatDigits(config)
            val hasWorkSoon = (0..3).any { currentDigits[it] != nextMinDigits[it] }
            workerSnapshots.add(
                evaluateIdleWorker(
                    workerId = 0,
                    time = time,
                    isWatchWarning = hasWorkSoon && secondsUntilShift <= 2.5f
                )
            )
        }

        // 2. Extensibility: Evaluate SS track (digits 4..5, owned by Worker 1) in SECOND mode
        if (config.granularity == ClockGranularity.SECOND) {
            val msLeftSec = time.msRemainingInSecond
            if (msLeftSec <= config.secondTransitionWindowMs) {
                val nextSecDigits = time.nextSecond().formatDigits(config)
                val secPlan = getOrBuildPlan(
                    cacheSlot = false,
                    fromDigits = currentDigits,
                    toDigits = nextSecDigits,
                    digitRange = 4..5
                )
                val track = secPlan.tracks[1]
                if (track != null && track.steps.isNotEmpty()) {
                    val progress = (1.0 - (msLeftSec.toDouble() / config.secondTransitionWindowMs.toDouble()))
                        .toFloat()
                        .coerceIn(0f, 1f)
                    anyTransitionActive = true
                    workerSnapshots.add(evaluateTrack(track, progress, slotStates, rackCounts, time))
                } else {
                    workerSnapshots.add(evaluateIdleWorker(1, time, isWatchWarning = false))
                }
            } else {
                workerSnapshots.add(evaluateIdleWorker(1, time, isWatchWarning = false))
            }
        }

        // Subtle crisp 1 Hz colon pulse (on for 600ms, dim for 400ms)
        val colonLit = time.millis < 600

        return SceneState(
            time = time,
            layout = layout,
            slotStates = slotStates,
            workers = workerSnapshots,
            colonLit = colonLit,
            rackCounts = rackCounts,
            isTransitionActive = anyTransitionActive,
            minuteTransitionProgress = minuteProgress
        )
    }

    private fun getOrBuildPlan(
        cacheSlot: Boolean,
        fromDigits: List<Int?>,
        toDigits: List<Int?>,
        digitRange: IntRange
    ): CachedPlan {
        val key = "${fromDigits.slice(digitRange)}->${toDigits.slice(digitRange)}"
        val existing = if (cacheSlot) cachedMinutePlan else cachedSecondPlan
        if (existing != null && existing.key == key) return existing

        val jobs = JobPlanner.planForDigits(fromDigits, toDigits, layout, digitRange)
        val jobsByWorker = jobs.groupBy { it.workerId }
        val tracks = LinkedHashMap<Int, WorkerTrack>()

        for ((workerId, workerJobs) in jobsByWorker) {
            tracks[workerId] = buildWorkerTrack(workerId, workerJobs)
        }

        val created = CachedPlan(key, fromDigits, toDigits, tracks)
        if (cacheSlot) cachedMinutePlan = created else cachedSecondPlan = created
        return created
    }

    private fun buildWorkerTrack(workerId: Int, jobs: List<SegmentJob>): WorkerTrack {
        val steps = mutableListOf<TimelineStep>()
        var cursor = layout.idleAnchor(workerId)

        fun appendPath(target: GridPoint, carrying: Boolean) {
            val path = layout.findPath(cursor, target)
            for (i in 0 until path.size - 1) {
                val a = path[i]
                val b = path[i + 1]
                val dx = abs(b.x - a.x)
                val dy = abs(b.y - a.y)
                if (dx == 0 && dy == 0) continue
                val isClimb = dy > 0
                // Climbing ladders takes slightly more effort per pixel than walking
                val speedFactor = if (isClimb) 1.35f else 1.0f
                val carryFactor = if (carrying) 1.15f else 1.0f
                val weight = max(dx, dy).toFloat() * speedFactor * carryFactor
                steps.add(TimelineStep.MoveStep(a, b, isClimb, carrying, weight))
            }
            cursor = target
        }

        for (job in jobs) {
            when (job) {
                is SegmentJob.Move -> {
                    val pickPt = layout.slotAccessPoint(job.fromSlot)
                    val dropPt = layout.slotAccessPoint(job.toSlot)
                    appendPath(pickPt, carrying = false)
                    steps.add(
                        TimelineStep.ActionStep(
                            at = pickPt,
                            action = WorkerAction.PICKUP,
                            slotId = job.fromSlot,
                            rackId = null,
                            isPlace = false,
                            weight = ACTION_WEIGHT
                        )
                    )
                    appendPath(dropPt, carrying = true)
                    steps.add(
                        TimelineStep.ActionStep(
                            at = dropPt,
                            action = WorkerAction.PLACE,
                            slotId = job.toSlot,
                            rackId = null,
                            isPlace = true,
                            weight = ACTION_WEIGHT
                        )
                    )
                }

                is SegmentJob.Discard -> {
                    val pickPt = layout.slotAccessPoint(job.fromSlot)
                    val dropPt = layout.rackAccessPoint(job.rackId)
                    appendPath(pickPt, carrying = false)
                    steps.add(
                        TimelineStep.ActionStep(
                            at = pickPt,
                            action = WorkerAction.PICKUP,
                            slotId = job.fromSlot,
                            rackId = null,
                            isPlace = false,
                            weight = ACTION_WEIGHT
                        )
                    )
                    appendPath(dropPt, carrying = true)
                    steps.add(
                        TimelineStep.ActionStep(
                            at = dropPt,
                            action = WorkerAction.PLACE,
                            slotId = null,
                            rackId = job.rackId,
                            isPlace = true,
                            weight = ACTION_WEIGHT
                        )
                    )
                }

                is SegmentJob.Fetch -> {
                    val pickPt = layout.rackAccessPoint(job.rackId)
                    val dropPt = layout.slotAccessPoint(job.toSlot)
                    appendPath(pickPt, carrying = false)
                    steps.add(
                        TimelineStep.ActionStep(
                            at = pickPt,
                            action = WorkerAction.PICKUP,
                            slotId = null,
                            rackId = job.rackId,
                            isPlace = false,
                            weight = ACTION_WEIGHT
                        )
                    )
                    appendPath(dropPt, carrying = true)
                    steps.add(
                        TimelineStep.ActionStep(
                            at = dropPt,
                            action = WorkerAction.PLACE,
                            slotId = job.toSlot,
                            rackId = null,
                            isPlace = true,
                            weight = ACTION_WEIGHT
                        )
                    )
                }
            }
        }

        // Note: We intentionally finish the normalized timeline right when the LAST bar
        // snaps into place at :00.000! That makes the final click align dramatically with
        // the exact minute rollover. (Worker then walks back to rest during the start of
        // the new minute? Actually, adding a tiny settle or letting the return happen after
        // would leave them at the last digit — OR we include the return walk?
        // Wait: if we finish the last PLACE right at progress = 1.0, at 12:35:00.000 the
        // worker snaps from the last digit back to idleAnchor unless we either:
        //   (a) walk back smoothly during the first 3 seconds of the new minute, OR
        //   (b) place the final bar at ~88% and walk back to idle by 100%, OR
        //   (c) end the last job at 100% and smoothly walk back from lastDropoff -> idleAnchor!
        // Let's do (a) cleanly in evaluateIdleWorker? No, even cleaner & 100% visible:
        // Keep the last PLACE at exact progress = 1.0, and let evaluateIdleWorker walk
        // smoothly back from the previous minute's final dropoff to idleAnchor during
        // the first ~3.5 seconds of the new minute! Zero teleporting AND exact :00.000 snap!)

        val totalWeight = steps.sumOf { it.weight.toDouble() }.toFloat()
        return WorkerTrack(workerId, steps, totalWeight)
    }

    private fun evaluateTrack(
        track: WorkerTrack,
        progress: Float,
        slotStates: MutableMap<SlotId, SlotVisualState>,
        rackCounts: MutableMap<Int, Int>,
        time: WallClockTime
    ): WorkerSnapshot {
        val targetWeight = progress * track.totalWeight
        var accum = 0f
        var lastFacing = Facing.RIGHT

        for (step in track.steps) {
            val stepEnd = accum + step.weight
            if (stepEnd <= targetWeight) {
                // Step already completed -> apply its side effect to slots/rack.
                if (step is TimelineStep.ActionStep) {
                    applyActionEffect(step, slotStates, rackCounts)
                } else if (step is TimelineStep.MoveStep && step.to.x != step.from.x) {
                    lastFacing = if (step.to.x > step.from.x) Facing.RIGHT else Facing.LEFT
                }
                accum = stepEnd
                continue
            }

            // Currently executing this step!
            val localP = if (step.weight > 0f) {
                ((targetWeight - accum) / step.weight).coerceIn(0f, 1f)
            } else {
                1f
            }

            return when (step) {
                is TimelineStep.MoveStep -> {
                    val x = step.from.x + (step.to.x - step.from.x) * localP
                    val y = step.from.y + (step.to.y - step.from.y) * localP
                    val facing = when {
                        step.to.x > step.from.x -> Facing.RIGHT
                        step.to.x < step.from.x -> Facing.LEFT
                        else -> lastFacing
                    }
                    val distTraveled = abs(x - step.from.x) + abs(y - step.from.y)
                    WorkerSnapshot(
                        workerId = track.workerId,
                        x = x,
                        y = y,
                        facing = facing,
                        action = if (step.isClimb) WorkerAction.CLIMB else WorkerAction.WALK,
                        carryingBar = step.carrying,
                        animCycle = distTraveled / 5.0f
                    )
                }

                is TimelineStep.ActionStep -> {
                    // Midway through PICKUP (p >= 0.5), bar leaves slot and enters worker's hands.
                    // At end of PLACE (p >= 0.85), bar snaps into slot and lights up.
                    val carrying = if (step.isPlace) {
                        if (localP >= 0.85f) {
                            applyActionEffect(step, slotStates, rackCounts)
                            false
                        } else {
                            true
                        }
                    } else {
                        if (localP >= 0.5f) {
                            applyActionEffect(step, slotStates, rackCounts)
                            true
                        } else {
                            false
                        }
                    }

                    WorkerSnapshot(
                        workerId = track.workerId,
                        x = step.at.x.toFloat(),
                        y = step.at.y.toFloat(),
                        facing = lastFacing,
                        action = step.action,
                        carryingBar = carrying,
                        animCycle = localP,
                        actionProgress = localP
                    )
                }
            }
        }

        // Progress == 1.0: all steps complete!
        val finalPt = when (val last = track.steps.lastOrNull()) {
            is TimelineStep.MoveStep -> last.to
            is TimelineStep.ActionStep -> last.at
            null -> layout.idleAnchor(track.workerId)
        }
        return WorkerSnapshot(
            workerId = track.workerId,
            x = finalPt.x.toFloat(),
            y = finalPt.y.toFloat(),
            facing = lastFacing,
            action = WorkerAction.IDLE_REST,
            carryingBar = false,
            animCycle = (time.msIntoMinute / 1000f)
        )
    }

    private fun applyActionEffect(
        step: TimelineStep.ActionStep,
        slotStates: MutableMap<SlotId, SlotVisualState>,
        rackCounts: MutableMap<Int, Int>
    ) {
        if (step.slotId != null) {
            slotStates[step.slotId] = if (step.isPlace) {
                SlotVisualState.LIT
            } else {
                SlotVisualState.EMPTY
            }
        }
        if (step.rackId != null) {
            val prev = rackCounts[step.rackId] ?: BASE_RACK_STOCK
            rackCounts[step.rackId] = (if (step.isPlace) prev + 1 else prev - 1).coerceIn(0, MAX_RACK_STOCK)
        }
    }

    private fun evaluateIdleWorker(
        workerId: Int,
        time: WallClockTime,
        isWatchWarning: Boolean
    ): WorkerSnapshot {
        val anchor = layout.idleAnchor(workerId)

        // Smooth return walk right after a minute transition finishes (first 3.5s of the minute)
        if (workerId == 0 && time.msIntoMinute < RETURN_WALK_MS) {
            val prevMin = previousMinute(time)
            val prevDigits = prevMin.formatDigits(config)
            val currDigits = time.formatDigits(config)
            val prevJobs = JobPlanner.planForDigits(prevDigits, currDigits, layout, 0..3)
                .filter { it.workerId == 0 }
            if (prevJobs.isNotEmpty()) {
                val lastDrop = JobPlanner.dropoffPoint(prevJobs.last(), layout)
                if (lastDrop != anchor) {
                    return evaluateReturnWalk(workerId, lastDrop, anchor, time.msIntoMinute.toFloat() / RETURN_WALK_MS)
                }
            }
        }

        val secInMin = time.msIntoMinute / 1000f
        val action = when {
            isWatchWarning -> WorkerAction.IDLE_CHECK_WATCH
            // Sip coffee periodically during relaxed idle!
            workerId == 0 && (time.second in 10..22 || time.second in 32..42) -> WorkerAction.IDLE_COFFEE
            else -> WorkerAction.IDLE_REST
        }
        return WorkerSnapshot(
            workerId = workerId,
            x = anchor.x.toFloat(),
            y = anchor.y.toFloat(),
            facing = Facing.RIGHT,
            action = action,
            carryingBar = false,
            animCycle = secInMin
        )
    }

    private fun evaluateReturnWalk(
        workerId: Int,
        from: GridPoint,
        to: GridPoint,
        progress: Float
    ): WorkerSnapshot {
        val path = layout.findPath(from, to)
        val segs = mutableListOf<Triple<GridPoint, GridPoint, Float>>()
        var total = 0f
        for (i in 0 until path.size - 1) {
            val a = path[i]
            val b = path[i + 1]
            val d = (abs(b.x - a.x) + abs(b.y - a.y)).toFloat()
            if (d > 0f) {
                segs.add(Triple(a, b, d))
                total += d
            }
        }
        if (total <= 0f) {
            return WorkerSnapshot(workerId, to.x.toFloat(), to.y.toFloat(), Facing.RIGHT, WorkerAction.IDLE_REST, false, 0f)
        }
        val target = progress.coerceIn(0f, 1f) * total
        var accum = 0f
        for ((a, b, d) in segs) {
            if (accum + d < target) {
                accum += d
                continue
            }
            val p = ((target - accum) / d).coerceIn(0f, 1f)
            val x = a.x + (b.x - a.x) * p
            val y = a.y + (b.y - a.y) * p
            val isClimb = a.y != b.y
            val facing = if (b.x < a.x) Facing.LEFT else Facing.RIGHT
            return WorkerSnapshot(
                workerId = workerId,
                x = x,
                y = y,
                facing = facing,
                action = if (isClimb) WorkerAction.CLIMB else WorkerAction.WALK,
                carryingBar = false,
                animCycle = (accum + d * p) / 5.0f
            )
        }
        return WorkerSnapshot(workerId, to.x.toFloat(), to.y.toFloat(), Facing.RIGHT, WorkerAction.IDLE_REST, false, 0f)
    }

    private fun previousMinute(time: WallClockTime): WallClockTime {
        val total = (time.hour24 * 60 + time.minute - 1 + 24 * 60) % (24 * 60)
        return WallClockTime(total / 60, total % 60, 0, 0)
    }

    companion object {
        private const val ACTION_WEIGHT = 18f
        private const val RETURN_WALK_MS = 3_500L
        private const val BASE_RACK_STOCK = 4
        private const val MAX_RACK_STOCK = 8
    }
}
