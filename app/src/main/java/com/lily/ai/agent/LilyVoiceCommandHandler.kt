package com.lily.ai.agent

import android.content.Context
import android.content.Intent
import android.os.Build
import com.lily.ai.alarm.LilyAlarmScheduler
import com.lily.ai.memory.LilySevenDayMemory
import com.lily.ai.service.LilyAccessibilityService
import com.lily.ai.service.LilyBackgroundBrowserService
import java.net.URLEncoder

/**
 * সব ভয়েস ও টেক্সট কমান্ড এক জায়গায়:
 * - ৭ দিনের অটো-ডিলিট মেমোরিতে সব কথাবার্তা সেভ করে।
 * - অ্যালার্ম কমান্ড বুঝে ঠিক সময়ে সেই exact মেসেজটি বাজিয়ে শোনায়।
 * - ব্যাকগ্রাউন্ডে লো-ডেটা YouTube ব্রাউজার চালায় ও নোটিফিকেশন থেকে বন্ধ করে।
 * - স্ক্রিনে অটো ট্যাপ, লাইক, স্ক্রল, ব্যাক ও হোম কাজ করে।
 * - বাকি সব প্রশ্ন ব্যাকগ্রাউন্ডে খুঁজে বাংলায় শোনায়।
 */
class LilyVoiceCommandHandler(
    private val context: Context,
    private val memory: LilySevenDayMemory,
    private val alarmScheduler: LilyAlarmScheduler,
    private val speak: (String) -> Unit,
    private val backgroundSearchWorker: BackgroundSearchWorker
) {

    fun handleCommand(rawCommand: String) {
        val command = rawCommand.trim().lowercase()
        // ব্যবহারকারীর প্রতিটি কথা ৭ দিনের মেমোরিতে সেভ করা
        memory.saveMessage("user", rawCommand)
        val accessibility = LilyAccessibilityService.instance

        when {
            // ১. কমান্ড দিয়ে অ্যালার্ম সেট করা
            command.contains("এলার্ম") || command.contains("অ্যালার্ম") ||
                    command.contains("alarm") || command.contains("মনে করিয়ে") -> {
                val parsed = alarmScheduler.parseAlarmCommand(rawCommand)
                if (parsed != null) {
                    alarmScheduler.scheduleAlarm(parsed.hour24, parsed.minute, parsed.spokenMessage)
                    val reply = "বস, ${parsed.hour24}:${String.format("%02d", parsed.minute)} বাজে অ্যালার্ম সেট করেছি। সময় হলে আমি আপনাকে ঠিক এটাই বলব।"
                    memory.saveMessage("lily", reply)
                    speak(reply)
                } else {
                    val reply = "বস, অ্যালার্মের সময়টা বুঝতে পারিনি। যেমন বলুন: মিজান আটটা বাজে দোকানে যাওয়ার টাইম হইছে।"
                    memory.saveMessage("lily", reply)
                    speak(reply)
                }
            }

            // ২. গান বন্ধ করা
            command.contains("গান বন্ধ") || command.contains("মিউজিক বন্ধ") ||
                    command.contains("stop music") || command.contains("গান থামাও") -> {
                val stopIntent = Intent(context, LilyBackgroundBrowserService::class.java).apply {
                    action = LilyBackgroundBrowserService.ACTION_STOP_PLAYBACK
                }
                context.startService(stopIntent)
                val reply = "বস, গান বন্ধ করে দিয়েছি।"
                memory.saveMessage("lily", reply)
                speak(reply)
            }

            // ৩. ব্যাকগ্রাউন্ড YouTube ব্রাউজারে গান চালানো
            command.contains("গান চালাও") || command.contains("গান বাজাও") ||
                    command.contains("ইউটিউবে চালাও") || command.contains("play ") -> {
                val songQuery = rawCommand
                    .replace("গান চালাও", "", ignoreCase = true)
                    .replace("গান বাজাও", "", ignoreCase = true)
                    .replace("ইউটিউবে চালাও", "", ignoreCase = true)
                    .replace("play", "", ignoreCase = true)
                    .trim()

                val targetUrl = if (songQuery.isNotEmpty()) {
                    val encoded = URLEncoder.encode(songQuery, "UTF-8")
                    "https://m.youtube.com/results?search_query=$encoded"
                } else {
                    "https://m.youtube.com"
                }

                val playIntent = Intent(context, LilyBackgroundBrowserService::class.java).apply {
                    action = LilyBackgroundBrowserService.ACTION_PLAY_URL
                    putExtra(LilyBackgroundBrowserService.EXTRA_URL, targetUrl)
                    putExtra(
                        LilyBackgroundBrowserService.EXTRA_TITLE,
                        if (songQuery.isNotEmpty()) "চলছে: $songQuery" else "YouTube (লো-ডেটা মোড)"
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(playIntent)
                } else {
                    context.startService(playIntent)
                }

                val reply = if (songQuery.isNotEmpty())
                    "বস, লো-ডেটা মোডে $songQuery চালু করছি।"
                else
                    "বস, ব্যাকগ্রাউন্ডে ইউটিউব খুলছি।"
                memory.saveMessage("lily", reply)
                speak(reply)
            }

            // ৪. লাইক দেওয়া
            command.contains("লাইক") || command.contains("like") -> {
                if (accessibility == null) {
                    speak("বস, আগে Accessibility সার্ভিস চালু করুন।")
                    return
                }
                val clicked = accessibility.clickByText("Like") || accessibility.clickByText("লাইক")
                val reply = if (clicked) "বস, লাইক দিয়ে দিয়েছি।" else "লাইক বাটন খুঁজে পাইনি।"
                memory.saveMessage("lily", reply)
                speak(reply)
            }

            // ৫. স্ক্রল, ব্যাক, হোম
            command.contains("নিচে") || command.contains("স্ক্রল") || command.contains("scroll") -> {
                if (accessibility?.scrollForward() == true) speak("নিচে স্ক্রল করেছি।")
            }
            command.contains("ব্যাক") || command.contains("পেছনে") || command.contains("back") -> {
                accessibility?.goBack()
            }
            command.contains("হোম") || command.contains("home") -> {
                accessibility?.goHome()
            }

            // ৬. নির্দিষ্ট লেখা বা বাটনে ক্লিক
            command.startsWith("ক্লিক ") || command.startsWith("টিপ দাও ") -> {
                val target = rawCommand
                    .replace("ক্লিক", "", ignoreCase = true)
                    .replace("টিপ দাও", "", ignoreCase = true)
                    .trim()
                if (target.isNotEmpty() && accessibility?.clickByText(target) == true) {
                    speak("বস, $target এ ক্লিক করেছি।")
                } else {
                    speak("স্ক্রিনে $target খুঁজে পাইনি।")
                }
            }

            // ৭. বাকি সব প্রশ্ন ব্যাকগ্রাউন্ডে খুঁজে বাংলায় শোনানো
            else -> {
                if (rawCommand.isNotBlank()) {
                    backgroundSearchWorker.searchAndSpeak(rawCommand)
                }
            }
        }
    }
}
