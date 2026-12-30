package com.lily.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.MediaPlayer
import androidx.core.content.FileProvider
import android.content.Intent
import java.io.File
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Optional ElevenLabs text-to-speech client. It returns MP3 bytes for the caller to play/save/share. */
object ElevenLabsTts {
    fun voiceId(context: Context): String = Prefs.get(context, "elevenlabs_voice_id").trim()

    fun generate(context: Context, text: String, voiceId: String = voiceId(context), modelId: String = "eleven_multilingual_v2"): ByteArray {
        require(text.isNotBlank()) { "Text is empty" }
        val key = Prefs.get(context, "elevenlabs_api_key").trim()
        require(key.isNotBlank()) { "Settings-এ ElevenLabs API key যোগ করো" }
        val safeVoice = voiceId.trim()
        require(safeVoice.isNotBlank()) { "ElevenLabs Voice ID দরকার" }
        val c = URL("https://api.elevenlabs.io/v1/text-to-speech/$safeVoice")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 20000; c.readTimeout = 90000
        c.doOutput = true
        c.setRequestProperty("xi-api-key", key)
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept", "audio/mpeg")
        val body = JSONObject().put("text", text).put("model_id", modelId)
            .put("voice_settings", JSONObject().put("stability", 0.55).put("similarity_boost", 0.78))
            .toString()
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        if (code !in 200..299) {
            val detail = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw IllegalStateException("ElevenLabs HTTP $code: ${detail.take(350)}")
        }
        return c.inputStream.use { it.readBytes() }
    }

    /** Generate and persist an MP3 in app-private storage. */
    fun generateFile(context: Context, text: String, voiceId: String = voiceId(context)): File {
        val bytes = generate(context, text, voiceId)
        val dir = File(context.filesDir, "lily_audio").apply { mkdirs() }
        val file = File(dir, "lily-${System.currentTimeMillis()}.mp3")
        file.writeBytes(bytes)
        return file
    }

    /** Open Android's share sheet; the user chooses the destination and completes sending. */
    fun share(context: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).setType("audio/mpeg")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "অডিও পাঠান").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) { false }

    fun play(context: Context, file: File) {
        val player = MediaPlayer()
        player.setDataSource(file.absolutePath)
        player.setOnCompletionListener { it.release() }
        player.setOnErrorListener { mp, _, _ -> mp.release(); true }
        player.prepareAsync()
        player.setOnPreparedListener { it.start() }
    }
}
