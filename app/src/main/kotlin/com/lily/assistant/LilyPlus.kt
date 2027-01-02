package com.lily.assistant

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** কাজ শেষ হলে ভয়েস + নোটিফিকেশন দিয়ে জানায়। */
fun lilyNotifyDone(ctx: Context, title: String, body: String) {
    try {
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel(
            "lily_done", "Lily কাজ শেষ", android.app.NotificationManager.IMPORTANCE_HIGH))
        val n = android.app.Notification.Builder(ctx, "lily_done")
            .setSmallIcon(R.drawable.lily_logo)
            .setContentTitle(title).setContentText(body.take(180))
            .setStyle(android.app.Notification.BigTextStyle().bigText(body.take(500)))
            .setAutoCancel(true).build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), n)
    } catch (_: Exception) {}
    // Voice: if Lily Live চলছে তাকে বলতে বলো, নাহলে TTS
    try {
        if (AppState.mode.value == Mode.ACTIVE) {
            Assistant.sendText("বসকে ভয়েসে জানাও: $title। $body")
            return
        }
    } catch (_: Exception) {}
    try {
        var tts: android.speech.tts.TextToSpeech? = null
        tts = android.speech.tts.TextToSpeech(ctx.applicationContext) { st ->
            if (st == android.speech.tts.TextToSpeech.SUCCESS) {
                tts?.language = java.util.Locale("bn", "BD")
                val eKey = Prefs.get(ctx, "elevenlabs_api_key")
                val eVoice = Prefs.get(ctx, "elevenlabs_voice_id")
                com.lily.ai.voice.LilyElevenLabsSpeaker.speak(ctx, "$title। $body", eKey, eVoice)
            }
        }
    } catch (_: Exception) {}
}

/** Assistant Plus additions: Auto Task Engine, Download Manager, Background picker.
 *  Audio/Gemini Live kit is untouched. */

@Composable
fun LilyPlusScreen(kind: String, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF14102B)).verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(onClick = onClose) { Text("‹ বন্ধ") }
        when (kind) {
            "auto" -> AutoTaskBody()
            "download" -> DownloadBody()
            "bg" -> BackgroundBody()
            "product" -> ProductBody()
        }
    }
}

@Composable
private fun AutoTaskBody() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var goal by remember { mutableStateOf(Prefs.get(ctx, "auto_goal")) }
    var plan by remember { mutableStateOf(Prefs.get(ctx, "auto_plan")) }
    var report by remember { mutableStateOf(Prefs.get(ctx, "auto_report")) }
    var busy by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    Text("🤖 Auto Mode — Task Engine", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("বড় কাজ দাও — Lily ধাপে ভাগ করে পরিকল্পনা বানাবে, ধাপে ধাপে কাজ করে রিপোর্ট দেবে। " +
        "পেমেন্ট/পোস্ট/মেসেজ পাঠানোর আগে অনুমতি চাইবে।",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
    OutlinedTextField(goal, { goal = it }, label = { Text("কাজটা লেখো") },
        modifier = Modifier.fillMaxWidth(), minLines = 2)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !busy, onClick = {
            busy = true; paused = false
            Prefs.put(ctx, "auto_goal", goal)
            scope.launch {
                try {
                    val p = withContext(Dispatchers.IO) {
                        ApiProviders.chatDual(ctx, Prefs.systemPrompt(ctx), listOf(
                            "user" to "এই কাজটাকে সর্বোচ্চ ১০টা ছোট ধাপে ভাগ করে নম্বর দিয়ে পরিকল্পনা দাও, বাংলায়: $goal"))
                    }
                    plan = p; Prefs.put(ctx, "auto_plan", p)
                    if (!paused) {
                        val r = withContext(Dispatchers.IO) {
                            ApiProviders.chatDual(ctx, Prefs.systemPrompt(ctx), listOf(
                                "user" to "পরিকল্পনা অনুযায়ী কাজটা সম্পন্ন করে চূড়ান্ত রিপোর্ট দাও বাংলায়। " +
                                    "যে ধাপে অনুমতি লাগবে (পেমেন্ট/পোস্ট/মেসেজ) সেখানে থেমে অনুমতি চাও।\n" +
                                    "কাজ: $goal\nপরিকল্পনা:\n$p"))
                        }
                        report = r; Prefs.put(ctx, "auto_report", r)
                        lilyNotifyDone(ctx, "✅ বস, কাজ শেষ", r.take(300))
                    }
                } catch (e: Exception) { report = "⚠ ${e.message} — আবার চেষ্টা করো (Retry)"; lilyNotifyDone(ctx, "⚠ বস, কাজে সমস্যা", report) }
                busy = false
            }
        }) { Text(if (busy) "কাজ চলছে..." else "▶ Auto শুরু") }
        OutlinedButton(onClick = { paused = true }) { Text("⏸ Pause") }
    }
    if (plan.isNotBlank()) {
        Text("📋 পরিকল্পনা", color = Color.White, fontWeight = FontWeight.Bold)
        Text(plan, color = Color(0xFFEDE9FF), fontSize = 14.sp)
    }
    if (report.isNotBlank()) {
        Text("✅ রিপোর্ট", color = Color.White, fontWeight = FontWeight.Bold)
        Text(report, color = Color(0xFFEDE9FF), fontSize = 14.sp)
    }
}

@Composable
private fun DownloadBody() {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    Text("⬇ Download Manager", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("বৈধ সরাসরি লিংক দিলে Downloads ফোল্ডারে নামবে। DRM/paywall পাশ কাটানো হবে না।",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
    OutlinedTextField(url, { url = it }, label = { Text("https://... লিংক") },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(onClick = {
        val u = url.trim()
        if (!u.startsWith("https://")) { msg = "⚠ শুধু https লিংক চলবে"; return@Button }
        try {
            val name = Uri.parse(u).lastPathSegment?.ifBlank { "lily-download" } ?: "lily-download"
            val req = DownloadManager.Request(Uri.parse(u))
                .setTitle("Lily: $name").setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            msg = "✅ ডাউনলোড শুরু — notification-এ অগ্রগতি দেখবে, স্ক্রিন লক থাকলেও চলবে"
        } catch (e: Exception) { msg = "⚠ ${e.message}" }
    }, modifier = Modifier.fillMaxWidth()) { Text("ডাউনলোড শুরু করো") }
    if (msg.isNotBlank()) Text(msg, color = Color(0xFFEDE9FF), fontSize = 14.sp)
}

@Composable
private fun BackgroundBody() {
    val ctx = LocalContext.current
    var choice by remember { mutableStateOf(Prefs.get(ctx, "bg_choice", "main")) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            Prefs.put(ctx, "bg_custom", uri.toString())
            Prefs.put(ctx, "bg_choice", "custom"); choice = "custom"
            AppState.bgTick.value++
        }
    }
    Text("🖼 Background", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("যখন যেটা ইচ্ছা ব্যবহার করো — নিজের ছবিও দেওয়া যাবে।",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
    listOf("circuit" to "🔵 Circuit (স্ক্রিনশটের মতো)", "main" to "🌅 মূল ব্যাকগ্রাউন্ড", "logo" to "💜 Lily লোগো ব্যাকগ্রাউন্ড",
           "dark" to "🌌 ডার্ক গ্রেডিয়েন্ট").forEach { (id, label) ->
        val sel = choice == id
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (sel) Color(0xFF8E7CF3) else Color(0xFF241C47))
            .clickable {
                choice = id; Prefs.put(ctx, "bg_choice", id); AppState.bgTick.value++
            }.padding(14.dp)) {
            Text((if (sel) "● " else "○ ") + label, color = Color.White, fontSize = 16.sp)
        }
    }
    Button(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
        Text("📷 নিজের ছবি দাও (Custom)")
    }
}

@Composable
private fun ProductBody() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Text("🛍 Product Price Research", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("পণ্যের নাম/মডেল লেখো — Lily সম্ভাব্য দাম-পরিসর (BDT), কোথায় পাওয়া যাবে আর সতর্কতা জানাবে। " +
        "ছবি থেকে যাচাই করতে ক্যামেরা কিট ব্যবহার করো।",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
    OutlinedTextField(name, { name = it }, label = { Text("পণ্যের নাম / মডেল") },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            out = try {
                withContext(Dispatchers.IO) {
                    ApiProviders.chatDual(ctx, Prefs.systemPrompt(ctx), listOf(
                        "user" to "বাংলাদেশে এই পণ্যের সম্ভাব্য দাম-পরিসর BDT-তে, কোথায় পাওয়া যায়, " +
                            "কেনার আগে কী যাচাই করতে হবে — বাংলায় বলো। নিশ্চিত দাম দাবি করো না: $name"))
                }
            } catch (e: Exception) { "⚠ ${e.message}" }
            busy = false
        }
    }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "খুঁজছি..." else "দাম খুঁজো") }
    if (out.isNotBlank()) Text(out, color = Color(0xFFEDE9FF), fontSize = 14.sp)
}
