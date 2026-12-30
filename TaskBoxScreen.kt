package com.lily.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val TBg = Color(0xFF0B0A1E)
private val TSoft = Color(0xB3FFFFFF)
private val TCard = Color(0x22FFFFFF)

private fun kindIcon(k: String) = when (k) { "bg_edit" -> "🖼"; "design" -> "🎨"; "sms" -> "💬"; "code" -> "💻"; else -> "🔎" }

private fun statusText(s: String) = when (s) {
    "queued" -> "⏳ অপেক্ষায়"; "running" -> "⚙ চলছে"; "done" -> "✅ শেষ"; "failed" -> "❌ ব্যর্থ"; else -> s
}

private fun statusColor(s: String) = when (s) {
    "done" -> Color(0xFF7DFF9A); "failed" -> Color(0xFFFF8A8A); "running" -> Color(0xFFFFD27D); else -> TSoft
}

private fun uriOf(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

@Composable
fun TaskBoxScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val v = TaskStore.version.value
    val list = remember(v) { TaskStore.all(ctx).sortedByDescending { it.createdAt } }
    var dlg by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().pointerInput(Unit) {}.background(TBg).statusBarsPadding().imePadding().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onClose) { Text("‹ Back") }
            Text("📦 Task Box", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { dlg = "model" }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("⚙", fontSize = 16.sp) }
        }
        Text("এখানে কাজ দাও, তারপর ফোনে অন্য কাজ করো। লিলি ব্যাকগ্রাউন্ডে একটার পর একটা করবে, ফলাফল এখানে জমা থাকবে।",
            color = TSoft, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { dlg = "bg_edit" }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("🖼 ব্যাকগ্রাউন্ড এডিট", fontSize = 12.sp) }
            Button(onClick = { dlg = "design" }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("🎨 ডিজাইন", fontSize = 12.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Button(onClick = { dlg = "sms" }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("💬 SMS পাঠাও", fontSize = 12.sp) }
            Button(onClick = { dlg = "web" }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("🔎 তথ্য / লিংক আনো", fontSize = 12.sp) }
        }
        Button(onClick = { dlg = "code" }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(4.dp)) { Text("💻 কোডার এজেন্ট: সফটওয়্যার বানাও", fontSize = 12.sp) }
        if (list.isEmpty()) Text("বক্স খালি। উপরের বাটন থেকে কাজ দাও।", color = TSoft, modifier = Modifier.padding(top = 16.dp))
        LazyColumn(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { TaskCard(it) }
        }
    }

    when (dlg) {
        "bg_edit", "design" -> ImageJobDialog(dlg) { dlg = "" }
        "sms" -> SmsDialog { dlg = "" }
        "web" -> WebDialog { dlg = "" }
        "code" -> CodeJobDialog { dlg = "" }
        "model" -> ModelDialog { dlg = "" }
    }
}

@Composable
private fun TaskCard(t: TaskItem) {
    val ctx = LocalContext.current
    val files = remember(t.results) {
        t.results.filter { it.startsWith("file:") }.map { File(TaskStore.outDir(ctx), it.removePrefix("file:")) }.filter { it.exists() }
    }
    val texts = t.results.filter { r -> listOf("file:", "plan:", "code:", "zip:", "review:").none { r.startsWith(it) } }
    val links = remember(t.results) {
        texts.flatMap { Regex("https?://[^\\s)\\]>\"]+").findAll(it).map { m -> m.value.trimEnd('.', ',', ';') }.toList() }.distinct().take(5)
    }
    var ask by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TCard).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${kindIcon(t.kind)} ${t.title}", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(statusText(t.status), color = statusColor(t.status), fontSize = 12.sp)
        }
        if (t.status != "done" && t.progress.isNotBlank()) Text(t.progress, color = TSoft, fontSize = 12.sp)
        if (t.status != "done" && t.error.isNotBlank()) Text("⚠ ${t.error}", color = Color(0xFFFF8A8A), fontSize = 12.sp)

        if (files.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(files, key = { it.name }) { f ->
                    val bmp = remember(f.path) {
                        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                    }
                    if (bmp != null) Image(
                        bmp, null,
                        Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)).clickable {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(ctx, f), "image/*")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (_: Exception) {}
                        },
                        contentScale = ContentScale.Crop
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    val n = files.count { TaskBox.saveToGallery(ctx, it) }
                    Toast.makeText(ctx, if (n > 0) "$n টা ছবি Pictures/Lili তে সেভ হয়েছে" else "সেভ হয়নি, Share ব্যবহার করো", Toast.LENGTH_SHORT).show()
                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("গ্যালারিতে সেভ", fontSize = 12.sp) }
                OutlinedButton(onClick = {
                    val uris = ArrayList<Uri>(files.map { uriOf(ctx, it) })
                    val i = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*")
                        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Share", fontSize = 12.sp) }
            }
        }

        if (t.kind == "code") {
            val plan = t.results.firstOrNull { it.startsWith("plan:") }?.let { try { org.json.JSONObject(it.removePrefix("plan:")) } catch (_: Exception) { null } }
            val codeFiles = t.results.filter { it.startsWith("code:") }.map { it.removePrefix("code:") }
            val review = t.results.firstOrNull { it.startsWith("review:") }?.removePrefix("review:")
            val zip = t.results.firstOrNull { it.startsWith("zip:") }?.removePrefix("zip:")
            if (plan != null) Text(plan.optString("summary"), color = Color.White, fontSize = 13.sp)
            if (plan != null) Text("ফাইল লেখা হয়েছে: ${codeFiles.size}/${plan.optJSONArray("files")?.length() ?: 0}", color = TSoft, fontSize = 12.sp)
            for (p in codeFiles) CodeFileRow(p)
            if (review != null) Text("🔍 $review", color = TSoft, fontSize = 12.sp)
            if (plan != null && zip != null && plan.optString("run").isNotBlank()) Text("▶ চালানোর নিয়ম:\n" + plan.optString("run"), color = Color(0xFF7DFF9A), fontSize = 12.sp)
            if (zip != null) {
                val zf = File(TaskStore.outDir(ctx), zip)
                OutlinedButton(onClick = {
                    val i = Intent(Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(Intent.EXTRA_STREAM, uriOf(ctx, zf)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp)) { Text("📦 পুরো প্রজেক্ট ZIP শেয়ার / সেভ করো", fontSize = 12.sp) }
            }
        }

        for (tx in texts) {
            if (t.kind == "sms") Text(tx, color = Color.White, fontSize = 12.sp)
            else Text(tx, color = Color.White, fontSize = 13.sp)
        }
        if (links.isNotEmpty() || (texts.isNotEmpty() && t.kind == "web")) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (texts.isNotEmpty() && t.kind == "web") OutlinedButton(onClick = {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("lili", texts.joinToString("\n\n")))
                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Copy", fontSize = 12.sp) }
            }
            for (l in links) {
                OutlinedButton(onClick = {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp)) { Text("🔗 ${l.take(48)}", fontSize = 11.sp, maxLines = 1) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (t.status == "failed") OutlinedButton(onClick = { TaskBox.retry(ctx, t.id) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("আবার চেষ্টা", fontSize = 12.sp) }
            OutlinedButton(onClick = { ask = true }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("🗑 মুছো", fontSize = 12.sp) }
        }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("মুছবে?") }, text = { Text(t.title) },
        confirmButton = { Button(onClick = { TaskStore.remove(ctx, t.id); ask = false }) { Text("Delete") } },
        dismissButton = { OutlinedButton(onClick = { ask = false }) { Text("Cancel") } }
    )
}

@Composable
private fun ImageJobDialog(kind: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val edit = kind == "bg_edit"
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var text by remember { mutableStateOf(if (edit) "সাদা" else "") }
    var count by remember { mutableStateOf("2") }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris = it ?: emptyList() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (edit) "🖼 ব্যাকগ্রাউন্ড এডিট" else "🎨 ডিজাইন বানাও") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { pick.launch("image/*") }) {
                    Text(if (uris.isEmpty()) (if (edit) "📷 ছবি বেছে নাও (একসাথে অনেক)" else "📷 রেফারেন্স ছবি (ঐচ্ছিক)") else "✅ ${uris.size}টা ছবি নেওয়া হয়েছে")
                }
                if (edit) OutlinedTextField(text, { text = it }, label = { Text("নতুন ব্যাকগ্রাউন্ড কেমন হবে (যেমন: সাদা, নীল, স্টুডিও)") })
                else {
                    OutlinedTextField(text, { text = it }, label = { Text("কী ডিজাইন চাও, লিখে বলো") })
                    OutlinedTextField(count, { count = it.filter { c -> c.isDigit() }.take(1) }, label = { Text("কয়টা ডিজাইন (১ থেকে ৪)") }, singleLine = true)
                }
                Text("ফলাফল সাধারণত সলিড রঙের ব্যাকগ্রাউন্ডে আসে, স্বচ্ছ (transparent) PNG নয়।", fontSize = 11.sp, color = TSoft)
            }
        },
        confirmButton = {
            Button(enabled = !busy && (if (edit) uris.isNotEmpty() else text.isNotBlank()), onClick = {
                busy = true
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { TaskBox.importImages(ctx, uris) }
                    if (edit) TaskBox.newTask(ctx, "bg_edit", "🖼 ব্যাকগ্রাউন্ড এডিট (${saved.size}টা ছবি)", text.trim(), inputs = saved)
                    else TaskBox.newTask(ctx, "design", "🎨 ${text.trim().take(36)}", text.trim(), inputs = saved, count = count.toIntOrNull() ?: 2)
                    onDismiss()
                }
            }) { Text(if (busy) "..." else "বক্সে দাও") }
        },
        dismissButton = { OutlinedButton(onClick = { if (!busy) onDismiss() }) { Text("Cancel") } }
    )
}

@Composable
private fun SmsDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var nums by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val parsed = nums.split(Regex("[,\\s;]+")).map { it.filter { c -> c.isDigit() || c == '+' } }.filter { it.length >= 6 }.distinct()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("💬 SMS পাঠাও") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(nums, { nums = it }, label = { Text("নম্বরগুলো (কমা বা নতুন লাইনে)") }, modifier = Modifier.fillMaxWidth().height(120.dp))
                OutlinedTextField(msg, { msg = it }, label = { Text("মেসেজ") }, modifier = Modifier.fillMaxWidth().height(120.dp))
                Text("${parsed.size}টা নম্বর পাওয়া গেছে। ফোনের সিম থেকে সরাসরি যাবে, খরচ কাটতে পারে।", fontSize = 11.sp, color = TSoft)
            }
        },
        confirmButton = {
            Button(enabled = parsed.isNotEmpty() && msg.isNotBlank(), onClick = {
                if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) perm.launch(Manifest.permission.SEND_SMS)
                else confirm = true
            }) { Text("পাঠাও") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("ঠিক আছে?") },
        text = { Text("${parsed.size}টা নম্বরে এই মেসেজ যাবে:\n\n${msg.trim()}") },
        confirmButton = {
            Button(onClick = {
                TaskBox.newTask(ctx, "sms", "💬 ${msg.trim().take(30)} (${parsed.size} জন)", msg.trim(), numbers = parsed)
                confirm = false; onDismiss()
            }) { Text("হ্যাঁ, পাঠাও") }
        },
        dismissButton = { OutlinedButton(onClick = { confirm = false }) { Text("না") } }
    )
}

@Composable
private fun WebDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🔎 তথ্য / লিংক আনো") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text("কী খুঁজবে (যেমন: এই গানের YouTube লিংক, জার্সির দাম)") }, modifier = Modifier.fillMaxWidth().height(120.dp))
                Text("লিলি ইন্টারনেটে খুঁজে নাম, দাম আর লিংক এনে এখানে রাখবে।", fontSize = 11.sp, color = TSoft)
            }
        },
        confirmButton = {
            Button(enabled = text.isNotBlank(), onClick = {
                TaskBox.newTask(ctx, "web", "🔎 ${text.trim().take(40)}", text.trim()); onDismiss()
            }) { Text("বক্সে দাও") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ModelDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var model by remember { mutableStateOf(Prefs.get(ctx, "img_model")) }
    var codeModel by remember { mutableStateOf(Prefs.get(ctx, "code_model")) }
    var found by remember { mutableStateOf<List<String>>(emptyList()) }
    var msg by remember { mutableStateOf(if (GeminiImage.lastUsed.isNotBlank()) "সর্বশেষ কাজ করেছে: ${GeminiImage.lastUsed}" else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚙ মডেল") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ব্যাকগ্রাউন্ড এডিট আর ডিজাইনে যে Gemini ছবির মডেল চলবে। খালি রাখলে তোমার key থেকে সেরাটা নিজে বেছে নেয়, না চললে পরেরটা চেষ্টা করে।", fontSize = 12.sp, color = TSoft)
                OutlinedTextField(model, { model = it }, label = { Text("ছবির মডেলের নাম (ঐচ্ছিক)") }, singleLine = true)
                OutlinedTextField(codeModel, { codeModel = it }, label = { Text("কোডার এজেন্টের মডেল (ঐচ্ছিক, যেমন কোনো pro মডেল)") }, singleLine = true)
                OutlinedButton(onClick = {
                    msg = "তালিকা আনছি..."
                    scope.launch {
                        found = withContext(Dispatchers.IO) { GeminiImage.discovered(ctx, force = true) }
                        msg = if (found.isEmpty()) "ছবির মডেল পাওয়া যায়নি (key বা ইন্টারনেট দেখো)" else "${found.size}টা পাওয়া গেছে, চাপ দিয়ে বেছে নাও"
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("আমার key-র ছবির মডেল তালিকা") }
                if (msg.isNotBlank()) Text(msg, fontSize = 11.sp, color = TSoft)
                for (m in found.take(10)) OutlinedButton(onClick = { model = m }, modifier = Modifier.fillMaxWidth()) { Text(m, fontSize = 11.sp) }
            }
        },
        confirmButton = { Button(onClick = { Prefs.put(ctx, "img_model", model.trim().removePrefix("models/")); Prefs.put(ctx, "code_model", codeModel.trim().removePrefix("models/")); onDismiss() }) { Text("Save") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CodeFileRow(path: String) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val code = remember(path, open) { if (open) try { File(File(ctx.filesDir, "projects"), path).readText() } catch (_: Exception) { "" } else "" }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0x14FFFFFF)).padding(6.dp)) {
        Text("📄 $path", color = Color.White, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().clickable { open = !open })
        if (open) {
            Text(code.take(3500), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFF7DFF9A),
                modifier = Modifier.padding(vertical = 4.dp))
            OutlinedButton(onClick = {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", code))
            }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Copy", fontSize = 11.sp) }
        }
    }
}

@Composable
private fun CodeJobDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("💻 কোডার এজেন্ট") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text("কী সফটওয়্যার চাও, বিস্তারিত লেখো") }, modifier = Modifier.fillMaxWidth().height(150.dp))
                OutlinedTextField(platform, { platform = it }, label = { Text("ভাষা বা প্ল্যাটফর্ম (ঐচ্ছিক: Python, Android, ওয়েবসাইট...)") }, singleLine = true)
                Text("এজেন্ট আগে পরিকল্পনা করবে, তারপর প্রতিটা ফাইল পুরো লিখবে, নিজে ভুল খুঁজবে, শেষে ZIP বানাবে। বড় কাজে কিছুক্ষণ লাগতে পারে, তুমি অন্য কাজ করো।", fontSize = 11.sp, color = TSoft)
            }
        },
        confirmButton = {
            Button(enabled = text.isNotBlank(), onClick = {
                val full = text.trim() + (if (platform.isNotBlank()) "\nLanguage / platform: ${platform.trim()}" else "")
                TaskBox.newTask(ctx, "code", "💻 ${text.trim().take(36)}", full); onDismiss()
            }) { Text("এজেন্টকে দাও") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
