package com.workerclock.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.workerclock.core.ChimeSynth
import com.workerclock.core.ReminderType

/**
 * Zero-asset gentle two-note bell chime using a static PCM [AudioTrack].
 *
 * Includes a 180ms speaker-wakeup silence pad (see [ChimeSynth.LEAD_SILENCE_MS])
 * so slow mobile speaker amps (like Nexus 7's audio HAL) never swallow the alert.
 */
object ReminderChime {
    private const val RELEASE_DELAY_MS = 1_850L

    private val handler = Handler(Looper.getMainLooper())

    fun play(context: Context, type: ReminderType = ReminderType.WATER) {
        try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                return
            }

            val pcm = ChimeSynth.synthesize(type)
            val byteSize = pcm.size * 2

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val format = AudioFormat.Builder()
                .setSampleRate(ChimeSynth.SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack(
                attrs,
                format,
                byteSize,
                AudioTrack.MODE_STATIC,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            )

            track.write(pcm, 0, pcm.size)
            track.play()

            handler.postDelayed({
                try {
                    track.stop()
                } catch (_: Throwable) {
                    // Ignore if already stopped
                }
                try {
                    track.release()
                } catch (_: Throwable) {
                    // Ignore release errors on devices without audio output
                }
            }, RELEASE_DELAY_MS)
        } catch (_: Throwable) {
            // Silently ignore if audio hardware/service is unavailable
        }
    }
}
