package com.workerclock.android

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper

/**
 * Zero-asset gentle reminder chime using Android's built-in [ToneGenerator].
 */
object ReminderChime {
    private const val TONE_VOLUME = 45
    private const val TONE_DURATION_MS = 220
    private const val RELEASE_DELAY_MS = 450L

    private val handler = Handler(Looper.getMainLooper())

    fun play(context: Context) {
        try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audio != null && audio.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                return
            }
            val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, TONE_VOLUME)
            generator.startTone(ToneGenerator.TONE_PROP_BEEP2, TONE_DURATION_MS)
            handler.postDelayed({
                try {
                    generator.release()
                } catch (_: Throwable) {
                    // Ignore release errors on devices without audio output
                }
            }, RELEASE_DELAY_MS)
        } catch (_: Throwable) {
            // Silently ignore if audio hardware/service is unavailable
        }
    }
}
