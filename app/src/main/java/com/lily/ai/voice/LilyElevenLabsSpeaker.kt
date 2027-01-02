package com.lily.ai.voice

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * ফোনের রোবটিক TTS এর বদলে সরাসরি ElevenLabs ভয়েস দিয়ে
 * ২১ বছরের মেয়ের মতো স্বাভাবিক বাংলা কণ্ঠে কথা বলানোর স্পিকার।
 */
object LilyElevenLabsSpeaker {

    private var currentPlayer: MediaPlayer? = null

    fun speak(
        context: Context,
        text: String,
        apiKey: String,
        voiceId: String,
        onError: (String) -> Unit = {}
    ) {
        val cleanText = text.trim()
        val cleanKey = apiKey.trim()
        val cleanVoice = voiceId.trim().ifEmpty { "21m00Tcm4TlvDq8ikWAM" }

        if (cleanText.isEmpty()) return
        if (cleanKey.isEmpty()) {
            onError("ElevenLabs API Key দেওয়া হয়নি।")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val url = URL("https://api.elevenlabs.io/v1/text-to-speech/$cleanVoice")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("xi-api-key", cleanKey)
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Accept", "audio/mpeg")
                conn.doOutput = true
                conn.connectTimeout = 15000
                conn.readTimeout = 20000

                val body = JSONObject().apply {
                    put("text", cleanText)
                    put("model_id", "eleven_multilingual_v2")
                    put("voice_settings", JSONObject().apply {
                        put("stability", 0.45)
                        put("similarity_boost", 0.80)
                        put("style", 0.35)
                        put("use_speaker_boost", true)
                    })
                }

                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

                if (conn.responseCode in 200..299) {
                    val tempFile = File(context.cacheDir, "lily_tts_${System.currentTimeMillis()}.mp3")
                    conn.inputStream.use { input ->
                        tempFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    conn.disconnect()

                    CoroutineScope(Dispatchers.Main).launch {
                        try {
                            currentPlayer?.stop()
                            currentPlayer?.release()
                            val mp = MediaPlayer().apply {
                                setDataSource(tempFile.absolutePath)
                                setOnCompletionListener {
                                    it.release()
                                    tempFile.delete()
                                    if (currentPlayer == it) currentPlayer = null
                                }
                                prepare()
                                start()
                            }
                            currentPlayer = mp
                        } catch (e: Exception) {
                            onError("অডিও বাজানো যায়নি: ${e.localizedMessage}")
                        }
                    }
                } else {
                    val code = conn.responseCode
                    conn.disconnect()
                    onError("ElevenLabs ভয়েস এরর: $code")
                }
            } catch (e: Exception) {
                onError("নেটওয়ার্ক সমস্যা: ${e.localizedMessage}")
            }
        }
    }

    fun stop() {
        try {
            currentPlayer?.stop()
            currentPlayer?.release()
            currentPlayer = null
        } catch (_: Exception) {}
    }
}
