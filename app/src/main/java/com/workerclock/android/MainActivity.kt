package com.workerclock.android

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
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
import android.widget.LinearLayout
import com.workerclock.core.AutoDimController
import com.workerclock.core.ClockConfig
import com.workerclock.core.ClockGranularity
import com.workerclock.core.HourFormat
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
    private lateinit var controlBar: LinearLayout
    private lateinit var prefs: SharedPreferences

    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null
    private var autoDimEnabled: Boolean = true
    private val autoDimController = AutoDimController()
    private var dimRampScheduled: Boolean = false
    private var paletteIndex: Int = 0
    private var is24Hour: Boolean = true
    private var showSeconds: Boolean = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideControlsRunnable = Runnable {
        controlBar.visibility = View.GONE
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
            setOnClickListener { toggleControls() }
        }
        root.addView(
            clockView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        controlBar = buildControlBar()
        root.addView(
            controlBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = dp(16)
            }
        )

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

    private fun toggleControls() {
        if (controlBar.visibility == View.VISIBLE) {
            controlBar.visibility = View.GONE
            uiHandler.removeCallbacks(hideControlsRunnable)
            enterFullscreen()
        } else {
            controlBar.visibility = View.VISIBLE
            scheduleHideControls()
        }
    }

    private fun scheduleHideControls() {
        uiHandler.removeCallbacks(hideControlsRunnable)
        uiHandler.postDelayed(hideControlsRunnable, 6_000L)
    }

    private fun buildControlBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(215, 16, 19, 29))
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }

        fun makeBtn(label: String, onClick: (Button) -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.rgb(42, 48, 66))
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

        bar.addView(makeBtn(if (is24Hour) "24H" else "12H") { btn ->
            is24Hour = !is24Hour
            btn.text = if (is24Hour) "24H" else "12H"
            savePreferences()
            clockView.updateConfig(buildConfig())
        })

        bar.addView(makeBtn(if (showSeconds) "HH:MM:SS" else "HH:MM") { btn ->
            showSeconds = !showSeconds
            btn.text = if (showSeconds) "HH:MM:SS" else "HH:MM"
            savePreferences()
            clockView.updateConfig(buildConfig())
        })

        bar.addView(makeBtn(Palettes.ALL[paletteIndex].displayName) { btn ->
            paletteIndex = (paletteIndex + 1) % Palettes.ALL.size
            val next = Palettes.ALL[paletteIndex]
            btn.text = next.displayName
            savePreferences()
            clockView.palette = next
        })

        bar.addView(makeBtn(if (autoDimEnabled) "Dim: ON" else "Dim: OFF") { btn ->
            setAutoDimEnabled(!autoDimEnabled)
            btn.text = if (autoDimEnabled) "Dim: ON" else "Dim: OFF"
        })

        bar.addView(makeBtn("Preview 23:59") {
            clockView.timeScale = 1
            clockView.jumpToWallTime(23, 59, 49)
        })

        bar.addView(makeBtn("1x") { btn ->
            clockView.timeScale = when (clockView.timeScale) {
                1 -> 6
                6 -> 20
                else -> 1
            }
            if (clockView.timeScale == 1) {
                clockView.syncToRealTime()
            }
            btn.text = "${clockView.timeScale}x"
        })

        return bar
    }

    private fun buildConfig(): ClockConfig = ClockConfig(
        granularity = if (showSeconds) ClockGranularity.SECOND else ClockGranularity.MINUTE,
        hourFormat = if (is24Hour) HourFormat.H24 else HourFormat.H12
    )

    private fun loadPreferences() {
        is24Hour = prefs.getBoolean(KEY_24H, true)
        showSeconds = prefs.getBoolean(KEY_SHOW_SECONDS, false)
        autoDimEnabled = prefs.getBoolean(KEY_AUTO_DIM, true)
        val savedPaletteId = prefs.getString(KEY_PALETTE, Palettes.WORKSHOP_DAY.id)
        paletteIndex = Palettes.ALL.indexOfFirst { it.id == savedPaletteId }.coerceAtLeast(0)
    }

    private fun savePreferences() {
        prefs.edit()
            .putBoolean(KEY_24H, is24Hour)
            .putBoolean(KEY_SHOW_SECONDS, showSeconds)
            .putBoolean(KEY_AUTO_DIM, autoDimEnabled)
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
        private const val DIM_RAMP_INTERVAL_MS = 100L
    }
}
