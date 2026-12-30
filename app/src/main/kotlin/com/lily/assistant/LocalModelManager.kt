package com.lily.assistant

import android.content.Context
import android.os.StatFs
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** GGUF storage/download helper. Actual inference requires a separately built llama.cpp Android JNI runtime. */
object LocalModelManager {
    data class DeviceFit(val physicalRamGb: Int, val recommended: String, val note: String)
    fun deviceFit(): DeviceFit = DeviceFit(6, "1B Q4 GGUF", "REDMI 15C-তে 3B Q4 ভারী হতে পারে; extended RAM-কে physical RAM ধরা যাবে না।")
    fun directory(context: Context): File = File(context.getExternalFilesDir(null) ?: context.filesDir, "local-models").apply { mkdirs() }
    fun availableBytes(context: Context): Long = StatFs(directory(context).absolutePath).availableBytes
    fun list(context: Context): List<File> = directory(context).listFiles()?.filter { it.isFile && it.extension.equals("gguf", true) } ?: emptyList()

    /** Download only from a user-selected HTTPS model URL. The UI should show model/license/size before calling. */
    fun download(context: Context, httpsUrl: String, fileName: String, onProgress: (Long, Long) -> Unit = { _, _ -> }): File {
        require(httpsUrl.startsWith("https://")) { "শুধু HTTPS model URL গ্রহণযোগ্য" }
        require(fileName.endsWith(".gguf", true) && !fileName.contains("/") && !fileName.contains("\\")) { "Invalid GGUF filename" }
        val out = File(directory(context), fileName)
        val c = URL(httpsUrl).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 120000
        c.instanceFollowRedirects = true
        c.connect()
        if (c.responseCode !in 200..299) throw IllegalStateException("Model download HTTP ${c.responseCode}")
        val total = c.contentLengthLong
        if (total > 0 && total > availableBytes(context)) throw IllegalStateException("ফোনে পর্যাপ্ত ফাঁকা storage নেই")
        val tmp = File(out.parentFile, out.name + ".part")
        try {
            c.inputStream.use { input -> tmp.outputStream().use { output ->
                val buf = ByteArray(1024 * 256); var done = 0L
                while (true) { val n = input.read(buf); if (n < 0) break; output.write(buf, 0, n); done += n; onProgress(done, total) }
            } }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) throw IllegalStateException("Downloaded model rename failed")
            return out
        } catch (e: Exception) { tmp.delete(); throw e } finally { c.disconnect() }
    }
}
