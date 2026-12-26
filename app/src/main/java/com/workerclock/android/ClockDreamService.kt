package com.workerclock.android

import android.content.Context
import android.service.dreams.DreamService
import com.workerclock.core.ClockConfig
import com.workerclock.core.ClockGranularity
import com.workerclock.core.HourFormat
import com.workerclock.core.ReminderCadence
import com.workerclock.render.Palettes

/**
 * Android Screensaver (Daydream / DreamService, API 17+).
 * Automatically launches the Worker Clock when the phone is docked or charging.
 */
class ClockDreamService : DreamService() {

    private var clockView: ClockView? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true

        val prefs = getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val is24h = prefs.getBoolean(MainActivity.KEY_24H, true)
        val showSeconds = prefs.getBoolean(MainActivity.KEY_SHOW_SECONDS, false)
        val paletteId = prefs.getString(MainActivity.KEY_PALETTE, Palettes.WORKSHOP_DAY.id)
            ?: Palettes.WORKSHOP_DAY.id
        val chimeEnabled = prefs.getBoolean(MainActivity.KEY_CHIME_ENABLED, true)
        val cadence = ReminderCadence.parse(prefs.getString(MainActivity.KEY_REMINDER_CADENCE, ""))

        val view = ClockView(this).apply {
            updateConfig(
                ClockConfig(
                    granularity = if (showSeconds) ClockGranularity.SECOND else ClockGranularity.MINUTE,
                    hourFormat = if (is24h) HourFormat.H24 else HourFormat.H12
                )
            )
            palette = Palettes.byId(paletteId)
            reminderCadence = cadence
            onReminderTriggered = { type ->
                if (chimeEnabled) ReminderChime.play(this@ClockDreamService, type)
            }
        }
        clockView = view
        setContentView(view)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        clockView?.startClock()
    }

    override fun onDreamingStopped() {
        clockView?.stopClock()
        super.onDreamingStopped()
    }
}
