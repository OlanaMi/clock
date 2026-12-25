package com.workerclock.core

enum class SlotVisualState {
    EMPTY,
    LIT
}

enum class Facing {
    LEFT,
    RIGHT
}

enum class WorkerAction {
    IDLE_REST,
    IDLE_COFFEE,
    IDLE_CHECK_WATCH,
    WALK,
    CLIMB,
    PICKUP,
    PLACE
}

/**
 * Render-agnostic snapshot of a single worker at an exact point in time.
 */
data class WorkerSnapshot(
    val workerId: Int,
    /** Worker feet position in virtual pixel coordinates (rounded to int at render time). */
    val x: Float,
    val y: Float,
    val facing: Facing,
    val action: WorkerAction,
    val carryingBar: Boolean,
    /** Continuous cycle counter used by the presentation layer to select walk/climb/idle frames. */
    val animCycle: Float,
    /** 0..1 progress within a PICKUP or PLACE action, if active. */
    val actionProgress: Float = 0f
)

/**
 * Render-agnostic snapshot of the entire clock scene at an exact wall-clock instant.
 * The presentation/animation layer consumes this purely to draw pixels and spawn FX.
 */
data class SceneState(
    val time: WallClockTime,
    val layout: WorkshopLayout,
    val slotStates: Map<SlotId, SlotVisualState>,
    val workers: List<WorkerSnapshot>,
    val colonLit: Boolean,
    /** Number of spare bars currently resting on each rack (for visual fullness). */
    val rackCounts: Map<Int, Int>,
    /** True whenever at least one worker is actively executing a transition. */
    val isTransitionActive: Boolean,
    /** 0..1 progress of the primary minute transition (0 when idle). */
    val minuteTransitionProgress: Float
)
