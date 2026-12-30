package com.lily.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Plain text chat (REST). The voice conversation uses GeminiLive instead. */
object Gemini {
    private fun call(path: String, key: String, body: String?): String {
        val c = URL("https://generativelanguage.googleapis.com/v1beta/$path")
            .openConnection() as HttpURLConnection
        c.setRequestProperty("x-goog-api-key", key)
        c.connectTimeout = 20000
        c.readTimeout = 60000
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw Exception("HTTP $code: ${text.take(400)}")
        return text
    }

    fun chat(key: String, model: String, system: String, history: List<Pair<String, String>>): String {
        val contents = JSONArray()
        for ((role, text) in history) {
            contents.put(
                JSONObject().put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .toString()
        val res = JSONObject(call("models/$model:generateContent", key, body))
        val parts = res.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        return sb.toString()
    }

    fun models(key: String): String {
        val arr = JSONObject(call("models?pageSize=200", key, null)).getJSONArray("models")
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val methods = m.optJSONArray("supportedGenerationMethods")?.toString() ?: ""
            if (methods.contains("generateContent") || methods.contains("bidiGenerateContent")) {
                out.add(m.getString("name").removePrefix("models/"))
            }
        }
        return out.joinToString("\n")
    }
}


object ApiProviders {
    val ALL = listOf("Gemini", "OpenAI", "Claude", "OpenRouter", "Grok", "Groq",
        "Mistral", "DeepSeek", "Together", "OpenAI-compatible")
    fun base(provider: String): String = when (provider) {
        "Gemini" -> "https://generativelanguage.googleapis.com/v1beta"
        "Claude" -> "https://api.anthropic.com/v1"
        "OpenRouter" -> "https://openrouter.ai/api/v1"
        "Grok" -> "https://api.x.ai/v1"
        "Groq" -> "https://api.groq.com/openai/v1"
        "Mistral" -> "https://api.mistral.ai/v1"
        "DeepSeek" -> "https://api.deepseek.com/v1"
        "Together" -> "https://api.together.xyz/v1"
        else -> "https://api.openai.com/v1"
    }
    fun defaultModel(provider: String): String = when (provider) {
        "Gemini" -> "gemini-2.5-flash"
        "Claude" -> "claude-sonnet-4-5"
        "OpenRouter" -> "openrouter/free"
        "Grok" -> "grok-3-mini"
        "Groq" -> "llama-3.3-70b-versatile"
        "Mistral" -> "mistral-small-latest"
        "DeepSeek" -> "deepseek-chat"
        "Together" -> "meta-llama/Llama-3.3-70B-Instruct-Turbo"
        else -> "gpt-4o-mini"
    }
    private fun conn(provider: String, key: String, path: String, body: String?): String {
        val c = URL(base(provider) + path).openConnection() as HttpURLConnection
        when (provider) {
            "Gemini" -> c.setRequestProperty("x-goog-api-key", key)
            "Claude" -> { c.setRequestProperty("x-api-key", key)
                c.setRequestProperty("anthropic-version", "2023-06-01") }
            else -> c.setRequestProperty("Authorization", "Bearer $key")
        }
        c.connectTimeout = 20000; c.readTimeout = 60000
        if (body != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw Exception("HTTP $code: ${text.take(300)}")
        return text
    }
    /** OpenRouter free models are discovered from the account-visible catalogue at runtime. */
    fun openRouterFreeModels(key: String): List<String> {
        if (key.isBlank()) return emptyList()
        val j = JSONObject(conn("OpenRouter", key, "/models", null))
        val arr = j.optJSONArray("data") ?: JSONArray()
        val ids = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val pricing = o.optJSONObject("pricing")
            val prompt = pricing?.optString("prompt", "") ?: ""
            val completion = pricing?.optString("completion", "") ?: ""
            if (id.isNotBlank() && id.endsWith(":free") ||
                (id.isNotBlank() && prompt.toDoubleOrNull() == 0.0 && completion.toDoubleOrNull() == 0.0)) ids.add(id)
        }
        return ids.distinct().sorted()
    }

    /** Discover a usable Gemini text model and choose a task-appropriate tier. */
    private fun autoGeminiModel(key: String, fallback: String, task: String): String {
        val available = try { Gemini.models(key).lines().map { it.trim() }.filter { it.isNotBlank() } }
            catch (_: Exception) { emptyList() }
        if (available.isEmpty()) return fallback
        val t = task.lowercase()
        val wantsDeep = listOf("code", "কোড", "debug", "reason", "analysis", "বিশ্লেষণ", "জটিল", "পরিকল্পনা").any { t.contains(it) }
        val candidates = if (wantsDeep)
            listOf("gemini-2.5-pro", "gemini-3-pro", "gemini-2.5-flash", "gemini-3.1-flash")
        else listOf("gemini-3.1-flash-lite", "gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-3.1-flash")
        return candidates.firstNotNullOfOrNull { wanted -> available.firstOrNull { it.equals(wanted, true) } }
            ?: available.firstOrNull { it.contains("flash", true) && !it.contains("live", true) }
            ?: fallback
    }

    /** Pick a task-suitable free OpenRouter model; provider availability may change at any time. */
    private fun autoOpenRouterModel(key: String, task: String): String {
        val models = openRouterFreeModels(key)
        if (models.isEmpty()) return defaultModel("OpenRouter")
        val t = task.lowercase()
        val preferred = when {
            listOf("code", "কোড", "program", "debug").any { t.contains(it) } -> listOf("coder", "qwen", "deepseek", "devstral")
            listOf("reason", "analysis", "যুক্তি", "বিশ্লেষণ").any { t.contains(it) } -> listOf("reason", "deepseek", "qwen", "gemini")
            else -> listOf("gemini", "qwen", "llama", "mistral", "deepseek")
        }
        return models.firstOrNull { id -> preferred.any { id.contains(it, true) } } ?: models.first()
    }

    /** Model Check: which models this key can really use, LIVE ones marked. */
    fun modelCheck(provider: String, key: String): String {
        if (key.isBlank()) return "⚠ আগে API key দাও"
        val path = if (provider == "Gemini") "/models?pageSize=200" else "/models"
        val j = JSONObject(conn(provider, key, path, null))
        val arr = j.optJSONArray("models") ?: j.optJSONArray("data") ?: JSONArray()
        val ids = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("name").ifBlank { o.optString("id") }.removePrefix("models/")
            if (id.isNotBlank()) ids.add(id)
        }
        val live = ids.filter { it.contains("live", true) || it.contains("native-audio", true) }
        return "✓ ${ids.size}টি মডেল চলবে" +
            (if (live.isNotEmpty()) "\n🎤 LIVE: " + live.take(5).joinToString(", ") else "") +
            "\n" + ids.take(40).joinToString("\n")
    }
    fun chat(provider: String, key: String, model: String, system: String,
             history: List<Pair<String, String>>): String {
        if (provider == "Gemini") return Gemini.chat(key, model, system, history)
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        for ((role, text) in history)
            msgs.put(JSONObject().put("role", if (role == "model") "assistant" else "user")
                .put("content", text))
        return if (provider == "Claude") {
            val body = JSONObject().put("model", model).put("max_tokens", 2048)
                .put("system", system)
                .put("messages", JSONArray().also { a ->
                    for ((role, text) in history)
                        a.put(JSONObject().put("role", if (role == "model") "assistant" else "user")
                            .put("content", text))
                }).toString()
            val parts = JSONObject(conn(provider, key, "/messages", body)).getJSONArray("content")
            buildString { for (i in 0 until parts.length()) append(parts.getJSONObject(i).optString("text")) }
        } else {
            val body = JSONObject().put("model", model).put("messages", msgs).toString()
            JSONObject(conn(provider, key, "/chat/completions", body))
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        }
    }
    /** Slot 1 first, slot 2 on failure. */
    fun chatDual(c: android.content.Context, system: String,
                 history: List<Pair<String, String>>): String {
        val slots = listOf(
            Triple(Prefs.provider1(c), Prefs.key1(c), Prefs.textModel(c)),
            Triple(Prefs.provider2(c), Prefs.key2(c), Prefs.model2(c))
        ).filter { it.second.isNotBlank() }
        if (slots.isEmpty()) throw Exception("আগে Settings-এ API key দাও")
        var last: Exception? = null
        for ((provider, key, configuredModel) in slots) {
            try {
                val task = history.lastOrNull()?.second.orEmpty()
                val model = when (provider) {
                    "OpenRouter" -> autoOpenRouterModel(key, task).also { Prefs.put(c, "auto_openrouter_model", it) }
                    "Gemini" -> autoGeminiModel(key, configuredModel, task).also { Prefs.put(c, "auto_gemini_model", it) }
                    else -> configuredModel
                }
                return chat(provider, key, model, system, history)
            } catch (e: Exception) { last = e }
        }
        throw last ?: Exception("কোনো API কাজ করল না")
    }
}
