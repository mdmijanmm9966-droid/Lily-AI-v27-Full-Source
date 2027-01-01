package com.lily.ai.agent

import android.content.Context
import com.lily.ai.memory.LilySevenDayMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

class BackgroundSearchWorker(
    private val context: Context,
    private val geminiApiKey: String,
    private val memory: LilySevenDayMemory,
    private val speak: (String) -> Unit
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val cachePrefs = context.getSharedPreferences("lily_low_data_cache", Context.MODE_PRIVATE)
    private val CACHE_TTL_MS = 10 * 60 * 1000L

    fun searchAndSpeak(query: String) {
        val normalizedQuery = query.trim().lowercase()
        val cachedAnswer = getCachedAnswer(normalizedQuery)
        if (cachedAnswer != null) {
            memory.saveMessage("lily", cachedAnswer)
            speak(cachedAnswer)
            return
        }

        scope.launch {
            try {
                val answer = fetchFromGeminiUltraLite(query)
                if (answer.isNotBlank()) {
                    saveToCache(normalizedQuery, answer)
                    memory.saveMessage("lily", answer)
                }
                withContext(Dispatchers.Main) {
                    if (answer.isNotBlank()) speak(answer)
                    else speak("বস, এখন কিছু খুঁজে পেলাম না।")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    speak("বস, নেটওয়ার্ক খুব দুর্বল। একটু পরে আবার বলুন।")
                }
            }
        }
    }

    private fun fetchFromGeminiUltraLite(query: String): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent?key=$geminiApiKey")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept-Encoding", "gzip")
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        conn.doOutput = true

        val historyContext = memory.getContextSummary(limit = 6)
        val prompt = buildString {
            append("তুমি লিলি। ")
            if (historyContext.isNotBlank()) {
                append("গত ৭ দিনের কিছু কথাবার্তা:\n")
                append(historyContext)
                append("\n")
            }
            append("প্রশ্ন: \"$query\"। মাত্র ১-২ লাইনে খুব সংক্ষেপে ও সহজ বাংলায় উত্তর দাও। কোনো * বা # চিহ্ন দিবে না।")
        }

        val body = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("maxOutputTokens", 120)
                put("temperature", 0.3)
            })
            put("tools", JSONArray().apply {
                put(JSONObject().apply { put("google_search", JSONObject()) })
            })
        }

        OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
        val inputStream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val isGzip = "gzip".equals(conn.contentEncoding, ignoreCase = true)
        val reader = if (isGzip) GZIPInputStream(inputStream).bufferedReader() else inputStream.bufferedReader()
        val responseText = reader.use { it.readText() }
        conn.disconnect()

        val json = JSONObject(responseText)
        val candidates = json.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return parts.optJSONObject(0)?.optString("text", "")?.trim() ?: ""
    }

    private fun getCachedAnswer(key: String): String? {
        val time = cachePrefs.getLong("${key}_time", 0L)
        if (System.currentTimeMillis() - time > CACHE_TTL_MS) return null
        return cachePrefs.getString("${key}_ans", null)
    }

    private fun saveToCache(key: String, answer: String) {
        cachePrefs.edit()
            .putString("${key}_ans", answer)
            .putLong("${key}_time", System.currentTimeMillis())
            .apply()
    }
}
