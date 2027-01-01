package com.lily.ai.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * লিলির ৭ দিনের অটো-ক্লিন মেমোরি সিস্টেম।
 * - ব্যবহারকারীর সব কথাবার্তা ও লিলির উত্তর লোকাল SharedPreferences-এ JSON আকারে সেভ থাকে।
 * - প্রতিবার নতুন মেসেজ সেভ বা রিড করার সময় ৭ দিনের (7 * 24 * 60 * 60 * 1000 ms) পুরনো মেসেজ
 *   অটোমেটিক্যালি ডিলিট হয়ে যায়।
 */
class LilySevenDayMemory(context: Context) {

    private val prefs = context.getSharedPreferences("lily_7day_memory_prefs", Context.MODE_PRIVATE)
    private val KEY_MESSAGES = "chat_history_json"
    private val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L

    data class MemoryEntry(
        val role: String, // "user" অথবা "lily"
        val message: String,
        val timestamp: Long
    )

    fun saveMessage(role: String, message: String) {
        if (message.isBlank()) return
        val now = System.currentTimeMillis()
        val list = loadAndPrune().toMutableList()
        list.add(MemoryEntry(role = role, message = message.trim(), timestamp = now))
        saveList(list)
    }

    fun getRecentMessages(limit: Int = 20): List<MemoryEntry> {
        val pruned = loadAndPrune()
        return if (pruned.size > limit) pruned.takeLast(limit) else pruned
    }

    /**
     * Gemini বা সার্চ প্রম্পটে দেওয়ার জন্য গত ৭ দিনের কথাবার্তার সংক্ষিপ্ত টেক্সট।
     */
    fun getContextSummary(limit: Int = 10): String {
        val recent = getRecentMessages(limit)
        if (recent.isEmpty()) return ""
        return recent.joinToString("\n") { entry ->
            val speaker = if (entry.role == "user") "মিজান" else "লিলি"
            "$speaker: ${entry.message}"
        }
    }

    fun clearAll() {
        prefs.edit().remove(KEY_MESSAGES).apply()
    }

    /**
     * ৭ দিনের বেশি পুরনো সব কথাবার্তা অটোমেটিক্যালি মুছে ফেলে।
     */
    fun loadAndPrune(): List<MemoryEntry> {
        val raw = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
        val cutoff = System.currentTimeMillis() - SEVEN_DAYS_MS
        val result = mutableListOf<MemoryEntry>()
        var changed = false

        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val ts = obj.optLong("ts", 0L)
                if (ts >= cutoff) {
                    result.add(
                        MemoryEntry(
                            role = obj.optString("role", "user"),
                            message = obj.optString("msg", ""),
                            timestamp = ts
                        )
                    )
                } else {
                    changed = true
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }

        if (changed) {
            saveList(result)
        }
        return result
    }

    private fun saveList(list: List<MemoryEntry>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("role", item.role)
                put("msg", item.message)
                put("ts", item.timestamp)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_MESSAGES, array.toString()).apply()
    }
}
