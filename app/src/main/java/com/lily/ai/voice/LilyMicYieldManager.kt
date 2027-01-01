package com.lily.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * লিলি চালু থাকলেও অন্য অ্যাপে (WhatsApp, Messenger, Phone Call) ভয়েস মেসেজ বা কল করার জন্য:
 * অন্য কোনো অ্যাপ মাইক বা অডিও ফোকাস চাইলে লিলি নিজে থেকেই মাইক ছেড়ে দেবে।
 */
class LilyMicYieldManager(
    private val context: Context,
    private val onPauseMicForOtherApp: () -> Unit,
    private val onResumeMicWhenFree: () -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // অন্য অ্যাপ (যেমন WhatsApp/Messenger) মাইক বা অডিও ব্যবহার করছে
                onPauseMicForOtherApp()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                // অন্য অ্যাপের কাজ শেষ, এখন লিলি আবার শুনতে পারবে
                onResumeMicWhenFree()
            }
        }
    }

    fun requestSmartFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    /**
     * মাইক পুরোপুরি ছেড়ে দেওয়া, যাতে অন্য অ্যাপে কোনো বাধা না থাকে।
     */
    fun releaseMicImmediately() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }
    }
}
