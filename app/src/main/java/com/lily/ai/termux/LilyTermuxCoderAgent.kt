package com.lily.ai.termux

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.lily.ai.diagnostic.DoctorLilyDiagnostic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object LilyTermuxCoderAgent {

    /**
     * ব্যাকগ্রাউন্ডে Gemini API দিয়ে যেকোনো সমস্যার Termux কমান্ড/কোড তৈরি করে
     * ক্লিপবোর্ডে কপি করে দেয় এবং চাইলে সরাসরি Termux ওপেন করে।
     */
    suspend fun solveWithGeminiAndSendToTermux(
        context: Context,
        problem: String,
        geminiApiKey: String,
        autoPushToGitHub: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        if (geminiApiKey.isBlank()) {
            val msg = "Gemini API Key সেট করা নেই। Settings থেকে Gemini API Key দিন।"
            DoctorLilyDiagnostic.recordError("LilyTermuxCoderAgent", msg, "Settings-এ গিয়ে Gemini API Key বসান।")
            return@withContext msg
        }

        val prompt = buildString {
            append("তুমি একজন Android ও Termux কোডিং এক্সপার্ট। নিচের সমস্যার সমাধানের জন্য শুধুমাত্র সরাসরি Termux-এ পেস্ট করার মতো bash কমান্ড দাও:\n")
            append("সমস্যা: $problem\n")
            if (autoPushToGitHub) {
                append("সমাধান শেষে ~/Lily-AI-v27-Full-Source ফোল্ডারে গিয়ে git add, git commit এবং git push origin main কমান্ডও যুক্ত করে দাও।\n")
            }
            append("কোনো বাড়তি কথা ছাড়া শুধু পরিষ্কার কমান্ড দাও।")
        }

        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$geminiApiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 20000

            val body = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply { put("text", prompt) })
                        })
                    })
                })
            }

            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val responseText = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            conn.disconnect()

            if (conn.responseCode in 200..299) {
                val json = JSONObject(responseText)
                val command = json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()

                // ক্লিপবোর্ডে কপি করা
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Lily Termux Command", command))

                // Termux ওপেন করার চেষ্টা
                try {
                    val termuxIntent = context.packageManager.getLaunchIntentForPackage("com.termux")
                    if (termuxIntent != null) {
                        termuxIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(termuxIntent)
                    }
                } catch (_: Exception) {}

                "সমাধান তৈরি করে ক্লিপবোর্ডে কপি করা হয়েছে এবং Termux ওপেন করা হয়েছে! শুধু পেস্ট করে Enter দিন:\n\n$command"
            } else {
                val err = "Gemini API এরর (${conn.responseCode})"
                DoctorLilyDiagnostic.recordError("LilyTermuxCoderAgent", err, "ইন্টারনেট ও Gemini API Key চেক করুন।")
                err
            }
        } catch (e: Exception) {
            val err = "নেটওয়ার্ক বা কোড এরর: ${e.localizedMessage}"
            DoctorLilyDiagnostic.recordError("LilyTermuxCoderAgent", err, "ইন্টারনেট কানেকশন চেক করে আবার চেষ্টা করুন।")
            err
        }
    }
}
