package com.lily.ai.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ElevenVoice(
    val voiceId: String,
    val name: String,
    val gender: String, // "নারী" / "পুরুষ" / "সাধারণ"
    val previewUrl: String,
    val category: String
)

/**
 * ElevenLabs থেকে সব ভয়েস (নারী/পুরুষ) এনে লিস্ট করা,
 * পছন্দের ভয়েস সিলেক্ট করে সেভ রাখা ও সেই ভয়েসে বাংলা কথা বলানো।
 */
class ElevenLabsVoicePicker(private val context: Context) {

    private val prefs = context.getSharedPreferences("lily_elevenlabs_prefs", Context.MODE_PRIVATE)
    private val KEY_VOICE_ID = "selected_voice_id"
    private val KEY_VOICE_NAME = "selected_voice_name"

    fun saveSelectedVoice(voice: ElevenVoice) {
        prefs.edit()
            .putString(KEY_VOICE_ID, voice.voiceId)
            .putString(KEY_VOICE_NAME, voice.name)
            .apply()
    }

    fun getSelectedVoiceId(): String {
        return prefs.getString(KEY_VOICE_ID, "21m00Tcm4TlvDq8ikWAM") ?: "21m00Tcm4TlvDq8ikWAM"
    }

    fun getSelectedVoiceName(): String {
        return prefs.getString(KEY_VOICE_NAME, "ডিফল্ট (Rachel)") ?: "ডিফল্ট (Rachel)"
    }

    /**
     * ElevenLabs API Key ব্যবহার করে সব Available ভয়েস (নারী/পুরুষ) নিয়ে আসে।
     * বাংলা কথা বলার জন্য ElevenLabs-এর Multilingual v2 মডেল সব ভয়েসেই কাজ করে।
     */
    suspend fun fetchAllVoices(apiKey: String): Pair<Boolean, List<ElevenVoice>> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) return@withContext Pair(false, emptyList())

            try {
                val url = URL("https://api.elevenlabs.io/v1/voices")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("xi-api-key", cleanKey)
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    return@withContext Pair(false, emptyList())
                }

                val body = conn.inputStream.bufferedReader().readText()
                conn.disconnect()

                val json = JSONObject(body)
                val arr = json.optJSONArray("voices") ?: return@withContext Pair(true, emptyList())

                val result = mutableListOf<ElevenVoice>()
                for (i in 0 until arr.length()) {
                    val v = arr.getJSONObject(i)
                    val labels = v.optJSONObject("labels")
                    val rawGender = labels?.optString("gender", "")?.lowercase().orEmpty()
                    val genderBangla = when {
                        rawGender.contains("female") -> "নারী কণ্ঠ"
                        rawGender.contains("male") -> "পুরুষ কণ্ঠ"
                        else -> "সাধারণ"
                    }

                    result.add(
                        ElevenVoice(
                            voiceId = v.optString("voice_id"),
                            name = v.optString("name"),
                            gender = genderBangla,
                            previewUrl = v.optString("preview_url", ""),
                            category = v.optString("category", "premade")
                        )
                    )
                }
                Pair(true, result)
            } catch (_: Exception) {
                Pair(false, emptyList())
            }
        }
}
