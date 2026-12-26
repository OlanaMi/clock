package com.workerclock.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import com.workerclock.core.Choreographer
import com.workerclock.core.ClockConfig
import com.workerclock.core.ReminderCadence
import com.workerclock.core.ReminderController
import com.workerclock.core.ReminderType
import com.workerclock.core.WallClockTime
import com.workerclock.core.WorkshopLayout
import com.workerclock.render.Palette
import com.workerclock.render.Palettes
import com.workerclock.render.WorkshopRenderer
import java.util.Calendar
import kotlin.math.min

/**
 * Custom Android View that renders the pure-Kotlin 320x180 PixelBuffer onto a Bitmap
 * and blits it using exact integer scaling + nearest-neighbor filtering (zero blur).
 */
class ClockView(context: Context) : View(context) {

    private var config: ClockConfig = ClockConfig()
    private var choreographer: Choreographer = Choreographer(config)
    private val renderer: WorkshopRenderer = WorkshopRenderer()
    private val reminderController = ReminderController()

    private val virtualBitmap: Bitmap = Bitmap.createBitmap(
        WorkshopLayout.VIRTUAL_WIDTH,
        WorkshopLayout.VIRTUAL_HEIGHT,
        Bitmap.Config.ARGB_8888
    )

    private val blitPaint: Paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    private val srcRect = Rect(0, 0, WorkshopLayout.VIRTUAL_WIDTH, WorkshopLayout.VIRTUAL_HEIGHT)
    private val dstRect = Rect()
    private val calendar = Calendar.getInstance()

    var palette: Palette = Palettes.WORKSHOP_DAY
        set(value) {
            field = value
            invalidate()
        }

    var oledShiftEnabled: Boolean = true

    var reminderCadence: ReminderCadence
        get() = reminderController.cadence
        set(value) {
            reminderController.cadence = value
            invalidate()
        }

    var onReminderTriggered: ((ReminderType) -> Unit)? = null

    val hasActiveReminder: Boolean
        get() = reminderController.activeReminder != null

    /** Debug / preview time multiplier (1 = real-time, 10 = 10x, etc.). */
    var timeScale: Int = 1
        set(value) {
            val nowReal = SystemClock.elapsedRealtime()
            val curVirtual = currentVirtualEpochMs(nowReal)
            virtualAnchorEpochMs = curVirtual
            realAnchorMs = nowReal
            field = value.coerceIn(1, 120)
        }

    private var virtualAnchorEpochMs: Long = System.currentTimeMillis()
    private var realAnchorMs: Long = SystemClock.elapsedRealtime()
    private var lastFrameRealtimeMs: Long = SystemClock.elapsedRealtime()
    private var running: Boolean = false

    // Small bounded 8-step integer pixel orbit for OLED burn-in mitigation
    private val burnInOrbit = arrayOf(
        0 to 0, 2 to 0, 2 to 2, 0 to 2,
        -2 to 2, -2 to 0, -2 to -2, 0 to -2
    )

    private val frameRunnable = Runnable {
        if (!running) return@Runnable
        invalidate()
    }

    fun updateConfig(newConfig: ClockConfig) {
        if (newConfig == config) return
        config = newConfig
        choreographer = Choreographer(config)
        reminderController.resetTransient()
        renderer.resetPresentationState()
        invalidate()
    }

    fun getConfig(): ClockConfig = config

    fun triggerReminderPreview(type: ReminderType) {
        val triggered = reminderController.triggerPreview(type, SystemClock.elapsedRealtime())
        onReminderTriggered?.invoke(triggered)
        invalidate()
    }

    fun dismissActiveReminder(): Boolean {
        val consumed = reminderController.dismiss()
        if (consumed) {
            renderer.emitReminderDismissFx()
            invalidate()
        }
        return consumed
    }

    /** Jumps the preview clock to a specific wall-clock time (e.g., 23:59:50) for testing rollovers. */
    fun jumpToWallTime(hour24: Int, minute: Int, second: Int) {
        calendar.timeInMillis = System.currentTimeMillis()
        calendar.set(Calendar.HOUR_OF_DAY, hour24)
        calendar.set(Calendar.MINUTE, minute)
        calendar.set(Calendar.SECOND, second)
        calendar.set(Calendar.MILLISECOND, 0)
        virtualAnchorEpochMs = calendar.timeInMillis
        realAnchorMs = SystemClock.elapsedRealtime()
        reminderController.resetTransient()
        renderer.resetPresentationState()
        invalidate()
    }

    /** Resyncs back to live system clock at 1x speed. */
    fun syncToRealTime() {
        timeScale = 1
        virtualAnchorEpochMs = System.currentTimeMillis()
        realAnchorMs = SystemClock.elapsedRealtime()
        reminderController.resetTransient()
        renderer.resetPresentationState()
        invalidate()
    }

    fun startClock() {
        if (running) return
        running = true
        lastFrameRealtimeMs = SystemClock.elapsedRealtime()
        removeCallbacks(frameRunnable)
        post(frameRunnable)
    }

    fun stopClock() {
        running = false
        removeCallbacks(frameRunnable)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startClock()
    }

    override fun onDetachedFromWindow() {
        stopClock()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val nowReal = SystemClock.elapsedRealtime()
        val dtSec = ((nowReal - lastFrameRealtimeMs).coerceIn(1L, 250L)) / 1000f
        lastFrameRealtimeMs = nowReal

        val wallTime = currentWallClockTime(nowReal)
        val triggered = reminderController.update(wallTime, nowReal)
        if (triggered != null) {
            onReminderTriggered?.invoke(triggered)
        }
        val activeReminderType = reminderController.activeReminder?.type

        val scene = choreographer.evaluate(wallTime)
        renderer.render(scene, palette, dtSec, activeReminderType)

        // Upload integer pixel buffer into reusable 320x180 Bitmap (zero allocations)
        virtualBitmap.setPixels(
            renderer.buffer.pixels,
            0,
            WorkshopLayout.VIRTUAL_WIDTH,
            0,
            0,
            WorkshopLayout.VIRTUAL_WIDTH,
            WorkshopLayout.VIRTUAL_HEIGHT
        )

        // Pure black letterbox background (ideal for OLED panels)
        canvas.drawColor(Color.BLACK)

        val scale = min(
            width / WorkshopLayout.VIRTUAL_WIDTH,
            height / WorkshopLayout.VIRTUAL_HEIGHT
        ).coerceAtLeast(1)

        val dstW = WorkshopLayout.VIRTUAL_WIDTH * scale
        val dstH = WorkshopLayout.VIRTUAL_HEIGHT * scale

        var shiftX = 0
        var shiftY = 0
        if (oledShiftEnabled) {
            // Advance burn-in orbit every 3 minutes
            val orbitIdx = ((nowReal / 180_000L) % burnInOrbit.size).toInt()
            val (ox, oy) = burnInOrbit[orbitIdx]
            val maxMarginX = ((width - dstW) / 2).coerceAtLeast(0)
            val maxMarginY = ((height - dstH) / 2).coerceAtLeast(0)
            // Keep pixel-grid sharp even when shifting by physical pixels
            shiftX = ox.coerceIn(-maxMarginX, maxMarginX)
            shiftY = oy.coerceIn(-maxMarginY, maxMarginY)
        }

        val left = (width - dstW) / 2 + shiftX
        val top = (height - dstH) / 2 + shiftY
        dstRect.set(left, top, left + dstW, top + dstH)

        canvas.drawBitmap(virtualBitmap, srcRect, dstRect, blitPaint)

        // Adaptive frame rate: 24 FPS while active/ambient/particles, 12 FPS while quiet idle
        if (running) {
            val active = scene.isTransitionActive ||
                activeReminderType != null ||
                renderer.particles.particleCount > 0 ||
                renderer.ambient.activeEvents.isNotEmpty() ||
                timeScale > 1
            val delayMs = if (active) ACTIVE_FRAME_MS else IDLE_FRAME_MS
            removeCallbacks(frameRunnable)
            postDelayed(frameRunnable, delayMs)
        }
    }

    private fun currentVirtualEpochMs(nowReal: Long): Long {
        if (timeScale == 1 && virtualAnchorEpochMs == realAnchorMs) {
            return System.currentTimeMillis()
        }
        return if (timeScale == 1) {
            val elapsed = nowReal - realAnchorMs
            virtualAnchorEpochMs + elapsed
        } else {
            val elapsed = (nowReal - realAnchorMs) * timeScale
            virtualAnchorEpochMs + elapsed
        }
    }

    private fun currentWallClockTime(nowReal: Long): WallClockTime {
        val epochMs = currentVirtualEpochMs(nowReal)
        calendar.timeInMillis = epochMs
        return WallClockTime(
            hour24 = calendar.get(Calendar.HOUR_OF_DAY),
            minute = calendar.get(Calendar.MINUTE),
            second = calendar.get(Calendar.SECOND),
            millis = calendar.get(Calendar.MILLISECOND)
        )
    }

    companion object {
        private const val ACTIVE_FRAME_MS = 41L // ~24 FPS crisp pixel motion
        private const val IDLE_FRAME_MS = 83L   // ~12 FPS cool idle power profile
    }
}
