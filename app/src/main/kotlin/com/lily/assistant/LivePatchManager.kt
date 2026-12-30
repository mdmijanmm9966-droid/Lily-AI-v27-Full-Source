package com.lily.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-App Quick Update & Hot-Patch System.
 *
 * Allows applying small updates repeatedly INSIDE the app without rebuilding the APK:
 *   - Extra behavior rules / prompt patches
 *   - Quick command aliases ("trigger" -> "instruction")
 *   - Text/Live/Coding model ID overrides
 *   - Remote JSON patch sync (e.g. GitHub raw URL)
 *   - Automatic previous-version backup and one-tap rollback
 *
 * Note: Android security does not allow modifying compiled Kotlin/DEX code at runtime.
 * This handles dynamic rules, commands, models, and config patches safely without touching AudioKit.
 */
object LivePatchManager {
    private fun patchFile(c: Context) = File(c.filesDir, "live_patch.json")
    private fun backupFile(c: Context) = File(c.filesDir, "live_patch.bak.json")
    private fun historyFile(c: Context) = File(c.filesDir, "live_patch_history.json")

    const val SAMPLE_JSON = """{
  "patchVersion": "1.0.1",
  "note": "উদাহরণ ছোট আপডেট",
  "extraRules": "সবসময় আমাকে বস বলে ডাকবে এবং সংক্ষেপে বাংলায় উত্তর দিবে।",
  "quickCommands": [
    {"say": "হিসাব দেখাও", "do": "নোট ও দোকানের হিসাব সংক্ষেপে পড়ে শোনাও"},
    {"say": "নাইট মোড", "do": "ব্রাইটনেস ১৫% করো এবং নরম স্বরে কথা বলো"}
  ],
  "textModel": "",
  "liveModel": ""
}"""

    fun currentRaw(c: Context): String {
        val f = patchFile(c)
        return if (f.exists()) try { f.readText(Charsets.UTF_8) } catch (_: Exception) { "" } else ""
    }

    fun currentJson(c: Context): JSONObject? {
        val raw = currentRaw(c).trim()
        if (raw.isBlank()) return null
        return try { JSONObject(raw) } catch (_: Exception) { null }
    }

    fun patchVersion(c: Context): String = currentJson(c)?.optString("patchVersion")?.takeIf { it.isNotBlank() } ?: "— (নেই)"

    fun hasBackup(c: Context): Boolean = backupFile(c).exists()

    /** Validates and applies a JSON patch locally, backing up the previous patch first. */
    fun applyJson(c: Context, rawJson: String, source: String = "manual"): Result<String> {
        return try {
            val o = JSONObject(rawJson.trim())
            val version = o.optString("patchVersion", "custom").trim().ifBlank { "custom" }
            val note = o.optString("note", "ইন-অ্যাপ প্যাচ").trim()
            val pf = patchFile(c)
            if (pf.exists()) {
                backupFile(c).writeText(pf.readText(Charsets.UTF_8), Charsets.UTF_8)
            }
            pf.writeText(o.toString(2), Charsets.UTF_8)

            // Apply optional safe overrides
            o.optString("extraRules").trim().let {
                if (o.has("extraRules")) Prefs.put(c, "patch_extra_rules", it)
            }
            o.optString("textModel").trim().let {
                if (it.isNotBlank()) Prefs.put(c, "model", it)
            }
            o.optString("liveModel").trim().let {
                if (it.isNotBlank()) Prefs.put(c, "live_custom", it)
            }
            o.optString("voiceDirDo").trim().let {
                if (o.has("voiceDirDo")) Prefs.put(c, "voice_dir_do", it)
            }
            o.optString("voiceDirDont").trim().let {
                if (o.has("voiceDirDont")) Prefs.put(c, "voice_dir_dont", it)
            }
            if (o.has("quickCommands")) {
                val arr = o.optJSONArray("quickCommands") ?: JSONArray()
                Prefs.put(c, "patch_quick_cmds", arr.toString())
            }
            if (o.has("githubUpdateUrl")) {
                val u = o.optString("githubUpdateUrl").trim()
                if (u.isNotBlank()) Prefs.put(c, "github_update_url", u)
            }

            appendHistory(c, version, note, source)
            Result.success("✅ প্যাচ v$version অ্যাপ্লাই হয়েছে ($note)")
        } catch (e: Exception) {
            Result.failure(Exception("JSON ফরম্যাট ভুল: ${e.message}"))
        }
    }

    /** Restores the previous backed-up patch. */
    fun rollback(c: Context): Result<String> {
        val bf = backupFile(c)
        if (!bf.exists()) return Result.failure(Exception("আগের কোনো ব্যাকআপ নেই"))
        return try {
            val prev = bf.readText(Charsets.UTF_8)
            val o = JSONObject(prev)
            patchFile(c).writeText(prev, Charsets.UTF_8)
            Prefs.put(c, "patch_extra_rules", o.optString("extraRules", ""))
            if (o.has("quickCommands")) {
                Prefs.put(c, "patch_quick_cmds", (o.optJSONArray("quickCommands") ?: JSONArray()).toString())
            }
            if (o.has("voiceDirDo")) Prefs.put(c, "voice_dir_do", o.optString("voiceDirDo", ""))
            if (o.has("voiceDirDont")) Prefs.put(c, "voice_dir_dont", o.optString("voiceDirDont", ""))
            appendHistory(c, o.optString("patchVersion", "restored"), "Rollback করা হয়েছে", "rollback")
            Result.success("↩ আগের প্যাচে ফিরে যাওয়া হয়েছে")
        } catch (e: Exception) {
            Result.failure(Exception("রোলব্যাক ব্যর্থ: ${e.message}"))
        }
    }

    fun clearAll(c: Context) {
        if (patchFile(c).exists()) {
            try { backupFile(c).writeText(patchFile(c).readText(Charsets.UTF_8), Charsets.UTF_8) } catch (_: Exception) {}
            patchFile(c).delete()
        }
        Prefs.put(c, "patch_extra_rules", "")
        Prefs.put(c, "patch_quick_cmds", "[]")
        appendHistory(c, "cleared", "সব প্যাচ রিসেট করা হয়েছে", "reset")
    }

    /** Fetches a JSON patch from a remote HTTPS/HTTP URL (e.g. GitHub raw). Run on IO thread. */
    fun fetchAndApply(c: Context, url: String): Result<String> {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return Result.failure(Exception("সঠিক https:// লিংক দাও"))
        }
        val conn = (URL(trimmed).openConnection() as HttpURLConnection)
        return try {
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.instanceFollowRedirects = true
            val code = conn.responseCode
            if (code !in 200..299) {
                Result.failure(Exception("HTTP $code — ফাইল পাওয়া যায়নি"))
            } else {
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                Prefs.put(c, "live_patch_url", trimmed)
                applyJson(c, text, "remote")
            }
        } catch (e: Exception) {
            Result.failure(Exception("ডাউনলোড ব্যর্থ: ${e.message}"))
        } finally {
            conn.disconnect()
        }
    }

    /** Builds the extra prompt block injected into Prefs.systemPrompt(). */
    fun promptBlock(c: Context): String {
        val sb = StringBuilder()
        val rules = Prefs.get(c, "patch_extra_rules", "").trim()
        if (rules.isNotBlank()) {
            sb.append("\nACTIVE IN-APP UPDATE RULES:\n").append(rules).append('\n')
        }
        val rawCmds = Prefs.get(c, "patch_quick_cmds", "").trim()
        if (rawCmds.startsWith("[")) {
            try {
                val arr = JSONArray(rawCmds)
                if (arr.length() > 0) {
                    sb.append("\nCUSTOM QUICK COMMANDS (follow these shortcuts when the user says them):\n")
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val say = item.optString("say").trim()
                        val act = item.optString("do").trim()
                        if (say.isNotBlank() && act.isNotBlank()) {
                            sb.append("- When user says \"").append(say).append("\": ").append(act).append('\n')
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        return sb.toString()
    }

    fun history(c: Context): List<String> {
        val f = historyFile(c)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.reversed()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun appendHistory(c: Context, version: String, note: String, source: String) {
        try {
            val time = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date())
            val f = historyFile(c)
            val arr = if (f.exists()) try { JSONArray(f.readText(Charsets.UTF_8)) } catch (_: Exception) { JSONArray() } else JSONArray()
            arr.put("[$time] v$version ($source): $note")
            val trimmed = JSONArray()
            val start = maxOf(0, arr.length() - 15)
            for (i in start until arr.length()) trimmed.put(arr.getString(i))
            f.writeText(trimmed.toString(), Charsets.UTF_8)
        } catch (_: Exception) {}
    }
}
