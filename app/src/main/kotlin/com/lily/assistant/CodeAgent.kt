package com.lily.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Plain text answers from Gemini for the coder agent. Any model works; if one fails, the next is tried. */
object GeminiText {
    @Volatile var lastUsed = ""
    private val bad = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val BAD_MS = 10 * 60 * 1000L

    private fun candidates(ctx: Context): List<String> {
        val out = LinkedHashSet<String>()
        Prefs.get(ctx, "code_model").trim().removePrefix("models/").takeIf { it.isNotBlank() }?.let { out.add(it) }
        out.add(Prefs.textModel(ctx).removePrefix("models/"))
        if (lastUsed.isNotBlank()) out.add(lastUsed)
        // Safe fallback models if configured model fails or hits quota
        out.add("gemini-2.5-flash")
        out.add("gemini-2.0-flash")
        val now = System.currentTimeMillis()
        val ok = out.filter { (bad[it] ?: 0L) + BAD_MS < now }
        return ok.ifEmpty { out.toList() }
    }

    fun generate(ctx: Context, system: String, prompt: String, json: Boolean): String {
        val key = Prefs.get(ctx, "code_agent_api_key").trim().ifBlank { Prefs.apiKey(ctx) }
        if (key.isBlank()) throw FatalTask("আগে Settings > Connections > Coding Agent API-তে Gemini key দাও, অথবা API slot-এ Gemini key রাখো")
        val gen = JSONObject().put("maxOutputTokens", 8192)
        if (json) gen.put("responseMimeType", "application/json")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", gen)
        var last = "কোনো মডেল কাজ করেনি"
        val list = candidates(ctx)
        for (m in list) {
            val connection = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                .openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 20000
                connection.readTimeout = 180000
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("x-goog-api-key", key)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val responseText = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    if (responseText.contains("API_KEY_INVALID") || responseText.contains("API key not valid"))
                        throw FatalTask("Gemini key ভুল")
                    last = "HTTP $code (মডেল: $m) ${responseText.take(140)}"
                    bad[m] = System.currentTimeMillis()
                } else {
                    val parts = JSONObject(responseText).optJSONArray("candidates")
                        ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                    val sb = StringBuilder()
                    if (parts != null) for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (!part.optBoolean("thought", false)) sb.append(part.optString("text"))
                    }
                    if (sb.isNotBlank()) {
                        lastUsed = m
                        bad.remove(m)
                        return sb.toString()
                    }
                    last = "মডেল $m খালি উত্তর দিল"
                    bad[m] = System.currentTimeMillis()
                }
            } finally {
                connection.disconnect()
            }
        }
        throw Exception(last)
    }
}

/**
 * The coder sub-agent. Given a description it: (1) plans the project and its files, (2) writes every file in full,
 * one by one, with the earlier files in view so names and imports match, (3) reads the whole project once more and
 * fixes mistakes, (4) packs everything into a ZIP. Each step is saved, so a failed job goes on where it stopped.
 * The files are kept in files/projects/<project>/ and the ZIP in the Task Box.
 */
object CodeAgent {
    private const val MAX_FILES = 12
    private const val SYSTEM =
        "You are a senior software engineer working alone. Write complete, correct, runnable code. " +
            "Never leave TODOs, placeholders or '...' . Keep it as simple as the job allows. " +
            "Comments in the code may be in simple English; messages shown to the user should be in the user's language."

    private fun clean(s: String): String {
        val t = s.trim()
        val fenceStart = t.indexOf("```")
        if (fenceStart >= 0) {
            val afterFence = t.substring(fenceStart + 3)
            val nl = afterFence.indexOf('\n')
            val bodyStart = if (nl >= 0) afterFence.substring(nl + 1) else afterFence
            val fenceEnd = bodyStart.lastIndexOf("```")
            if (fenceEnd >= 0) {
                return bodyStart.substring(0, fenceEnd).trim('\n', '\r')
            }
        }
        return t.trim('\n', '\r')
    }

    private fun safePath(p: String): String? {
        val x = p.trim().replace('\\', '/').trimStart('/')
        if (x.isBlank() || x.split('/').any { it == ".." || it.isBlank() }) return null
        if (!Regex("[A-Za-z0-9._/-]+").matches(x) || x.length > 90) return null
        return x
    }

    private fun parsePlan(raw: String): JSONObject {
        val cleaned = clean(raw)
        val jsonStr = if (cleaned.startsWith("{")) cleaned else {
            val s = cleaned.indexOf('{')
            val e = cleaned.lastIndexOf('}')
            if (s >= 0 && e > s) cleaned.substring(s, e + 1) else cleaned
        }
        val o = JSONObject(jsonStr)
        val project = o.optString("project").lowercase().replace(Regex("[^a-z0-9_]+"), "_").trim('_').take(40).ifBlank { "project" }
        val seen = LinkedHashSet<String>()
        val files = JSONArray()
        val arr = o.optJSONArray("files") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            val path = safePath(f.optString("path")) ?: continue
            if (path.equals("README.md", true) || !seen.add(path) || seen.size > MAX_FILES) continue
            files.put(JSONObject().put("path", path).put("purpose", f.optString("purpose").take(200)))
        }
        if (files.length() == 0) throw Exception("পরিকল্পনায় কোনো ফাইল পাওয়া যায়নি")
        return JSONObject().put("project", project).put("summary", o.optString("summary").take(400))
            .put("run", o.optString("run").take(800)).put("files", files)
    }

    fun run(ctx: Context, id: String, say: (String) -> Unit) {
        val t0 = TaskStore.get(ctx, id) ?: throw Gone()
        val request = t0.prompt

        // 1) plan
        var planStr = t0.results.firstOrNull { it.startsWith("plan:") }?.removePrefix("plan:")
        if (planStr == null) {
            say("পরিকল্পনা করছি...")
            val raw = GeminiText.generate(ctx, SYSTEM,
                "Plan a software project for this request:\n$request\n\n" +
                    "Reply with JSON only: {\"project\": \"short_name_with_underscores\", \"summary\": \"1-2 sentences in Bengali about what it does\", " +
                    "\"run\": \"exact steps to install and run it, in Bengali\", \"files\": [{\"path\": \"relative/path.ext\", \"purpose\": \"what the file contains\"}]}. " +
                    "Rules: at most $MAX_FILES files; no README (it is made later); add a dependency file if needed (for example requirements.txt); " +
                    "pick the simplest stack that fits the request (if none is named: one Python file, or plain HTML+JS for anything with a screen); " +
                    "the user runs it on an Android phone (Termux) or a computer.", json = true)
            planStr = parsePlan(raw).toString()
            TaskBox.addResult(ctx, id, "plan:$planStr")
        }
        val plan = JSONObject(planStr)
        val project = plan.getString("project")
        val files = plan.getJSONArray("files")
        val dir = File(CodeStore.dir(ctx), project).apply { mkdirs() }
        val overview = (0 until files.length()).joinToString("\n") { "- ${files.getJSONObject(it).getString("path")}: ${files.getJSONObject(it).optString("purpose")}" }

        // 2) write the files, tracking completed paths safely (handles retries/duplicates)
        val completedPaths = (TaskStore.get(ctx, id) ?: throw Gone()).results
            .filter { it.startsWith("code:") }
            .map { it.removePrefix("code:") }
            .toMutableSet()
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            val path = f.getString("path")
            val key = "$project/$path"
            if (key in completedPaths && File(dir, path).exists()) continue
            say("ফাইল ${i + 1}/${files.length()}: $path")
            val before = StringBuilder()
            for (j in 0 until i) {
                val p = files.getJSONObject(j).getString("path")
                val txt = try { File(dir, p).readText() } catch (_: Exception) { "" }
                if (before.length < 40000) before.append("=== $p ===\n").append(txt.take(6000)).append("\n\n")
            }
            val code = GeminiText.generate(ctx, SYSTEM,
                "Request from the user:\n$request\n\nProject: ${plan.optString("summary")}\nAll files of the project:\n$overview\n\n" +
                    (if (before.isNotEmpty()) "Files already written:\n$before" else "") +
                    "Now write the COMPLETE content of this file: $path (${f.optString("purpose")}).\n" +
                    "Output ONLY the raw file content: no markdown fences, no explanation before or after. " +
                    "It must fit together with the other files (same names, imports, function signatures).", json = false)
            File(dir, path).apply { parentFile?.mkdirs(); writeText(clean(code) + "\n") }
            TaskBox.addResult(ctx, id, "code:$key")
            completedPaths.add(key)
        }

        // 3) one review pass (a failure here never fails the job)
        val cur = TaskStore.get(ctx, id) ?: throw Gone()
        if (cur.results.none { it.startsWith("review:") }) {
            say("ভুল খুঁজছি...")
            var note = "পরীক্ষা বাদ"
            try {
                val bundle = StringBuilder()
                for (i in 0 until files.length()) {
                    val p = files.getJSONObject(i).getString("path")
                    bundle.append("=== $p ===\n").append(File(dir, p).readText()).append("\n\n")
                }
                if (bundle.length <= 70000) {
                    val raw = GeminiText.generate(ctx, SYSTEM,
                        "Request:\n$request\n\nHere is the whole project:\n$bundle\n" +
                            "Review it as a strict code reviewer: bugs, syntax errors, missing imports, names that do not match between files, anything that stops it from running. " +
                            "Reply with JSON only: {\"notes\": \"1-2 sentences in Bengali: what you fixed or that it looks fine\", " +
                            "\"fixes\": [{\"path\": \"existing/path\", \"content\": \"the FULL corrected file\"}]}. Use an empty fixes list if nothing is wrong. Change as little as possible.",
                        json = true)
                    val cleanedRaw = clean(raw)
                    val jsonStr = if (cleanedRaw.startsWith("{")) cleanedRaw else {
                        val s = cleanedRaw.indexOf('{'); val e = cleanedRaw.lastIndexOf('}')
                        if (s >= 0 && e > s) cleanedRaw.substring(s, e + 1) else cleanedRaw
                    }
                    val o = JSONObject(jsonStr)
                    val fx = o.optJSONArray("fixes") ?: JSONArray()
                    val known = (0 until files.length()).map { files.getJSONObject(it).getString("path") }.toSet()
                    var n = 0
                    for (i in 0 until fx.length()) {
                        val p = fx.getJSONObject(i).optString("path")
                        val c = fx.getJSONObject(i).optString("content")
                        if (p in known && c.isNotBlank()) { File(dir, p).writeText(clean(c) + "\n"); n++ }
                    }
                    note = o.optString("notes").ifBlank { if (n > 0) "$n টা ফাইল ঠিক করা হয়েছে" else "ঠিকই আছে" }.take(300)
                }
            } catch (e: FatalTask) { throw e } catch (e: Gone) { throw e } catch (_: Exception) {}
            TaskBox.addResult(ctx, id, "review:$note")
        }

        // 4) README and ZIP
        File(dir, "README.md").writeText(
            "# $project\n\n${plan.optString("summary")}\n\n## চালানোর নিয়ম\n${plan.optString("run")}\n\n## ফাইল\n$overview\n"
        )
        val cur2 = TaskStore.get(ctx, id) ?: throw Gone()
        if (cur2.results.none { it.startsWith("zip:") }) {
            val zipName = "$project.zip"
            val zipFile = File(TaskStore.outDir(ctx), zipName)
            ZipOutputStream(zipFile.outputStream().buffered()).use { z ->
                dir.walkTopDown().filter { it.isFile }.forEach { f ->
                    z.putNextEntry(ZipEntry(project + "/" + f.relativeTo(dir).path.replace('\\', '/')))
                    FileInputStream(f).use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
            TaskBox.addResult(ctx, id, "zip:$zipName")
        }
        CodeStore.version.value = CodeStore.version.value + 1
    }
}
