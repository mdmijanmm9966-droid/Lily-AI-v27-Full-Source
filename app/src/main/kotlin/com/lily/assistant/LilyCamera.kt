package com.lily.assistant

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// Gemini.kt-তে যে মডেল ব্যবহার করছেন সেটাই এখানে বসান (ফ্রি টিয়ারে চলে এমন)
private const val LC_MODEL = "gemini-3.6-flash"

private const val LC_PROMPT = """
এই ছবিটা একটা দোকান, শোরুম বা খালি জায়গার। বাংলায় বিস্তারিত বলো:
১. ছবিতে কী কী দেখা যাচ্ছে এবং জায়গাটার আনুমানিক মাপ (দৈর্ঘ্য, প্রস্থ, উচ্চতা)। মাপ আন্দাজ হলে স্পষ্ট বলো কীসের ভিত্তিতে আন্দাজ করেছ (যেমন দরজা, মানুষ, টাইলস)।
২. ৫টা আলাদা ডিজাইন আইডিয়া। প্রতিটায় থাকবে: নাম, কোথায় কী বসবে, রং ও আলো, আনুমানিক খরচের ধারণা।
৩. কোন আইডিয়াটা সবচেয়ে ভালো এবং কেন।
এটা জার্সির দোকান হলে জার্সি ডিসপ্লে, ট্রায়াল এলাকা ও কাউন্টারের কথা বিশেষভাবে ভাবো।
"""

/**
 * লিলির ক্যামেরা স্ক্রিন। ছবি তুললে Gemini ডিজাইন আইডিয়া ও আন্দাজ মাপ দেয়।
 * ব্যবহার: LilyCameraScreen(apiKey = আপনার Gemini key, onClose = { ... })
 */
@Composable
fun LilyCameraScreen(apiKey: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = remember { lcFindActivity(ctx) }
    val scope = rememberCoroutineScope()
    var hasCam by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    var result by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val imageCapture = remember { ImageCapture.Builder().build() }

    LaunchedEffect(Unit) { if (!hasCam) launcher.launch(Manifest.permission.CAMERA) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCam && activity != null) {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { c ->
                    val pv = PreviewView(c)
                    val fut = ProcessCameraProvider.getInstance(c)
                    fut.addListener({
                        val provider = fut.get()
                        val preview = Preview.Builder().build()
                            .also { it.setSurfaceProvider(pv.surfaceProvider) }
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            activity, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture
                        )
                    }, ContextCompat.getMainExecutor(c))
                    pv
                }
            )
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                BasicText("ক্যামেরার পারমিশন দিন", style = TextStyle(color = Color.White, fontSize = 16.sp))
            }
        }

        if (loading || result.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 320.dp)
                    .background(Color(0xFF111111)).verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                BasicText(
                    if (loading) "Lily ছবি দেখছে, একটু অপেক্ষা করুন..." else result,
                    style = TextStyle(color = Color.White, fontSize = 15.sp, lineHeight = 22.sp)
                )
            }
        }

        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            LcButton("ছবি তোলো", Color(0xFF2E7D32), Modifier.weight(1f)) {
                if (loading) return@LcButton
                val file = File(ctx.cacheDir, "lily_shot.jpg")
                imageCapture.takePicture(
                    ImageCapture.OutputFileOptions.Builder(file).build(),
                    ContextCompat.getMainExecutor(ctx),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                            loading = true
                            result = ""
                            scope.launch {
                                result = withContext(Dispatchers.IO) { lcAskGemini(apiKey, file) }
                                loading = false
                            }
                        }

                        override fun onError(e: ImageCaptureException) {
                            result = "ছবি তুলতে সমস্যা: ${e.message}"
                        }
                    }
                )
            }
            LcButton("বন্ধ করো", Color(0xFF444444), Modifier.weight(1f)) { onClose() }
        }
    }
}

@Composable
private fun LcButton(label: String, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(bg).clickable { onClick() }.padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(label, style = TextStyle(color = Color.White, fontSize = 16.sp))
    }
}

private fun lcFindActivity(ctx: Context): ComponentActivity? {
    var c: Context? = ctx
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

private fun lcAskGemini(apiKey: String, file: File): String {
    return try {
        var bmp = BitmapFactory.decodeFile(file.path) ?: return "ছবি পড়া যায়নি"
        val rot = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rot != 0f) {
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
        }
        val maxSide = 1280
        val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
        if (scale < 1f) {
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

        val body = JSONObject().put(
            "contents", JSONArray().put(
                JSONObject().put(
                    "parts", JSONArray()
                        .put(JSONObject().put("text", LC_PROMPT))
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
                )
            )
        )
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$LC_MODEL:generateContent")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.connectTimeout = 20000
        conn.readTimeout = 90000
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream).bufferedReader().readText()
        if (code !in 200..299) return "Gemini এরর ($code): " + text.take(300)
        val parts = JSONObject(text).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        sb.toString().ifBlank { "কোনো উত্তর পাওয়া যায়নি" }
    } catch (e: Exception) {
        "সমস্যা হয়েছে: ${e.message}"
    }
}
