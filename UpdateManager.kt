package com.lily.assistant

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks version.json online and, if a newer versionCode is there, downloads the APK and opens the installer.
 * version.json example:
 *   {"versionCode": 2, "versionName": "1.1", "apkUrl": "https://.../Lili.apk", "changelog": "নতুন কী আছে", "force": false}
 */
object UpdateManager {

    // install_lili.sh fills this with your GitHub raw link of version.json. Or write it here yourself.
    private const val VERSION_URL = "__VERSION_URL__"

    fun check(act: Activity, showNoUpdateToast: Boolean) {
        val url = Prefs.get(act, "github_update_url", "").ifBlank { VERSION_URL }
        if (url.startsWith("__") || url.isBlank()) {
            if (showNoUpdateToast) Toast.makeText(act, "আপডেটের লিংক এখনো সেট করা নেই", Toast.LENGTH_LONG).show()
            return
        }
        Thread {
            try {
                val o = JSONObject(httpGet(url))
                val remote = o.getLong("versionCode")
                val name = o.optString("versionName", "")
                val apkUrl = o.optString("apkUrl", "")
                val log = o.optString("changelog", "")
                val force = o.optBoolean("force", false)
                if (remote > currentVersionCode(act) && apkUrl.isNotBlank()) {
                    act.runOnUiThread { showDialog(act, name, log, apkUrl, force) }
                } else if (showNoUpdateToast) {
                    act.runOnUiThread {
                        Toast.makeText(act, "অ্যাপ লেটেস্ট ভার্সনে আছে", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                if (showNoUpdateToast) {
                    act.runOnUiThread {
                        Toast.makeText(act, "আপডেট চেক করা যায়নি: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }.start()
    }

    private fun showDialog(act: Activity, name: String, log: String, apkUrl: String, force: Boolean) {
        if (act.isFinishing) return
        val b = AlertDialog.Builder(act)
            .setTitle("নতুন আপডেট $name")
            .setMessage(log)
            .setCancelable(!force)
            .setPositiveButton("আপডেট করুন") { _, _ -> startDownload(act, apkUrl) }
        if (!force) b.setNegativeButton("পরে", null)
        b.show()
    }

    private fun startDownload(act: Activity, apkUrl: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !act.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(act, "এই অ্যাপকে ইন্সটলের অনুমতি দিন, তারপর আবার আপডেট চাপুন", Toast.LENGTH_LONG).show()
            act.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.packageName))
            )
            return
        }

        @Suppress("DEPRECATION")
        val pd = ProgressDialog(act).apply {
            setTitle("ডাউনলোড হচ্ছে...")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setCancelable(false)
            show()
        }

        Thread {
            val c = URL(apkUrl).openConnection() as HttpURLConnection
            try {
                val out = File(act.getExternalFilesDir(null), "update.apk")
                if (out.exists()) out.delete()
                c.connectTimeout = 15000
                c.readTimeout = 30000
                c.instanceFollowRedirects = true
                val total = c.contentLength
                c.inputStream.use { ins ->
                    FileOutputStream(out).use { fos ->
                        val buf = ByteArray(8192)
                        var done = 0L
                        while (true) {
                            val n = ins.read(buf)
                            if (n == -1) break
                            fos.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val p = (done * 100 / total).toInt()
                                act.runOnUiThread { pd.progress = p }
                            }
                        }
                    }
                }
                act.runOnUiThread { pd.dismiss(); install(act, out) }
            } catch (e: Exception) {
                act.runOnUiThread {
                    pd.dismiss()
                    Toast.makeText(act, "ডাউনলোড ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                c.disconnect()
            }
        }.start()
    }

    private fun install(act: Activity, apk: File) {
        val uri = FileProvider.getUriForFile(act, act.packageName + ".fileprovider", apk)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        act.startActivity(i)
    }

    @Suppress("DEPRECATION")
    private fun currentVersionCode(act: Activity): Long {
        val pi = act.packageManager.getPackageInfo(act.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else pi.versionCode.toLong()
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.instanceFollowRedirects = true
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
