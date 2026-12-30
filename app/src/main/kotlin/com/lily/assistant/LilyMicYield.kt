package com.lily.assistant

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper

/** External mic-yield watcher. Does NOT modify the audio kit:
 *  when another app (WhatsApp etc.) starts recording, Lily stops and
 *  releases the mic; when it finishes, Lily starts again. */
object LilyMicYield {
    private var watching = false
    private var yielded = false
    private val handler = Handler(Looper.getMainLooper())

    fun watch(ctx: Context) {
        if (watching) return
        watching = true
        // Call comes -> release mic immediately; call ends -> resume
        try {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
            tm.listen(object : android.telephony.PhoneStateListener() {
                @Deprecated("deprecated")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (state != android.telephony.TelephonyManager.CALL_STATE_IDLE) {
                        if (!yielded) { yielded = true; handler.post { Assistant.stop() } }
                    } else if (yielded) {
                        yielded = false; handler.postDelayed({ Assistant.start(ctx) }, 1500)
                    }
                }
            }, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
        } catch (_: Exception) {}
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.registerAudioRecordingCallback(object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                val others = if (configs.size > 1) 1 else 0
                if (others > 0 && !yielded) {
                    yielded = true
                    handler.post { Assistant.stop() }
                } else if (others == 0 && yielded) {
                    yielded = false
                    handler.postDelayed({ Assistant.start(ctx) }, 1200)
                }
            }
        }, handler)
    }
}
