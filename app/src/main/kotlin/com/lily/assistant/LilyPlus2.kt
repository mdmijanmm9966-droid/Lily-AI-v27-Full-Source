package com.lily.assistant

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * In-App Quick Update & Patch Hub screen + remaining document items:
 * Browser Agent, Task Queue/Checkpoint, Permission Dashboard + PIN, Breaking-news rules.
 * Audio kit untouched.
 */

@Composable
fun LilyPlus2Screen(kind: String, onClose: () -> Unit) {
    if (kind == "browser") { BrowserBody(onClose); return }
    if (kind == "gmail") { GmailScreen(onClose); return }
    if (kind == "codex") { LilyCodeScreen(onClose); return }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF14102B)).verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(onClick = onClose) { Text("‹ বন্ধ") }
        when (kind) {
            "queue" -> QueueBody()
            "perm" -> PermBody()
            "newsalert" -> NewsAlertBody()
            "patch" -> LivePatchBody()
        }
    }
}

@Composable
fun LivePatchBody() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var patchUrl by remember { mutableStateOf(Prefs.get(ctx, "live_patch_url", "")) }
    var patchText by remember { mutableStateOf(LivePatchManager.currentRaw(ctx).ifBlank { LivePatchManager.SAMPLE_JSON }) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var histVersion by remember { mutableIntStateOf(0) }
    val history = remember(histVersion) { LivePatchManager.history(ctx) }

    Text("⚡ ইন-অ্যাপ ছোট আপডেট (Patch Hub)", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("APK বারবার রিবিল্ড না করেই এখান থেকে নতুন রুলস, কুইক কমান্ড, কথার নির্দেশনা ও মডেল আপডেট দিতে পারবে।", color = Color(0xFFB9B3D9), fontSize = 13.sp)
    Text("বর্তমান প্যাচ ভার্সন: ${LivePatchManager.patchVersion(ctx)}", color = Color(0xFF7DFFCB), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

    OutlinedTextField(
        value = patchUrl,
        onValueChange = { patchUrl = it },
        label = { Text("Remote JSON Patch URL (GitHub Raw / https://)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Button(
        enabled = !busy && patchUrl.isNotBlank(),
        onClick = {
            busy = true; status = "প্যাচ ডাউনলোড হচ্ছে..."
            scope.launch {
                val res = withContext(Dispatchers.IO) { LivePatchManager.fetchAndApply(ctx, patchUrl) }
                status = res.getOrElse { "❌ ${it.message}" }
                if (res.isSuccess) {
                    patchText = LivePatchManager.currentRaw(ctx)
                    histVersion++
                    Assistant.stop()
                }
                busy = false
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text("🌐 লিংক থেকে প্যাচ আপডেট করো") }

    HorizontalDivider(color = Color(0x33FFFFFF))

    Text("অথবা নিচে সরাসরি JSON প্যাচ পেস্ট/এডিট করো:", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = patchText,
        onValueChange = { patchText = it },
        label = { Text("live_patch.json") },
        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
        minLines = 7,
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = {
                val res = LivePatchManager.applyJson(ctx, patchText, "manual")
                status = res.getOrElse { "❌ ${it.message}" }
                if (res.isSuccess) {
                    histVersion++
                    Assistant.stop()
                }
            },
            modifier = Modifier.weight(1f)
        ) { Text("✅ অ্যাপ্লাই করো") }
        OutlinedButton(
            enabled = LivePatchManager.hasBackup(ctx),
            onClick = {
                val res = LivePatchManager.rollback(ctx)
                status = res.getOrElse { "❌ ${it.message}" }
                if (res.isSuccess) {
                    patchText = LivePatchManager.currentRaw(ctx).ifBlank { LivePatchManager.SAMPLE_JSON }
                    histVersion++
                    Assistant.stop()
                }
            }
        ) { Text("↩ Rollback") }
    }
    OutlinedButton(
        onClick = {
            LivePatchManager.clearAll(ctx)
            patchText = LivePatchManager.SAMPLE_JSON
            histVersion++
            status = "🧹 সব প্যাচ রিসেট হয়েছে"
            Assistant.stop()
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text("রিসেট / প্যাচ মুছে ফেলো") }

    if (status.isNotBlank()) Text(status, color = Color(0xFFEDE9FF), fontSize = 13.sp)

    if (history.isNotEmpty()) {
        Text("📜 প্যাচ হিস্ট্রি", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        history.take(8).forEach { line ->
            Text("• $line", color = Color(0xFFB9B3D9), fontSize = 12.sp)
        }
    }
}

private fun escapeJsString(input: String): String =
    input.replace("\\", "\\\\")
        .replace("'", "\\'")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "")

@Composable
private fun BrowserBody(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("https://www.google.com") }
    var clickText by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var web by remember { mutableStateOf<WebView?>(null) }
    var activeSr by remember { mutableStateOf<android.speech.SpeechRecognizer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            try { activeSr?.destroy() } catch (_: Exception) {}
            activeSr = null
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF14102B)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onClose) { Text("‹") }
            OutlinedButton(onClick = { web?.goBack() }) { Text("←") }
            OutlinedButton(onClick = { web?.goForward() }) { Text("→") }
            OutlinedButton(onClick = { web?.reload() }) { Text("⟳") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(url, { url = it }, label = { Text("URL / সার্চ") },
                modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = {
                val u = url.trim()
                web?.loadUrl(when {
                    u.startsWith("http") -> u
                    u.contains(".") && !u.contains(" ") -> "https://$u"
                    else -> "https://www.google.com/search?q=" +
                        java.net.URLEncoder.encode(u, "UTF-8")
                })
            }) { Text("Go") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                try { activeSr?.destroy() } catch (_: Exception) {}
                val sr = android.speech.SpeechRecognizer.createSpeechRecognizer(ctx)
                activeSr = sr
                sr.setRecognitionListener(object : android.speech.RecognitionListener {
                    override fun onResults(r: android.os.Bundle?) {
                        clickText = r?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: clickText
                        try { sr.destroy() } catch (_: Exception) {}
                        if (activeSr === sr) activeSr = null
                    }
                    override fun onReadyForSpeech(p: android.os.Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(e: Int) {
                        try { sr.destroy() } catch (_: Exception) {}
                        if (activeSr === sr) activeSr = null
                    }
                    override fun onPartialResults(p: android.os.Bundle?) {}
                    override fun onEvent(t: Int, p: android.os.Bundle?) {}
                })
                sr.startListening(
                    android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                )
            }) { Text("🎤 ভয়েসে ক্লিক") }
            OutlinedTextField(clickText, { clickText = it }, label = { Text("কোন লেখায় ক্লিক?") },
                modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = {
                val t = escapeJsString(clickText.trim())
                web?.evaluateJavascript(
                    "(function(){var els=[...document.querySelectorAll('a,button,[role=button],input[type=submit]')];" +
                    "var e=els.find(x=>(x.innerText||x.value||'').trim()==='$t')||" +
                    "els.find(x=>(x.innerText||x.value||'').includes('$t'));" +
                    "if(e){e.scrollIntoView();e.click();return 'clicked'}return 'notfound'})()") { r ->
                    summary = if (r.contains("clicked")) "✅ ক্লিক হয়েছে: $clickText"
                              else "⚠ ওই লেখা পেজে পাইনি"
                }
            }) { Text("ক্লিক করো") }
            OutlinedButton(onClick = {
                web?.evaluateJavascript("document.body.innerText.slice(0,6000)") { r ->
                    val text = r.trim('"').replace("\\n", "\n")
                    summary = "পড়ছি..."
                    scope.launch {
                        summary = try {
                            withContext(Dispatchers.IO) {
                                ApiProviders.chatDual(ctx, Prefs.systemPrompt(ctx), listOf(
                                    "user" to "এই পেজটা বাংলায় সংক্ষেপে বুঝিয়ে দাও:\n$text"))
                            }
                        } catch (e: Exception) { "⚠ ${e.message}" }
                    }
                }
            }) { Text("পেজ পড়ে বলো") }
        }
        if (summary.isNotBlank())
            Text(summary, color = Color(0xFFEDE9FF), fontSize = 13.sp,
                modifier = Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState()))
        AndroidView(factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                webViewClient = WebViewClient()
                loadUrl(url); web = this
            }
        }, modifier = Modifier.fillMaxWidth().weight(1f))
        Text("CAPTCHA/লগইন এলে Lily থামবে — তুমি নিজে করে দেবে, bypass হবে না।",
            color = Color(0xFFB9B3D9), fontSize = 12.sp)
    }
}

@Composable
private fun QueueBody() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var queue by remember {
        mutableStateOf(Prefs.get(ctx, "auto_queue").split("\n").filter { it.isNotBlank() })
    }
    var busy by remember { mutableStateOf(false) }
    fun save() = Prefs.put(ctx, "auto_queue", queue.joinToString("\n"))
    Text("📋 Task Queue / Checkpoint", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("কাজ জমা রাখো — অ্যাপ বন্ধ/ফোন রিস্টার্ট হলেও queue থেকে যাবে, পরে চালালে সেখান থেকেই শুরু হবে।",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
    OutlinedTextField(input, { input = it }, label = { Text("নতুন কাজ") },
        modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(onClick = {
        if (input.isNotBlank()) { queue = queue + input.trim(); input = ""; save() }
    }, modifier = Modifier.fillMaxWidth()) { Text("Queue-তে যোগ করো") }
    queue.forEachIndexed { i, t ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${i + 1}. $t", color = Color(0xFFEDE9FF), modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { queue = queue.filterIndexed { j, _ -> j != i }; save() }) {
                Text("বাদ")
            }
        }
    }
    Button(enabled = !busy && queue.isNotEmpty(), onClick = {
        busy = true
        scope.launch {
            while (queue.isNotEmpty()) {
                val task = queue.first()
                val r = try {
                    withContext(Dispatchers.IO) {
                        ApiProviders.chatDual(ctx, Prefs.systemPrompt(ctx), listOf(
                            "user" to "কাজটা সম্পন্ন করে রিপোর্ট দাও বাংলায়। অনুমতি লাগলে থেমে চাও: $task"))
                    }
                } catch (e: Exception) { "⚠ ${e.message}" }
                Prefs.put(ctx, "auto_report", r)
                lilyNotifyDone(ctx, "✅ বস, queue-র কাজ শেষ", "$task — ${r.take(200)}")
                queue = queue.drop(1); save()   // checkpoint after every task
            }
            busy = false
        }
    }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "চলছে..." else "▶ Queue চালাও") }
}

@Composable
private fun PermBody() {
    val ctx = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    fun granted(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    Text("🔐 Permission Dashboard + PIN", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    listOf(
        "🎤 মাইক" to android.Manifest.permission.RECORD_AUDIO,
        "📷 ক্যামেরা" to android.Manifest.permission.CAMERA,
        "📍 লোকেশন" to android.Manifest.permission.ACCESS_FINE_LOCATION,
        "👥 কন্টাক্ট" to android.Manifest.permission.READ_CONTACTS,
        "📞 কল" to android.Manifest.permission.CALL_PHONE,
        "✉ SMS" to android.Manifest.permission.SEND_SMS
    ).forEach { (label, p) ->
        Text("$label — ${if (granted(p)) "✅ দেওয়া আছে" else "❌ দেওয়া নেই"}",
            color = Color(0xFFEDE9FF), fontSize = 15.sp)
    }
    Text("♿ Accessibility — ${AccessibilityStatus.statusLabel(ctx)}",
        color = Color(0xFFEDE9FF), fontSize = 15.sp)
    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        modifier = Modifier.fillMaxWidth()) { Text("Accessibility সেটিং খোলো") }
    OutlinedButton(onClick = {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:" + ctx.packageName)))
    }, modifier = Modifier.fillMaxWidth()) { Text("অ্যাপ অনুমতি / ব্যাটারি (Unrestricted করো)") }
    Spacer(Modifier.height(8.dp))
    Text("🔑 App PIN", color = Color.White, fontWeight = FontWeight.Bold)
    OutlinedTextField(pin, { pin = it.filter { c -> c.isDigit() }.take(6) },
        label = { Text("নতুন PIN (৪-৬ সংখ্যা)") }, singleLine = true,
        modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            if (pin.length >= 4) {
                Prefs.put(ctx, "app_pin_hash",
                    java.security.MessageDigest.getInstance("SHA-256")
                        .digest(pin.toByteArray()).joinToString("") { "%02x".format(it) })
                msg = "✅ PIN সেট হয়েছে — পরেরবার অ্যাপ খুললে PIN চাইবে"
            } else msg = "⚠ কমপক্ষে ৪ সংখ্যা দাও"
        }) { Text("PIN সেট") }
        OutlinedButton(onClick = { Prefs.put(ctx, "app_pin_hash", ""); msg = "PIN বাদ দেওয়া হয়েছে" }) {
            Text("PIN বাদ")
        }
    }
    if (msg.isNotBlank()) Text(msg, color = Color(0xFFEDE9FF), fontSize = 14.sp)
}

@Composable
private fun NewsAlertBody() {
    val ctx = LocalContext.current
    var breaking by remember { mutableStateOf(Prefs.get(ctx, "news_breaking", "1") == "1") }
    var quiet by remember { mutableStateOf(Prefs.get(ctx, "news_quiet", "0") == "1") }
    Text("📰 Breaking News নিয়ম", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Text("একই খবর বারবার alert দেবে না। নতুন গুরুত্বপূর্ণ হেডলাইন এলেই শুধু জানাবে।",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Breaking alert", color = Color.White)
        Switch(breaking, { breaking = it; Prefs.put(ctx, "news_breaking", if (it) "1" else "0") })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Quiet hours (রাত ১১টা–সকাল ৭টা চুপ)", color = Color.White)
        Switch(quiet, { quiet = it; Prefs.put(ctx, "news_quiet", if (it) "1" else "0") })
    }
    Text("শেষ জানানো হেডলাইন: ${Prefs.get(ctx, "news_last_alert", "—")}",
        color = Color(0xFFB9B3D9), fontSize = 13.sp)
}

@Composable
fun GmailScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row { TextButton(onClick = onBack) { Text("← ফিরুন") }; Text("📧 Gmail — লগইন করে মেইল চেক/ডিলিট", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp)) }
        Text("নিজের Gmail-এ লগইন করুন (পাসওয়ার্ড Lily রাখে না)। ফালতু মেইল সিলেক্ট করে Delete চাপুন।", fontSize = 12.sp)
        AndroidView(factory = { c -> WebView(c).apply {
            settings.javaScriptEnabled = true; settings.domStorageEnabled = true
            webViewClient = WebViewClient(); loadUrl("https://mail.google.com/mail/u/0/#inbox")
        } }, modifier = Modifier.fillMaxSize())
    }
}
