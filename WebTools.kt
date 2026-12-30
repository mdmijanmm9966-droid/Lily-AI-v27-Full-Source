package com.lily.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Internet tools that need NO screen and NO accessibility: they work while Lili runs in the background
 * (screen off, other app open) as long as the phone has internet.
 *  - web_fetch: downloads a web page and returns its text.
 *  - web_ask:   asks Gemini with Google Search, so the answer is live (prices, news, weather, scores, any site).
 */
object WebTools {
    private fun ok(m: String) = JSONObject().put("result", m)
    private fun err(m: String) = JSONObject().put("error", m)

    fun declare(arr: JSONArray, behavior: String?) {
        fun f(n: String, d: String, p: Map<String, Pair<String, String>>, r: List<String>) = PhoneTools.fn(n, d, behavior, p, r)
        arr.put(f("web_fetch",
            "Open a web page in the background (no screen needed) and read its text. Use it to read a site the user names, or a link from web_ask. Returns the first part of the page text.",
            mapOf("url" to ("STRING" to "full link starting with http or https")), listOf("url")))
        arr.put(f("web_ask",
            "Search the live internet with Google and answer with up-to-date facts: prices, news, weather, sports, product info, anything on any website. Works in the background without touching the screen. Prefer this before opening the browser.",
            mapOf("query" to ("STRING" to "what to find out, in the user's words")), listOf("query")))
    }

    fun handle(ctx: Context, name: String, a: JSONObject): JSONObject? = when (name) {
        "web_fetch" -> try { ok(fetch(a.optString("url"))) } catch (e: Exception) { err("could not open the page: ${e.message}") }
        "web_ask" -> try { ok(ask(ctx, a.optString("query"))) } catch (e: Exception) { err(e.message ?: "search failed") }
        else -> null
    }

    private fun fetch(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) throw Exception("no link given")
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        val c = URL(u).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
        c.setRequestProperty("Accept-Language", "bn,en;q=0.8")
        val code = c.responseCode
        if (code !in 200..299) throw Exception("HTTP $code")
        val html = c.inputStream.use { ins ->
            val buf = ByteArray(400_000)
            var n = 0
            while (n < buf.size) { val r = ins.read(buf, n, buf.size - n); if (r <= 0) break; n += r }
            String(buf, 0, n, Charsets.UTF_8)
        }
        val text = html
            .replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?s)<!--.*?-->"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) throw Exception("the page has no readable text (it may need JavaScript or a login)")
        return text.take(6000)
    }

    internal fun ask(ctx: Context, q: String, brief: Boolean = true): String {
        val key = Prefs.apiKey(ctx)
        if (key.isBlank()) throw Exception("Gemini key is not set (Settings > Connections)")
        if (q.isBlank()) throw Exception("no question given")
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", q)))))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                (if (brief) "Answer briefly (max 6 short sentences) using what you find on the web. Reply in the language of the question."
                else "Collect what the user asks for from the web: give a clear list with names, prices or details and direct links (full URLs). Reply in the language of the question.")))))
        val models = LinkedHashSet<String>()
        models.add(Prefs.textModel(ctx).removePrefix("models/"))
        var last = "no model worked"
        for (m in models) {
            try {
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 20000; c.readTimeout = 60000
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("x-goog-api-key", key)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = c.responseCode
                val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    last = "HTTP $code ($m) ${text.take(120)}"
                    if (text.contains("API_KEY_INVALID") || text.contains("API key not valid")) throw Exception("Gemini key is wrong")
                    continue
                }
                val parts = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    if (!p.optBoolean("thought", false)) sb.append(p.optString("text"))
                }
                if (sb.isNotBlank()) return sb.toString().trim()
            } catch (e: java.io.IOException) { throw Exception("no internet: ${e.message}") }
        }
        throw Exception(last)
    }
}
