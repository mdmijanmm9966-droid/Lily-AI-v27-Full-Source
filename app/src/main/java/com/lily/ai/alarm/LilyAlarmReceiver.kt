package com.lily.ai.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import java.util.Locale

/**
 * অ্যালার্মের সময় হলে এই রিসিভারটি চালু হয়ে:
 * ১. নোটিফিকেশন দেখাবে (ব্যবহারকারীর দেওয়া exact মেসেজসহ)।
 * ২. হালকা অ্যালার্ম টোন বাজাবে।
 * ৩. বাংলা Text-to-Speech (TTS) দিয়ে exact কমান্ড/মেসেজটি পড়ে শোনাবে।
 */
class LilyAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_MESSAGE = "extra_alarm_message"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val CHANNEL_ID = "lily_alarm_channel"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val message = intent.getStringExtra(EXTRA_MESSAGE) ?: "বস, আপনার অ্যালার্মের সময় হয়ে গেছে।"
        val alarmId = intent.getIntExtra(EXTRA_ALARM_ID, 3003)

        showAlarmNotification(context, alarmId, message)
        playShortRingtone(context)
        speakMessage(context, message)
    }

    private fun showAlarmNotification(context: Context, id: Int, message: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Lily AI Alarms",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Lily AI অ্যালার্ম")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        manager.notify(id, notification)
    }

    private fun playShortRingtone(context: Context) {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                ringtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            }
            ringtone.play()
        } catch (_: Exception) {}
    }

    private fun speakMessage(context: Context, message: String) {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("bn", "BD")
                val prefs = context.getSharedPreferences("lily_prefs", android.content.Context.MODE_PRIVATE)
                val eKey = prefs.getString("elevenlabs_api_key", "") ?: ""
                val eVoice = prefs.getString("elevenlabs_voice_id", "") ?: ""
                com.lily.ai.voice.LilyElevenLabsSpeaker.speak(context, message, eKey, eVoice)
            }
        }
    }
}
