package com.workerclock.core

/**
 * Built-in desk-clock reminder types.
 */
enum class ReminderType(val code: Char, val displayName: String) {
    WATER('W', "Water"),
    MOVE('M', "Move");

    companion object {
        fun fromCode(code: Char): ReminderType? =
            values().firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}

/**
 * Quiet-hours gate controlling when cadence reminders are allowed to trigger.
 */
enum class ActiveWindow(
    val id: String,
    val label: String,
    val startMinute: Int,
    val endMinute: Int
) {
    WORK_8_18("work_8_18", "08–18", 8 * 60, 18 * 60),
    DAY_8_21("day_8_21", "08–21", 8 * 60, 21 * 60),
    ALWAYS("always", "Always", 0, 24 * 60 - 1);

    fun next(): ActiveWindow {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(id: String?): ActiveWindow =
            values().firstOrNull { it.id == id } ?: WORK_8_18
    }
}

/**
 * Simple interval-based cadence configuration for Water and Move reminders.
 */
data class ReminderCadence(
    val waterIntervalMin: Int = 0,
    val moveIntervalMin: Int = 0,
    val window: ActiveWindow = ActiveWindow.WORK_8_18
) {
    fun cycleWater(): ReminderCadence = copy(waterIntervalMin = nextInterval(waterIntervalMin))

    fun cycleMove(): ReminderCadence = copy(moveIntervalMin = nextInterval(moveIntervalMin))

    fun cycleWindow(): ReminderCadence = copy(window = window.next())

    /**
     * Staggers Move relative to Water so common pairings (e.g. 60/60, 30/30, 30/60)
     * alternate cleanly instead of colliding on the same minute.
     */
    fun movePhaseOffsetMin(): Int {
        if (moveIntervalMin <= 0 || waterIntervalMin <= 0) return 0
        val half = moveIntervalMin / 2
        return if (half > 0 && half % waterIntervalMin != 0) {
            half
        } else {
            15.coerceAtMost(moveIntervalMin / 2)
        }
    }

    /**
     * Returns which reminder should trigger at [minuteOfDay] (0..1439), or null if none.
     */
    fun dueReminderAt(minuteOfDay: Int): ReminderType? {
        if (minuteOfDay !in window.startMinute..window.endMinute) return null
        val elapsed = minuteOfDay - window.startMinute
        val waterDue = waterIntervalMin > 0 && elapsed % waterIntervalMin == 0
        val moveOffset = movePhaseOffsetMin()
        val moveDue = moveIntervalMin > 0 &&
            elapsed >= moveOffset &&
            (elapsed - moveOffset) % moveIntervalMin == 0

        return when {
            waterDue && moveDue -> if (moveIntervalMin > waterIntervalMin) ReminderType.MOVE else ReminderType.WATER
            waterDue -> ReminderType.WATER
            moveDue -> ReminderType.MOVE
            else -> null
        }
    }

    fun serialize(): String = "$waterIntervalMin,$moveIntervalMin,${window.id}"

    companion object {
        val INTERVAL_OPTIONS = listOf(0, 30, 45, 60, 90)
        val OFF = ReminderCadence()

        fun formatInterval(prefix: String, minutes: Int): String =
            if (minutes <= 0) "$prefix: Off" else "$prefix: ${minutes}m"

        private fun nextInterval(current: Int): Int {
            val idx = INTERVAL_OPTIONS.indexOf(current)
            return if (idx < 0) INTERVAL_OPTIONS[1] else INTERVAL_OPTIONS[(idx + 1) % INTERVAL_OPTIONS.size]
        }

        private fun sanitizeInterval(value: Int?): Int =
            if (value != null && value in INTERVAL_OPTIONS) value else 0

        fun parse(raw: String?): ReminderCadence {
            if (raw.isNullOrBlank()) return OFF
            val parts = raw.split(',')
            if (parts.size != 3) return OFF
            val water = sanitizeInterval(parts[0].trim().toIntOrNull())
            val move = sanitizeInterval(parts[1].trim().toIntOrNull())
            val window = ActiveWindow.fromId(parts[2].trim())
            return ReminderCadence(water, move, window)
        }
    }
}

data class ActiveReminder(
    val type: ReminderType,
    val triggerMinuteOfDay: Int,
    val isPreview: Boolean = false
)

/**
 * Pure-Kotlin state machine managing reminder triggers, tap-to-dismiss, and auto-expiry.
 */
class ReminderController(val autoExpireMs: Long = DEFAULT_AUTO_EXPIRE_MS) {

    var cadence: ReminderCadence = ReminderCadence.OFF
        set(value) {
            field = value
            val active = activeReminder
            if (active != null && !active.isPreview) {
                val stillEnabled = when (active.type) {
                    ReminderType.WATER -> value.waterIntervalMin > 0
                    ReminderType.MOVE -> value.moveIntervalMin > 0
                }
                if (!stillEnabled) {
                    activeReminder = null
                }
            }
        }

    var activeReminder: ActiveReminder? = null
        private set

    private var lastTriggeredMinuteOfDay: Int = -1
    private var triggerRealtimeMs: Long = 0L

    /**
     * Evaluates the wall clock against [cadence] and handles auto-expiry.
     * Returns the [ReminderType] if a new reminder just triggered on this call, or null otherwise.
     */
    fun update(time: WallClockTime, nowRealtimeMs: Long): ReminderType? {
        val current = activeReminder
        if (current != null && nowRealtimeMs - triggerRealtimeMs >= autoExpireMs) {
            activeReminder = null
        }

        val minuteOfDay = time.hour24 * 60 + time.minute
        if (minuteOfDay != lastTriggeredMinuteOfDay) {
            val dueType = cadence.dueReminderAt(minuteOfDay)
            if (dueType != null) {
                activeReminder = ActiveReminder(
                    type = dueType,
                    triggerMinuteOfDay = minuteOfDay,
                    isPreview = false
                )
                lastTriggeredMinuteOfDay = minuteOfDay
                triggerRealtimeMs = nowRealtimeMs
                return dueType
            } else {
                lastTriggeredMinuteOfDay = -1
            }
        }
        return null
    }

    /** Activates a preview reminder immediately (subject to auto-expire & tap-to-dismiss). */
    fun triggerPreview(type: ReminderType, nowRealtimeMs: Long): ReminderType {
        activeReminder = ActiveReminder(
            type = type,
            triggerMinuteOfDay = -1,
            isPreview = true
        )
        triggerRealtimeMs = nowRealtimeMs
        return type
    }

    /** Dismisses the active reminder without allowing the same minute to re-trigger. */
    fun dismiss(): Boolean {
        if (activeReminder == null) return false
        activeReminder = null
        return true
    }

    /** Clears transient active/trigger state while preserving [cadence]. */
    fun resetTransient() {
        activeReminder = null
        lastTriggeredMinuteOfDay = -1
        triggerRealtimeMs = 0L
    }

    companion object {
        const val DEFAULT_AUTO_EXPIRE_MS = 180_000L // 3 minutes
    }
}
