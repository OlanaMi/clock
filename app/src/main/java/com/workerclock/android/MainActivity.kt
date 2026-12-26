package com.workerclock.android

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.workerclock.core.AutoDimController
import com.workerclock.core.ClockConfig
import com.workerclock.core.ClockGranularity
import com.workerclock.core.HourFormat
import com.workerclock.core.ReminderCadence
import com.workerclock.core.ReminderType
import com.workerclock.render.Palette
import com.workerclock.render.Palettes

/**
 * Fullscreen always-on desk-clock Activity (minSdk 21, zero AndroidX dependencies).
 *
 * Features:
 * - Keeps screen awake & hides system bars (immersive sticky fullscreen)
 * - Auto-dims screen brightness using the ambient light sensor (if present)
 * - Tap anywhere to reveal minimal control strip (auto-hides after 6 seconds)
 */
class MainActivity : Activity(), SensorEventListener {

    private lateinit var clockView: ClockView
    private lateinit var controlBarContainer: HorizontalScrollView
    private lateinit var controlBar: LinearLayout
    private lateinit var cadencePanelContainer: HorizontalScrollView
    private lateinit var cadenceBar: LinearLayout
    private lateinit var hourFormatBtn: Button
    private lateinit var granularityBtn: Button
    private lateinit var themeBtn: Button
    private lateinit var dimBtn: Button
    private lateinit var remindersBtn: Button
    private lateinit var previewBtn: Button
    private lateinit var speedBtn: Button
    private lateinit var backBtn: Button
    private lateinit var waterBtn: Button
    private lateinit var moveBtn: Button
    private lateinit var windowBtn: Button
    private lateinit var chimeBtn: Button
    private lateinit var prefs: SharedPreferences

    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null
    private var autoDimEnabled: Boolean = true
    private var chimeEnabled: Boolean = true
    private var reminderCadence: ReminderCadence = ReminderCadence.OFF
    private val autoDimController = AutoDimController()
    private var dimRampScheduled: Boolean = false
    private var paletteIndex: Int = 0
    private var is24Hour: Boolean = true
    private var showSeconds: Boolean = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideControlsRunnable = Runnable {
        controlBarContainer.visibility = View.GONE
        cadencePanelContainer.visibility = View.GONE
        enterFullscreen()
    }
    private val dimRampRunnable = object : Runnable {
        override fun run() {
            dimRampScheduled = false
            if (!autoDimEnabled) return
            autoDimController.step(SystemClock.elapsedRealtime())?.let { applyWindowBrightness(it) }
            if (!autoDimController.isSettled()) {
                scheduleDimRamp()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        loadPreferences()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        clockView = ClockView(this).apply {
            updateConfig(buildConfig())
            palette = Palettes.ALL[paletteIndex]
            reminderCadence = this@MainActivity.reminderCadence
            onReminderTriggered = { type ->
                if (chimeEnabled) ReminderChime.play(this@MainActivity, type)
            }
            setOnClickListener {
                when {
                    controlBarContainer.visibility == View.VISIBLE ||
                        cadencePanelContainer.visibility == View.VISIBLE -> hideAllControls()
                    dismissActiveReminder() -> enterFullscreen()
                    else -> showMainControls()
                }
            }
        }
        root.addView(
            clockView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        controlBar = buildControlBar()
        controlBarContainer = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(controlBar)
        }
        root.addView(
            controlBarContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = dp(16)
            }
        )

        cadenceBar = buildCadencePanel()
        cadencePanelContainer = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(cadenceBar)
        }
        root.addView(
            cadencePanelContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = dp(16)
            }
        )

        refreshAllControlStyles()
        setContentView(root)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

        enterFullscreen()
    }

    override fun onResume() {
        super.onResume()
        enterFullscreen()
        clockView.startClock()
        if (autoDimEnabled && lightSensor != null) {
            autoDimController.reset()
            sensorManager?.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
        } else {
            clearWindowBrightness()
        }
    }

    override fun onPause() {
        super.onPause()
        clockView.stopClock()
        stopDimRamp()
        sensorManager?.unregisterListener(this)
        uiHandler.removeCallbacks(hideControlsRunnable)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterFullscreen()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!autoDimEnabled || event.sensor.type != Sensor.TYPE_LIGHT) return
        val lux = event.values.firstOrNull() ?: return
        autoDimController.onLuxSample(lux, SystemClock.elapsedRealtime())?.let {
            applyWindowBrightness(it)
        }
        if (!autoDimController.isSettled()) {
            scheduleDimRamp()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun scheduleDimRamp() {
        if (dimRampScheduled) return
        dimRampScheduled = true
        uiHandler.postDelayed(dimRampRunnable, DIM_RAMP_INTERVAL_MS)
    }

    private fun stopDimRamp() {
        dimRampScheduled = false
        uiHandler.removeCallbacks(dimRampRunnable)
    }

    private fun applyWindowBrightness(brightness: Float) {
        val params = window.attributes
        if (params.screenBrightness != brightness) {
            params.screenBrightness = brightness
            window.attributes = params
        }
    }

    private fun clearWindowBrightness() {
        val params = window.attributes
        if (params.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = params
        }
    }

    private fun setAutoDimEnabled(enabled: Boolean) {
        autoDimEnabled = enabled
        savePreferences()
        stopDimRamp()
        autoDimController.reset()
        if (enabled && lightSensor != null) {
            sensorManager?.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
        } else {
            sensorManager?.unregisterListener(this)
            clearWindowBrightness()
        }
    }

    private fun showMainControls() {
        cadencePanelContainer.visibility = View.GONE
        refreshAllControlStyles()
        controlBarContainer.visibility = View.VISIBLE
        scheduleHideControls()
    }

    private fun hideAllControls() {
        uiHandler.removeCallbacks(hideControlsRunnable)
        controlBarContainer.visibility = View.GONE
        cadencePanelContainer.visibility = View.GONE
        enterFullscreen()
    }

    private fun showCadencePanel() {
        controlBarContainer.visibility = View.GONE
        refreshAllControlStyles()
        cadencePanelContainer.visibility = View.VISIBLE
        scheduleHideControls()
    }

    private fun returnToMainControls() {
        cadencePanelContainer.visibility = View.GONE
        refreshAllControlStyles()
        controlBarContainer.visibility = View.VISIBLE
        scheduleHideControls()
    }

    private fun scheduleHideControls() {
        uiHandler.removeCallbacks(hideControlsRunnable)
        uiHandler.postDelayed(hideControlsRunnable, 6_000L)
    }

    private fun buildControlBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        fun makeBtn(label: String, onClick: (Button) -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 12f
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                layoutParams = lp
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener {
                    onClick(this)
                    scheduleHideControls()
                }
            }
        }

        hourFormatBtn = makeBtn(if (is24Hour) "24H" else "12H") { btn ->
            is24Hour = !is24Hour
            btn.text = if (is24Hour) "24H" else "12H"
            savePreferences()
            clockView.updateConfig(buildConfig())
        }
        bar.addView(hourFormatBtn)

        granularityBtn = makeBtn(if (showSeconds) "HH:MM:SS" else "HH:MM") { btn ->
            showSeconds = !showSeconds
            btn.text = if (showSeconds) "HH:MM:SS" else "HH:MM"
            savePreferences()
            clockView.updateConfig(buildConfig())
        }
        bar.addView(granularityBtn)

        themeBtn = makeBtn(Palettes.ALL[paletteIndex].displayName) { btn ->
            paletteIndex = (paletteIndex + 1) % Palettes.ALL.size
            val next = Palettes.ALL[paletteIndex]
            btn.text = next.displayName
            savePreferences()
            clockView.palette = next
            refreshAllControlStyles()
        }
        bar.addView(themeBtn)

        dimBtn = makeBtn(if (autoDimEnabled) "Dim: ON" else "Dim: OFF") { btn ->
            setAutoDimEnabled(!autoDimEnabled)
            btn.text = if (autoDimEnabled) "Dim: ON" else "Dim: OFF"
            refreshAllControlStyles()
        }
        bar.addView(dimBtn)

        remindersBtn = makeBtn("Reminders") {
            showCadencePanel()
        }
        bar.addView(remindersBtn)

        previewBtn = makeBtn("Preview 23:59") {
            clockView.timeScale = 1
            speedBtn.text = "1x"
            clockView.jumpToWallTime(23, 59, 49)
            refreshAllControlStyles()
        }
        bar.addView(previewBtn)

        speedBtn = makeBtn("1x") { btn ->
            clockView.timeScale = when (clockView.timeScale) {
                1 -> 6
                6 -> 20
                else -> 1
            }
            if (clockView.timeScale == 1) {
                clockView.syncToRealTime()
            }
            btn.text = "${clockView.timeScale}x"
            refreshAllControlStyles()
        }
        bar.addView(speedBtn)

        return bar
    }

    private fun buildCadencePanel(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            isClickable = true
        }

        fun makeBtn(label: String, onClick: () -> Unit): Button = Button(this).apply {
            text = label
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener {
                onClick()
                scheduleHideControls()
            }
        }

        backBtn = makeBtn("←") {
            returnToMainControls()
        }
        waterBtn = makeBtn("") {
            reminderCadence = reminderCadence.cycleWater()
            clockView.reminderCadence = reminderCadence
            savePreferences()
            refreshAllControlStyles()
        }
        moveBtn = makeBtn("") {
            reminderCadence = reminderCadence.cycleMove()
            clockView.reminderCadence = reminderCadence
            savePreferences()
            refreshAllControlStyles()
        }
        windowBtn = makeBtn("") {
            reminderCadence = reminderCadence.cycleWindow()
            clockView.reminderCadence = reminderCadence
            savePreferences()
            refreshAllControlStyles()
        }
        chimeBtn = makeBtn("") {
            chimeEnabled = !chimeEnabled
            savePreferences()
            refreshAllControlStyles()
            if (chimeEnabled) ReminderChime.play(this, ReminderType.WATER)
        }

        row.addView(backBtn)
        row.addView(waterBtn)
        row.addView(moveBtn)
        row.addView(windowBtn)
        row.addView(chimeBtn)

        return row
    }

    private fun refreshAllControlStyles() {
        val palette = Palettes.ALL[paletteIndex]
        val waterActive = reminderCadence.waterIntervalMin > 0
        val moveActive = reminderCadence.moveIntervalMin > 0
        val anyReminderActive = waterActive || moveActive

        styleTray(controlBar, palette)
        styleTray(cadenceBar, palette)

        styleActionButton(hourFormatBtn, palette)
        styleActionButton(granularityBtn, palette)
        styleActionButton(themeBtn, palette)
        styleActionButton(previewBtn, palette)
        styleActionButton(speedBtn, palette, highlighted = clockView.timeScale > 1)
        styleActionButton(backBtn, palette)

        styleToggleButton(dimBtn, palette, active = autoDimEnabled, activeStrokeSlot = Palettes.BAR_CORE, enabled = true)
        styleToggleButton(remindersBtn, palette, active = anyReminderActive, activeStrokeSlot = Palettes.BAR_CORE, enabled = true)

        waterBtn.text = ReminderCadence.formatInterval("Water", reminderCadence.waterIntervalMin)
        styleToggleButton(waterBtn, palette, active = waterActive, activeStrokeSlot = Palettes.ACCENT_WATER, enabled = true)

        moveBtn.text = ReminderCadence.formatInterval("Move", reminderCadence.moveIntervalMin)
        styleToggleButton(moveBtn, palette, active = moveActive, activeStrokeSlot = Palettes.ACCENT_MOVE, enabled = true)

        windowBtn.text = reminderCadence.window.label
        windowBtn.isEnabled = anyReminderActive
        styleToggleButton(windowBtn, palette, active = anyReminderActive, activeStrokeSlot = Palettes.BAR_CORE, enabled = anyReminderActive)

        chimeBtn.text = if (chimeEnabled) "Chime: ON" else "Chime: OFF"
        chimeBtn.isEnabled = anyReminderActive
        styleToggleButton(
            chimeBtn,
            palette,
            active = anyReminderActive && chimeEnabled,
            activeStrokeSlot = Palettes.BAR_CORE,
            enabled = anyReminderActive
        )
    }

    private fun styleTray(tray: LinearLayout, palette: Palette) {
        tray.background = GradientDrawable().apply {
            setColor(withAlpha(palette.colorAt(Palettes.BG_WALL), 232))
            setStroke(dp(1), palette.colorAt(Palettes.STEEL_MID))
            cornerRadius = dp(8).toFloat()
        }
    }

    private fun styleActionButton(btn: Button, palette: Palette, highlighted: Boolean = false) {
        btn.setTextColor(palette.colorAt(Palettes.BAR_HIGHLIGHT))
        btn.alpha = 1f
        btn.background = GradientDrawable().apply {
            setColor(palette.colorAt(Palettes.STEEL_DARK))
            setStroke(
                dp(if (highlighted) 2 else 1),
                palette.colorAt(if (highlighted) Palettes.BAR_CORE else Palettes.STEEL_MID)
            )
            cornerRadius = dp(6).toFloat()
        }
    }

    private fun styleToggleButton(
        btn: Button,
        palette: Palette,
        active: Boolean,
        activeStrokeSlot: Int,
        enabled: Boolean
    ) {
        val (fill, stroke, strokeWidthDp, textColor, alpha) = when {
            !enabled -> ButtonStyle(
                fill = palette.colorAt(Palettes.BG_WALL),
                stroke = palette.colorAt(Palettes.SOCKET_FILL),
                strokeWidthDp = 1,
                textColor = palette.colorAt(Palettes.STEEL_MID),
                alpha = 0.50f
            )
            active -> ButtonStyle(
                fill = palette.colorAt(Palettes.STEEL_DARK),
                stroke = palette.colorAt(activeStrokeSlot),
                strokeWidthDp = 2,
                textColor = palette.colorAt(Palettes.BAR_HIGHLIGHT),
                alpha = 1f
            )
            else -> ButtonStyle(
                fill = palette.colorAt(Palettes.SOCKET_FILL),
                stroke = palette.colorAt(Palettes.SOCKET_BORDER),
                strokeWidthDp = 1,
                textColor = palette.colorAt(Palettes.STEEL_LIGHT),
                alpha = 1f
            )
        }
        btn.setTextColor(textColor)
        btn.alpha = alpha
        btn.background = GradientDrawable().apply {
            setColor(fill)
            setStroke(dp(strokeWidthDp), stroke)
            cornerRadius = dp(6).toFloat()
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    private data class ButtonStyle(
        val fill: Int,
        val stroke: Int,
        val strokeWidthDp: Int,
        val textColor: Int,
        val alpha: Float
    )

    private fun buildConfig(): ClockConfig = ClockConfig(
        granularity = if (showSeconds) ClockGranularity.SECOND else ClockGranularity.MINUTE,
        hourFormat = if (is24Hour) HourFormat.H24 else HourFormat.H12
    )

    private fun loadPreferences() {
        is24Hour = prefs.getBoolean(KEY_24H, true)
        showSeconds = prefs.getBoolean(KEY_SHOW_SECONDS, false)
        autoDimEnabled = prefs.getBoolean(KEY_AUTO_DIM, true)
        chimeEnabled = prefs.getBoolean(KEY_CHIME_ENABLED, true)
        reminderCadence = ReminderCadence.parse(prefs.getString(KEY_REMINDER_CADENCE, ""))
        val savedPaletteId = prefs.getString(KEY_PALETTE, Palettes.WORKSHOP_DAY.id)
        paletteIndex = Palettes.ALL.indexOfFirst { it.id == savedPaletteId }.coerceAtLeast(0)
    }

    private fun savePreferences() {
        prefs.edit()
            .putBoolean(KEY_24H, is24Hour)
            .putBoolean(KEY_SHOW_SECONDS, showSeconds)
            .putBoolean(KEY_AUTO_DIM, autoDimEnabled)
            .putBoolean(KEY_CHIME_ENABLED, chimeEnabled)
            .putString(KEY_REMINDER_CADENCE, reminderCadence.serialize())
            .putString(KEY_PALETTE, Palettes.ALL[paletteIndex].id)
            .apply()
    }

    @Suppress("DEPRECATION")
    private fun enterFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val PREFS_NAME = "worker_clock_prefs"
        const val KEY_24H = "is_24h"
        const val KEY_SHOW_SECONDS = "show_seconds"
        const val KEY_AUTO_DIM = "auto_dim"
        const val KEY_PALETTE = "palette_id"
        const val KEY_CHIME_ENABLED = "chime_enabled"
        const val KEY_REMINDER_CADENCE = "reminder_cadence"
        private const val DIM_RAMP_INTERVAL_MS = 100L
    }
}
