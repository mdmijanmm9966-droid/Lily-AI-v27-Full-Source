package com.lily.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.MediaStore
import android.telephony.SmsManager
import android.util.Base64
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/*
 * TASK BOX: the user drops jobs into a box and goes on using the phone. A foreground service works through them
 * one by one in the background and keeps every result in the box. Jobs are saved in files/taskbox.json, so they
 * survive the app being closed or the phone being restarted (unfinished ones continue the next time Lili opens).
 *
 * Job kinds:
 *   bg_edit : photos -> background removed / changed (Gemini image model)
 *   design  : a written idea (+ optional reference photos) -> design pictures (Gemini image model)
 *   sms     : one text -> many numbers (real SMS, sent from the background)
 *   web     : find information, links, prices, song links... with live Google search (Gemini)
 *   code    : the coder sub-agent: describe a piece of software -> plan, all files, self-review, ZIP (see CodeAgent.kt)
 */

// ------------------------------------------------------------------ data

data class TaskItem(
    val id: String,
    val kind: String,
    val title: String,
    val prompt: String,
    val inputs: List<String>,      // photo file names in taskbox/in
    val numbers: List<String>,     // sms
    val count: Int,                // design: how many pictures
    val status: String,            // queued | running | done | failed
    val progress: String,
    val results: List<String>,     // "file:<name>" (in taskbox/out) or plain text
    val error: String,
    val tries: Int,
    val createdAt: Long,
    val finishedAt: Long
)

/** The job was deleted while it ran: stop without an error. */
internal class Gone : Exception()
/** An error that retrying cannot fix (missing key or permission). */
class FatalTask(msg: String) : Exception(msg)

object TaskStore {
    val version = mutableStateOf(0)
    private var cache: MutableList<TaskItem>? = null

    private fun file(c: Context) = File(c.filesDir, "taskbox.json")
    fun root(c: Context): File = File(c.filesDir, "taskbox").apply { mkdirs() }
    fun inDir(c: Context): File = File(root(c), "in").apply { mkdirs() }
    fun outDir(c: Context): File = File(root(c), "out").apply { mkdirs() }

    private fun toJson(t: TaskItem) = JSONObject()
        .put("id", t.id).put("kind", t.kind).put("title", t.title).put("prompt", t.prompt)
        .put("inputs", JSONArray(t.inputs)).put("numbers", JSONArray(t.numbers)).put("count", t.count)
        .put("status", t.status).put("progress", t.progress).put("results", JSONArray(t.results))
        .put("error", t.error).put("tries", t.tries).put("createdAt", t.createdAt).put("finishedAt", t.finishedAt)

    private fun strs(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

    private fun fromJson(o: JSONObject) = TaskItem(
        id = o.optString("id"), kind = o.optString("kind"), title = o.optString("title"), prompt = o.optString("prompt"),
        inputs = strs(o.optJSONArray("inputs")), numbers = strs(o.optJSONArray("numbers")), count = o.optInt("count", 1),
        status = o.optString("status", "queued"), progress = o.optString("progress"), results = strs(o.optJSONArray("results")),
        error = o.optString("error"), tries = o.optInt("tries"), createdAt = o.optLong("createdAt"), finishedAt = o.optLong("finishedAt")
    )

    @Synchronized private fun load(c: Context): MutableList<TaskItem> {
        cache?.let { return it }
        val list = mutableListOf<TaskItem>()
        try {
            val f = file(c)
            if (f.exists()) {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) {
                    val t = fromJson(a.getJSONObject(i))
                    // a job that was "running" when the process died goes back in the queue
                    list.add(if (t.status == "running") t.copy(status = "queued", progress = "আবার শুরু হবে") else t)
                }
            }
        } catch (_: Exception) {}
        cache = list
        return list
    }

    @Synchronized private fun persist(c: Context) {
        try {
            val a = JSONArray()
            load(c).forEach { a.put(toJson(it)) }
            file(c).writeText(a.toString())
        } catch (_: Exception) {}
        version.value = version.value + 1
    }

    @Synchronized fun all(c: Context): List<TaskItem> = load(c).toList()
    @Synchronized fun get(c: Context, id: String): TaskItem? = load(c).firstOrNull { it.id == id }

    @Synchronized fun add(c: Context, t: TaskItem) { load(c).add(t); persist(c) }

    @Synchronized fun update(c: Context, id: String, f: (TaskItem) -> TaskItem): TaskItem? {
        val l = load(c)
        val i = l.indexOfFirst { it.id == id }
        if (i < 0) return null
        l[i] = f(l[i]); persist(c)
        return l[i]
    }

    @Synchronized fun remove(c: Context, id: String) {
        val l = load(c)
        val t = l.firstOrNull { it.id == id } ?: return
        t.inputs.forEach { File(inDir(c), it).delete() }
        t.results.filter { it.startsWith("file:") }.forEach { File(outDir(c), it.removePrefix("file:")).delete() }
        t.results.filter { it.startsWith("zip:") }.forEach { File(outDir(c), it.removePrefix("zip:")).delete() }
        t.results.filter { it.startsWith("code:") }.forEach { File(File(c.filesDir, "projects"), it.removePrefix("code:")).delete() }
        l.remove(t); persist(c)
    }
}

// ------------------------------------------------------------------ image model

/** Gemini models that can make or edit pictures. Any model name works; with no name set, the best one of the user's own key is found and used. */
object GeminiImage {
    @Volatile var lastUsed = ""
    private var listed: List<String> = emptyList()
    private var listedAt = 0L
    private val bad = HashMap<String, Long>()
    private const val BAD_MS = 10 * 60 * 1000L

    private fun ver(n: String): Double {
        val v = Regex("""(\d+)(?:\.(\d+))?""").find(n.removePrefix("gemini-"))
        val big = v?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val small = v?.groupValues?.get(2)?.toDoubleOrNull() ?: 0.0
        return big + small / 100.0 + (if (n.contains("flash")) 0.0001 else 0.0)
    }

    /** Picture-capable models of the user's key, newest first. Cached for 30 minutes. */
    @Synchronized fun discovered(ctx: Context, force: Boolean = false): List<String> {
        if (!force && listed.isNotEmpty() && System.currentTimeMillis() - listedAt < 30 * 60 * 1000L) return listed
        val key = Prefs.apiKey(ctx)
        if (key.isBlank()) return emptyList()
        return try {
            listed = Gemini.models(key).lines().map { it.trim() }
                .filter { it.startsWith("gemini") && it.contains("image") && !it.contains("embed") && !it.contains("live") }
                .sortedByDescending { ver(it) }
            listedAt = System.currentTimeMillis()
            listed
        } catch (_: Exception) { listed }
    }

    private fun candidates(ctx: Context): List<String> {
        val out = LinkedHashSet<String>()
        Prefs.get(ctx, "img_model").trim().removePrefix("models/").takeIf { it.isNotBlank() }?.let { out.add(it) }
        if (lastUsed.isNotBlank()) out.add(lastUsed)
        out.addAll(discovered(ctx))
        out.add("gemini-2.5-flash-image")   // last resort when the list could not be fetched
        val now = System.currentTimeMillis()
        val ok = out.filter { (bad[it] ?: 0L) + BAD_MS < now }
        return (ok.ifEmpty { out.toList() }).take(6)
    }

    /** One picture in -> bytes out (or a new picture from the prompt alone when [images] is empty). */
    fun run(ctx: Context, prompt: String, images: List<Bitmap>): Pair<ByteArray, String> {
        val key = Prefs.apiKey(ctx)
        if (key.isBlank()) throw FatalTask("আগে Settings > Connections-এ Gemini key দাও")
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        for (b in images) {
            val bos = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 90, bos)
            parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg")
                .put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))))
        }
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
        var last = "কোনো ছবির মডেল পাওয়া যায়নি"
        for (m in candidates(ctx)) {
            val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 20000; c.readTimeout = 120000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                if (text.contains("API_KEY_INVALID") || text.contains("API key not valid")) throw FatalTask("Gemini key ভুল")
                last = "HTTP $code (মডেল: $m) ${text.take(140)}"
                bad[m] = System.currentTimeMillis()
                continue
            }
            val ps = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            var said = ""
            if (ps != null) for (i in 0 until ps.length()) {
                val p = ps.getJSONObject(i)
                val inl = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                if (inl != null && inl.optString("data").isNotBlank()) {
                    val mime = inl.optString("mimeType").ifBlank { inl.optString("mime_type") }.ifBlank { "image/png" }
                    lastUsed = m; bad.remove(m)
                    return Base64.decode(inl.getString("data"), Base64.DEFAULT) to mime
                }
                if (!p.optBoolean("thought", false)) said += p.optString("text")
            }
            last = "মডেল $m ছবি দেয়নি. ${said.take(120)}"
            bad[m] = System.currentTimeMillis()
        }
        throw Exception(last)
    }
}

// ------------------------------------------------------------------ runner

object TaskBox {
    private const val CH_RUN = "lili_taskbox_run"
    private const val CH_DONE = "lili_taskbox_done"
    const val MAX_TRIES = 3

    fun kick(ctx: Context) {
        try { ctx.startForegroundService(Intent(ctx, TaskService::class.java)) } catch (_: Exception) {}
    }

    /** Called when Lili opens: unfinished jobs go on. */
    fun resume(ctx: Context) { if (TaskStore.all(ctx).any { it.status == "queued" }) kick(ctx) }

    fun newTask(
        ctx: Context, kind: String, title: String, prompt: String,
        inputs: List<String> = emptyList(), numbers: List<String> = emptyList(), count: Int = 1
    ): TaskItem {
        val t = TaskItem(
            id = UUID.randomUUID().toString().take(8), kind = kind, title = title, prompt = prompt,
            inputs = inputs, numbers = numbers, count = count.coerceIn(1, 4), status = "queued", progress = "অপেক্ষায়",
            results = emptyList(), error = "", tries = 0, createdAt = System.currentTimeMillis(), finishedAt = 0L
        )
        TaskStore.add(ctx, t)
        kick(ctx)
        return t
    }

    fun retry(ctx: Context, id: String) {
        TaskStore.update(ctx, id) { it.copy(status = "queued", tries = 0, error = "", progress = "আবার অপেক্ষায়") }
        kick(ctx)
    }

    /** Copies picked photos into the box (scaled, as JPEG) and returns their file names. */
    fun importImages(ctx: Context, uris: List<Uri>): List<String> {
        val out = ArrayList<String>()
        for (u in uris) {
            try {
                val bmp = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } ?: continue
                val name = "in_" + UUID.randomUUID().toString().take(8) + ".jpg"
                File(TaskStore.inDir(ctx), name).outputStream().use { fit(bmp, 2048).compress(Bitmap.CompressFormat.JPEG, 92, it) }
                out.add(name)
            } catch (_: Exception) {}
        }
        return out
    }

    private fun fit(b: Bitmap, maxSide: Int): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= maxSide) return b
        val s = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
    }

    private fun readIn(ctx: Context, name: String): Bitmap? =
        BitmapFactory.decodeFile(File(TaskStore.inDir(ctx), name).path)?.let { fit(it, 1536) }

    private fun saveOut(ctx: Context, id: String, idx: Int, bytes: ByteArray, mime: String): String {
        val ext = when { mime.contains("jpeg") || mime.contains("jpg") -> "jpg"; mime.contains("webp") -> "webp"; else -> "png" }
        val name = "${id}_${idx + 1}.$ext"
        File(TaskStore.outDir(ctx), name).writeBytes(bytes)
        return name
    }

    internal fun addResult(ctx: Context, id: String, r: String) {
        TaskStore.update(ctx, id) { it.copy(results = it.results + r) } ?: throw Gone()
    }

    /** Does one job. Partial results are kept, so a retry goes on where it stopped. */
    fun run(ctx: Context, id: String, say: (String) -> Unit) {
        val t = TaskStore.get(ctx, id) ?: throw Gone()
        when (t.kind) {
            "bg_edit" -> {
                val bg = t.prompt.ifBlank { "সাদা" }
                val p = "Remove the background of this image completely and keep the main subject exactly as it is, with clean sharp edges and nothing cut off. " +
                    "Put the subject on a plain solid background of this colour or style: $bg. Do not change, redraw or restyle the subject. Return only the edited image."
                for (i in t.results.size until t.inputs.size) {
                    say("ছবি ${i + 1}/${t.inputs.size}")
                    val bmp = readIn(ctx, t.inputs[i]) ?: throw FatalTask("ছবি ${i + 1} পড়া যায়নি")
                    val (bytes, mime) = GeminiImage.run(ctx, p, listOf(bmp))
                    addResult(ctx, id, "file:" + saveOut(ctx, id, i, bytes, mime))
                }
            }
            "design" -> {
                val refs = t.inputs.mapNotNull { readIn(ctx, it) }
                val p = "Create a finished, professional design image for this brief: ${t.prompt}. " +
                    (if (refs.isNotEmpty()) "Use the attached image(s) as reference. " else "") +
                    "Return the image only, with any text in it spelled correctly."
                for (i in t.results.size until t.count) {
                    say("ডিজাইন ${i + 1}/${t.count}")
                    val (bytes, mime) = GeminiImage.run(ctx, p + " (variation ${i + 1})", refs)
                    addResult(ctx, id, "file:" + saveOut(ctx, id, i, bytes, mime))
                }
            }
            "sms" -> {
                if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED)
                    throw FatalTask("SMS পাঠানোর অনুমতি নেই (Settings > Background ও সব অনুমতি)")
                val sm = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
                for (i in t.results.size until t.numbers.size) {
                    say("SMS ${i + 1}/${t.numbers.size}")
                    val n = t.numbers[i]
                    try {
                        sm.sendMultipartTextMessage(n, null, sm.divideMessage(t.prompt), null, null)
                        addResult(ctx, id, "✅ $n এ পাঠানো হয়েছে")
                    } catch (e: SecurityException) { throw FatalTask("SMS অনুমতি নেই") }
                    Thread.sleep(2500)
                }
            }
            "web" -> {
                if (t.results.isEmpty()) {
                    say("ইন্টারনেটে খুঁজছি...")
                    val a = WebTools.ask(ctx, t.prompt + "\nGive direct links (full URLs) wherever useful.", brief = false)
                    addResult(ctx, id, a)
                }
            }
            "code" -> CodeAgent.run(ctx, id, say)
            else -> throw FatalTask("অজানা কাজ: ${t.kind}")
        }
    }

    // ---- notifications
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    @Suppress("DEPRECATION")
    fun runningNotification(c: Context, text: String): Notification {
        nm(c).createNotificationChannel(NotificationChannel(CH_RUN, "Lili Task Box", NotificationManager.IMPORTANCE_LOW))
        val b = Notification.Builder(c, CH_RUN)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("📦 লিলি কাজ করছে")
            .setContentText(text).setOngoing(true)
        c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            b.setContentIntent(PendingIntent.getActivity(c, 0, it, PendingIntent.FLAG_IMMUTABLE))
        }
        return b.build()
    }

    @Suppress("DEPRECATION")
    fun notifyDone(c: Context, title: String, ok: Boolean, note: String) {
        nm(c).createNotificationChannel(NotificationChannel(CH_DONE, "Lili Task Box শেষ", NotificationManager.IMPORTANCE_DEFAULT))
        val b = Notification.Builder(c, CH_DONE)
            .setSmallIcon(if (ok) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (ok) "✅ কাজ শেষ: $title" else "❌ কাজ হয়নি: $title")
            .setContentText(note).setAutoCancel(true)
        c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            b.setContentIntent(PendingIntent.getActivity(c, 1, it, PendingIntent.FLAG_IMMUTABLE))
        }
        nm(c).notify((System.currentTimeMillis() % 100000).toInt() + 100, b.build())
    }

    // ---- results
    fun saveToGallery(ctx: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val mime = if (f.name.endsWith("jpg")) "image/jpeg" else if (f.name.endsWith("webp")) "image/webp" else "image/png"
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, f.name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Lili")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return false
            ctx.contentResolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
            true
        } catch (_: Exception) { false }
    }
}

/** Foreground service: works through the queue even when Lili is closed or the screen is off. */
class TaskService : Service() {
    private var worker: Thread? = null
    private var wake: PowerManager.WakeLock? = null
    @Volatile private var again = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = TaskBox.runningNotification(this, "শুরু হচ্ছে...")
        if (Build.VERSION.SDK_INT >= 29) startForeground(21, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(21, n)
        if (worker?.isAlive == true) again = true
        else worker = Thread { work() }.also { it.start() }
        return START_STICKY
    }

    private fun show(text: String) {
        try { getSystemService(NotificationManager::class.java).notify(21, TaskBox.runningNotification(this, text)) } catch (_: Exception) {}
    }

    private fun work() {
        val c = applicationContext
        try {
            try {
                wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lili:taskbox").also { it.acquire(2 * 60 * 60 * 1000L) }
            } catch (_: Exception) {}
            while (true) {
                val t = TaskStore.all(c).firstOrNull { it.status == "queued" }
                if (t == null) { if (again) { again = false; continue } else break }
                val left = TaskStore.all(c).count { it.status == "queued" }
                TaskStore.update(c, t.id) { it.copy(status = "running", progress = "শুরু...", error = "") }
                show("${t.title} (বাকি $left)")
                try {
                    TaskBox.run(c, t.id) { msg ->
                        TaskStore.update(c, t.id) { it.copy(progress = msg) }
                        show("${t.title}: $msg")
                    }
                    val done = TaskStore.update(c, t.id) { it.copy(status = "done", progress = "শেষ", error = "", finishedAt = System.currentTimeMillis()) }
                    if (done != null) TaskBox.notifyDone(c, t.title, true, "${done.results.size}টা ফলাফল বক্সে জমা আছে")
                } catch (e: Gone) {
                    // deleted while running
                } catch (e: FatalTask) {
                    TaskStore.update(c, t.id) { it.copy(status = "failed", error = e.message ?: "ব্যর্থ", progress = "ব্যর্থ", finishedAt = System.currentTimeMillis()) }
                    TaskBox.notifyDone(c, t.title, false, e.message ?: "")
                } catch (e: Exception) {
                    val tries = (TaskStore.get(c, t.id)?.tries ?: 0) + 1
                    if (tries < TaskBox.MAX_TRIES) {
                        TaskStore.update(c, t.id) { it.copy(status = "queued", tries = tries, error = e.message ?: "ত্রুটি", progress = "আবার চেষ্টা হবে ($tries/${TaskBox.MAX_TRIES})") }
                        try { Thread.sleep(30_000L * tries) } catch (_: InterruptedException) {}
                    } else {
                        TaskStore.update(c, t.id) { it.copy(status = "failed", tries = tries, error = e.message ?: "ত্রুটি", progress = "ব্যর্থ", finishedAt = System.currentTimeMillis()) }
                        TaskBox.notifyDone(c, t.title, false, e.message ?: "")
                    }
                }
            }
        } finally {
            try { wake?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        try { wake?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        super.onDestroy()
    }
}

// ------------------------------------------------------------------ voice tools

/** Lets Lili put jobs into the box by voice and read their state. */
object TaskTools {
    private fun ok(m: String) = JSONObject().put("result", m)
    private fun err(m: String) = JSONObject().put("error", m)

    fun declare(arr: JSONArray, behavior: String?) {
        fun f(n: String, d: String, p: Map<String, Pair<String, String>>, r: List<String>) = PhoneTools.fn(n, d, behavior, p, r)
        arr.put(f("task_add",
            "Put a job into the Task Box. It runs in the background while the user does other things, and the result waits in the box (open_panel taskbox). " +
                "kind: web = find info, links, prices, song links with live search (prompt = what to find); " +
                "design = make design pictures from an idea (prompt = the idea, count = how many 1-4); " +
                "code = the CODER AGENT builds software for the user (prompt = full description: what it should do, which language or platform); it plans, writes every file, reviews them and makes a ZIP; use it whenever the user asks you to make a program, app, website, script or bot; " +
                "sms = send one text to many numbers (prompt = the message, numbers = comma separated; say the message and numbers to the user first and wait for yes, then call with confirmed=true). " +
                "Background removal needs the user's photos: tell them to open Task Box and pick photos there.",
            mapOf(
                "kind" to ("STRING" to "web|design|sms|code"),
                "title" to ("STRING" to "short name of the job"),
                "prompt" to ("STRING" to "what to find / the design idea / the sms text"),
                "numbers" to ("STRING" to "sms only: phone numbers separated by commas"),
                "count" to ("INTEGER" to "design only: how many pictures, 1 to 4"),
                "confirmed" to ("BOOLEAN" to "sms only: true after the user said yes")
            ), listOf("kind", "prompt")))
        arr.put(f("task_list", "Tell the state of the jobs in the Task Box: waiting, running, done, failed.", emptyMap(), emptyList()))
    }

    fun handle(ctx: Context, name: String, a: JSONObject): JSONObject? = when (name) {
        "task_add" -> add(ctx, a)
        "task_list" -> {
            val l = TaskStore.all(ctx).sortedByDescending { it.createdAt }.take(15)
            if (l.isEmpty()) ok("the Task Box is empty")
            else ok(l.joinToString("\n") { "- ${it.title}: ${it.status} (${it.progress}), ${it.results.size} results" + if (it.error.isNotBlank() && it.status == "failed") " | error: ${it.error}" else "" })
        }
        else -> null
    }

    private fun add(ctx: Context, a: JSONObject): JSONObject {
        val kind = a.optString("kind").lowercase().trim()
        val prompt = a.optString("prompt").trim()
        if (prompt.isBlank()) return err("prompt is empty")
        val title = a.optString("title").trim().ifBlank { prompt.take(40) }
        return when (kind) {
            "web" -> { TaskBox.newTask(ctx, "web", "🔎 $title", prompt); ok("added. It runs in the background; the answer will be in the Task Box.") }
            "design" -> { TaskBox.newTask(ctx, "design", "🎨 $title", prompt, count = a.optInt("count", 2)); ok("added. The designs will be in the Task Box when ready.") }
            "sms" -> {
                val nums = a.optString("numbers").split(Regex("[,\\s;]+")).map { it.filter { c -> c.isDigit() || c == '+' } }.filter { it.length >= 6 }.distinct()
                if (nums.isEmpty()) return err("no valid phone numbers")
                if (!a.optBoolean("confirmed", false)) return err("first tell the user the text and the ${nums.size} numbers, wait for yes, then call again with confirmed=true")
                TaskBox.newTask(ctx, "sms", "💬 $title (${nums.size} জন)", prompt, numbers = nums)
                ok("added. ${nums.size} SMS will be sent in the background.")
            }
            "code" -> { TaskBox.newTask(ctx, "code", "💻 $title", prompt); ok("the coder agent started in the background. The finished project will be in the Task Box.") }
            else -> err("kind must be web, design, sms or code")
        }
    }
}
