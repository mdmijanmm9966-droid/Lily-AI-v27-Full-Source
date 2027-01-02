package com.lily.ai.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ElevenLabsVoiceItem(
    val voiceId: String,
    val name: String,
    val gender: String,
    val language: String,
    val previewUrl: String
)

class ElevenLabsVoicePicker(private val context: Context) {

    private val prefs = context.getSharedPreferences("lily_prefs", Context.MODE_PRIVATE)

    /**
     * শুধুমাত্র বাংলা / মাল্টিলিঙ্গুয়াল সাপোর্টেড ভয়েসগুলো (বিশেষ করে মেয়েদের কণ্ঠ আগে রেখে) লোড করে।
     */
    suspend fun fetchBanglaVoices(apiKey: String): List<ElevenLabsVoiceItem> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext emptyList()

        val result = mutableListOf<ElevenLabsVoiceItem>()
        try {
            val url = URL("https://api.elevenlabs.io/v1/voices")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("xi-api-key", cleanKey)
            conn.connectTimeout = 12000
            conn.readTimeout = 12000

            if (conn.responseCode in 200..299) {
                val responseText = conn.inputStream.bufferedReader().readText()
                val json = JSONObject(responseText)
                val voicesArray = json.optJSONArray("voices")

                if (voicesArray != null) {
                    for (i in 0 until voicesArray.length()) {
                        val v = voicesArray.getJSONObject(i)
                        val voiceId = v.optString("voice_id")
                        val name = v.optString("name")
                        val previewUrl = v.optString("preview_url")
                        val labels = v.optJSONObject("labels")
                        val gender = labels?.optString("gender", "")?.lowercase().orEmpty()
                        val accent = labels?.optString("accent", "")?.lowercase().orEmpty()
                        val language = labels?.optString("language", "")?.lowercase().orEmpty()
                        val desc = labels?.optString("description", "")?.lowercase().orEmpty()
                        val useCase = labels?.optString("use case", "")?.lowercase().orEmpty()

                        val verifiedLangs = v.optJSONArray("verified_languages")?.toString()?.lowercase().orEmpty()
                        val allText = "$name $accent $language $desc $useCase $verifiedLangs".lowercase()

                        // শুধু বাংলা অথবা বাংলা সাপোর্টেড ভয়েস ফিল্টার
                        val isBanglaSupported = allText.contains("bn") ||
                            allText.contains("bangla") ||
                            allText.contains("bengali") ||
                            allText.contains("indian")

                        if (isBanglaSupported) {
                            val genderLabel = when {
                                gender.contains("female") -> "মেয়ে"
                                gender.contains("male") -> "ছেলে"
                                else -> "অন্যান্য"
                            }
                            result.add(
                                ElevenLabsVoiceItem(
                                    voiceId = voiceId,
                                    name = name,
                                    gender = genderLabel,
                                    language = "বাংলা",
                                    previewUrl = previewUrl
                                )
                            )
                        }
                    }
                }
            }
            conn.disconnect()
        } catch (_: Exception) {}

        // মেয়েদের কণ্ঠগুলো লিস্টের উপরে রাখা হচ্ছে
        result.sortedBy { if (it.gender == "মেয়ে") 0 else 1 }
    }

    fun saveSelectedVoice(voice: ElevenLabsVoiceItem) {
        prefs.edit()
            .putString("elevenlabs_voice_id", voice.voiceId)
            .putString("elevenlabs_voice_name", voice.name)
            .putString("elevenlabs_voice_gender", voice.gender)
            .apply()
    }

    fun getSelectedVoiceId(): String {
        return prefs.getString("elevenlabs_voice_id", "") ?: ""
    }
}
