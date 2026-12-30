package com.lily.assistant

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private fun pinDigest(salt: String, pin: String): String {
    val saltBytes = ByteArray(salt.length / 2) { i -> salt.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    val spec = PBEKeySpec(pin.toCharArray(), saltBytes, 120_000, 256)
    return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded.joinToString("") { "%02x".format(it) } }
    finally { spec.clearPassword() }
}

private object AdminPageFiles {
    fun dir(c: android.content.Context) = File(c.filesDir, "page-studio").apply { mkdirs() }
    fun file(c: android.content.Context) = File(dir(c), "custom-page.html")
    fun backup(c: android.content.Context) = File(dir(c), "custom-page.previous.html")
    val initial = """<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"><style>body{background:#0b0a1e;color:white;font:16px sans-serif;padding:24px}button{background:#9b7bff;color:white;border:0;padding:12px 18px;border-radius:12px}</style></head><body><h2>Lily Custom Page</h2><p>এখানে HTML, CSS ও JavaScript লিখে Preview দেখতে পারবে।</p><button onclick="alert('Preview works')">Test button</button></body></html>"""
}

@Composable
fun AdminScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val savedHash = Prefs.get(ctx, "admin_pin_hash")
    val hasPin = savedHash.isNotBlank()
    var unlocked by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var attempts by remember { mutableIntStateOf(0) }
    if (!unlocked) {
        Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0B0A1E)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (hasPin) "Admin access" else "Create Admin PIN", style = MaterialTheme.typography.headlineSmall, color = androidx.compose.ui.graphics.Color.White)
            Text(if (hasPin) "তোমার PIN দাও" else "প্রথমবার ৬ বা তার বেশি সংখ্যার PIN তৈরি করো।", color = androidx.compose.ui.graphics.Color.White)
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(12) }, label = { Text("PIN") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            if (!hasPin) OutlinedTextField(confirm, { confirm = it.filter(Char::isDigit).take(12) }, label = { Text("Confirm PIN") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onClose) { Text("Back") }
                Button(enabled = attempts < 5, onClick = {
                    if (!hasPin) {
                        if (pin.length < 6) error = "PIN কমপক্ষে ৬ সংখ্যা হতে হবে"
                        else if (pin != confirm) error = "দুই PIN মিলেনি"
                        else {
                            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
                            Prefs.put(ctx, "admin_pin_salt", salt); Prefs.put(ctx, "admin_pin_hash", pinDigest(salt, pin)); unlocked = true; error = ""
                        }
                    } else {
                        val salt = Prefs.get(ctx, "admin_pin_salt")
                        if (pinDigest(salt, pin) == Prefs.get(ctx, "admin_pin_hash")) { unlocked = true; error = "" }
                        else { attempts++; error = "ভুল PIN (${attempts}/5)" }
                    }
                }) { Text(if (hasPin) "Unlock" else "Create PIN") }
            }
        }
        return
    }
    AdminPageStudio(onClose)
}

@Composable
private fun AdminPageStudio(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val file = remember { AdminPageFiles.file(ctx) }
    var source by remember { mutableStateOf(if (file.exists()) file.readText() else AdminPageFiles.initial) }
    var preview by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0B0A1E)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Page Studio", style = MaterialTheme.typography.headlineSmall, color = androidx.compose.ui.graphics.Color.White)
            TextButton(onClick = onClose) { Text("Close") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !preview, onClick = { preview = false }, label = { Text("Code Editor") })
            FilterChip(selected = preview, onClick = { preview = true }, label = { Text("Live Preview") })
        }
        if (!preview) {
            OutlinedTextField(source, { source = it }, modifier = Modifier.weight(1f).fillMaxWidth(), label = { Text("HTML / CSS / JavaScript") }, textStyle = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    try {
                        if (file.exists()) AdminPageFiles.backup(ctx).writeText(file.readText())
                        file.writeText(source); revision++; message = "Saved. Preview tab-এ দেখে নাও।"
                    } catch (e: Exception) { message = "Save failed: ${e.message}" }
                }) { Text("Save") }
                OutlinedButton(onClick = { preview = true }) { Text("Preview") }
                OutlinedButton(onClick = {
                    val backup = AdminPageFiles.backup(ctx)
                    if (backup.exists()) { source = backup.readText(); file.writeText(source); revision++; message = "Previous version restored" }
                    else message = "আগের backup নেই"
                }) { Text("Undo / Restore") }
            }
        } else {
            key(revision, source) {
                AndroidView(factory = { view -> WebView(view).apply { webViewClient = WebViewClient(); settings.javaScriptEnabled = true; loadDataWithBaseURL("https://lily.local/", source, "text/html", "UTF-8", null) } }, modifier = Modifier.weight(1f).fillMaxWidth())
            }
            OutlinedButton(onClick = { preview = false }, modifier = Modifier.fillMaxWidth()) { Text("Back to Editor") }
        }
        if (message.isNotBlank()) Text(message, color = androidx.compose.ui.graphics.Color(0xFF9BE7C4))
        Text("নোট: এই editor শুধু custom HTML page সম্পাদনা করে। Android-এর মূল Kotlin screen বা installed APK নিজে থেকে বদলায় না। APK rebuild/sign করতে configured CI build pipeline ও signing secrets লাগবে।", color = androidx.compose.ui.graphics.Color.LightGray, style = MaterialTheme.typography.bodySmall)
    }
}
