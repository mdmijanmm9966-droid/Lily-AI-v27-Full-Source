package com.lily.assistant

import android.content.Intent
import android.os.Environment
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Read up to [maxBytes] from a ZipInputStream entry safely even when entry.size == -1. */
private fun readEntryText(z: ZipInputStream, maxBytes: Int = 4000): String {
    val bos = ByteArrayOutputStream()
    val buf = ByteArray(1024)
    var total = 0
    while (total < maxBytes) {
        val n = z.read(buf, 0, minOf(buf.size, maxBytes - total))
        if (n <= 0) break
        bos.write(buf, 0, n)
        total += n
    }
    return bos.toString("UTF-8")
}

private fun extractHtmlPreview(result: String): String {
    val regex = Regex("```(?:html|HTML)\\s*\\n([\\s\\S]*?)```")
    val match = regex.find(result)
    if (match != null) return match.groupValues[1].trim()
    val rawLower = result.lowercase()
    if (rawLower.contains("<!doctype html") || rawLower.contains("<html")) {
        val start = rawLower.indexOf("<!doctype html").takeIf { it >= 0 } ?: rawLower.indexOf("<html")
        if (start >= 0) return result.substring(start).trim()
    }
    return "<pre style='white-space:pre-wrap;font-family:monospace;padding:12px;'>" +
        result.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</pre>"
}

/** Coding Expert: A-to-Z problem find, complete code build, preview, ZIP download/share.
 *  Uses the dual API slots from Settings. Audio kit untouched. */
@Composable
fun LilyCodeScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(Prefs.get(ctx, "code_input")) }
    var result by remember { mutableStateOf(Prefs.get(ctx, "code_result")) }
    var busy by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var theme by remember { mutableStateOf(Prefs.get(ctx, "code_theme", "Dark")) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    val mime = ctx.contentResolver.getType(uri).orEmpty()
                    val name = uri.lastPathSegment ?: "file"
                    val isZip = name.endsWith(".zip", true) || mime.contains("zip", true)
                    val isImg = mime.startsWith("image/") || name.matches(Regex(".*\\.(png|jpg|jpeg|webp)", RegexOption.IGNORE_CASE))
                    when {
                        isZip -> {
                            val sb = StringBuilder("ZIP ফাইল: $name\n")
                            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                                ZipInputStream(ins).use { z ->
                                    var e = z.nextEntry; var n = 0
                                    while (e != null && n < 30 && sb.length < 30000) {
                                        if (!e.isDirectory) {
                                            sb.append("\n--- ").append(e.name).append(" ---\n")
                                            val isText = !e.name.matches(Regex(".*\\.(png|jpg|jpeg|webp|gif|so|jar|aar|dex|apk|ttf|otf|mp3|mp4|zip)$", RegexOption.IGNORE_CASE))
                                            if (isText) sb.append(readEntryText(z, 3500))
                                            else sb.append("[binary file skipped]")
                                            n++
                                        }
                                        z.closeEntry()
                                        e = z.nextEntry
                                    }
                                }
                            }
                            sb.toString()
                        }
                        isImg -> "ছবি আপলোড: $name — এই ছবি/প্রোফাইল/কভার অনুযায়ী সফটওয়্যার/কোড বানাও। Theme: $theme"
                        else -> ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8).take(20000) } ?: ""
                    }
                } catch (e: Exception) { "❌ ${e.message}" }
            }
            input = text; msg = "✅ আপলোড হয়েছে — এখন A-Z চেক বা সম্পূর্ণ বানাও চাপো"
        }
    }

    fun ask(mode: String) {
        busy = true; msg = "কাজ চলছে…"
        Prefs.put(ctx, "code_input", input)
        scope.launch {
            val prompt = when (mode) {
                "check" -> "তুমি coding বিশেষজ্ঞ। নিচের কোড/ফাইল A to Z চেক করে কোন জায়গায় কী problem আছে লাইনসহ বাংলায় বের করে দাও, তারপর ঠিক করা সম্পূর্ণ কোড দাও:\n\n$input"
                else -> "তুমি coding বিশেষজ্ঞ। নিচের কমান্ড অনুযায়ী সম্পূর্ণ, চালানো যায় এমন কোড/সফটওয়্যার তৈরি করে দাও। প্রথমে ছোট preview বর্ণনা, তারপর পুরো কোড ফাইল অনুযায়ী আলাদা করে দাও:\n\n$input"
            }
            val r = withContext(Dispatchers.IO) {
                try { ApiProviders.chatDual(ctx, "You are an expert coding assistant. Answer in Bengali explanations with complete code.", listOf("user" to prompt)) }
                catch (e: Exception) { "❌ ${e.message}" }
            }
            result = r; Prefs.put(ctx, "code_result", r); busy = false; msg = "✅ শেষ"
            lilyNotifyDone(ctx, "Coding Expert", "কাজ শেষ")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row { TextButton(onClick = onClose) { Text("← ফিরুন") }
            Text("💻 Coding Expert", fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp)) }
        Text("কোড/কমান্ড দাও — A to Z problem বের করবে, সম্পূর্ণ কোড বানাবে, Preview দেখাবে, ZIP সেভ/শেয়ার হবে। দুই API স্লটই ব্যবহার হয়।", fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch("*/*") }) { Text("📎 ZIP/ফাইল/ছবি আপলোড") }
            listOf("Dark", "Light", "Purple").forEach { t ->
                FilterChip(selected = theme == t, onClick = { theme = t; Prefs.put(ctx, "code_theme", t) }, label = { Text(t) })
            }
        }
        Text("প্রোফাইল/কভার ছবি আপলোড দিলে সেই অনুযায়ী সফটওয়্যার বানাবে; কোড/ZIP দিলে A-Z চেক করে সব খুঁটিনাটি জানাবে।", fontSize = 12.sp)
        OutlinedTextField(input, { input = it }, label = { Text("কোড বা কমান্ড লেখো/পেস্ট করো") },
            modifier = Modifier.fillMaxWidth(), minLines = 6)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = { ask("check") }) { Text("🔍 A-Z Problem বের করো") }
            Button(enabled = !busy, onClick = { ask("build") }) { Text("🛠 সম্পূর্ণ বানাও") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showPreview = !showPreview }) { Text(if (showPreview) "Preview বন্ধ" else "👁 Preview") }
            OutlinedButton(enabled = result.isNotBlank(), onClick = {
                try {
                    val baseDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir
                    val dir = File(baseDir, "LilyCode").apply { mkdirs() }
                    val zip = File(dir, "LilyCode-${System.currentTimeMillis()}.zip")
                    ZipOutputStream(zip.outputStream()).use { z ->
                        z.putNextEntry(ZipEntry("result.md")); z.write(result.toByteArray(Charsets.UTF_8)); z.closeEntry()
                        z.putNextEntry(ZipEntry("input.txt")); z.write(input.toByteArray(Charsets.UTF_8)); z.closeEntry()
                    }
                    val shareUri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", zip)
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("application/zip")
                        .putExtra(Intent.EXTRA_STREAM, shareUri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(send, "ZIP শেয়ার/সেভ করো"))
                    msg = "✅ ZIP তৈরি হয়েছে: ${zip.name}"
                } catch (e: Exception) { msg = "❌ ${e.message}" }
            }) { Text("⬇ ZIP সেভ/শেয়ার") }
        }
        if (msg.isNotBlank()) Text(msg, fontSize = 13.sp)
        if (showPreview && result.isNotBlank()) {
            val previewHtml = remember(result) { extractHtmlPreview(result) }
            AndroidView(
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.allowFileAccess = false
                        loadDataWithBaseURL(null, previewHtml, "text/html", "utf-8", null)
                    }
                },
                update = { wv ->
                    wv.loadDataWithBaseURL(null, previewHtml, "text/html", "utf-8", null)
                },
                modifier = Modifier.fillMaxWidth().height(420.dp)
            )
        }
        if (result.isNotBlank()) Text(result, fontSize = 13.sp)
    }
}
