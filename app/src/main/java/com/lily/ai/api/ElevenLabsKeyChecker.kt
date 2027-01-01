package com.lily.ai.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ElevenLabsStatus(
    val isValid: Boolean,
    val message: String,
    val usedCharacters: Int = 0,
    val characterLimit: Int = 0
) {
    val remainingCharacters: Int
        get() = (characterLimit - usedCharacters).coerceAtLeast(0)
}

object ElevenLabsKeyChecker {
    suspend fun checkApiKey(apiKey: String): ElevenLabsStatus = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ElevenLabsStatus(false, "মিজান বস, ElevenLabs API Key দেওয়া হয়নি।")
        }
        try {
            val url = URL("https://api.elevenlabs.io/v1/user/subscription")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("xi-api-key", cleanKey)
            conn.connectTimeout = 10000
            conn.readTimeout = 10000

            val code = conn.responseCode
            val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            conn.disconnect()

            if (code in 200..299) {
                val json = JSONObject(responseText)
                val used = json.optInt("character_count", 0)
                val limit = json.optInt("character_limit", 0)
                val remaining = (limit - used).coerceAtLeast(0)
                val tier = json.optString("tier", "free")
                ElevenLabsStatus(
                    true,
                    "ElevenLabs API চালু আছে!\nপ্ল্যান: $tier\nমোট লিমিট: $limit\nব্যবহার হয়েছে: $used\nবাকি আছে: $remaining",
                    used,
                    limit
                )
            } else if (code == 401) {
                ElevenLabsStatus(false, "API Key ভুল অথবা মেয়াদ শেষ (401)।")
            } else {
                ElevenLabsStatus(false, "ElevenLabs এরর কোড: $code")
            }
        } catch (e: Exception) {
            ElevenLabsStatus(false, "নেটওয়ার্ক সমস্যা: ${e.localizedMessage ?: "চেক করা যায়নি"}")
        }
    }
}
