package com.lily.ai.termux

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent

/**
 * লিলি এআই থেকে সরাসরি Termux-এ কমান্ড পাঠানো,
 * ক্লিপবোর্ডে কপি করা এবং GitHub-এ আপডেট করার ব্রিজ।
 */
class LilyTermuxBridge(private val context: Context) {

    companion object {
        const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        const val TERMUX_PACKAGE = "com.termux"
        const val TERMUX_SERVICE = "com.termux.app.RunCommandService"
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    }

    /**
     * ১. যেকোনো কমান্ড ক্লিপবোর্ডে কপি করে রাখা (যাতে ইউজার পেস্ট করতে পারেন)
     */
    fun copyCommandToClipboard(command: String, label: String = "Lily Termux Command") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, command))
    }

    /**
     * ২. সরাসরি Termux-এ কমান্ড চালানো (ব্যাকগ্রাউন্ডে বা Termux খুলে)
     */
    fun runInTermux(
        command: String,
        workDir: String = "/data/data/com.termux/files/home/Lily-AI-v27-Full-Source",
        runInBackground: Boolean = false
    ): Boolean {
        return try {
            // নিরাপত্তার জন্য ক্লিপবোর্ডেও কপি করে রাখা হচ্ছে
            copyCommandToClipboard(command)

            val intent = Intent().apply {
                setClassName(TERMUX_PACKAGE, TERMUX_SERVICE)
                action = ACTION_RUN_COMMAND
                putExtra(EXTRA_COMMAND_PATH, "/data/data/com.termux/files/usr/bin/bash")
                putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", command))
                putExtra(EXTRA_WORKDIR, workDir)
                putExtra(EXTRA_BACKGROUND, runInBackground)
            }
            context.startService(intent)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * ৩. এক কমান্ডে Termux থেকে GitHub-এ আপডেট (Push) করা
     */
    fun pushProjectToGitHub(commitMessage: String = "Auto update from Lily AI"): Boolean {
        val safeMsg = commitMessage.replace("\"", "'")
        val cmd = "git add . && git commit -m \"$safeMsg\" && git push origin main"
        return runInTermux(cmd, runInBackground = false)
    }

    /**
     * ৪. Google থেকে কোড/তথ্য খুঁজে আনার জন্য Termux বা ব্রাউজারে কমান্ড তৈরি
     */
    fun openTermuxApp() {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
        }
    }
}
