package com.lily.ai.router

import android.content.Context
import android.content.Intent
import com.lily.ai.diagnostic.DoctorLilyDiagnostic
import com.lily.ai.news.TodayNewsTicker
import com.lily.ai.voice.LilyElevenLabsSpeaker

object LilySmartCommandRouter {

    fun routeCommand(
        context: Context,
        command: String,
        elevenKey: String,
        elevenVoiceId: String,
        onStartBackgroundBrowser: (String) -> Unit,
        onOpenApp: (String) -> Unit,
        onSpeakStatus: (String) -> Unit
    ) {
        val lower = command.lowercase()
        val isBackground = lower.contains("ব্যাকগ্রাউন্ড") || lower.contains("background")

        try {
            // ১. ডক্টর লিলি রিপোর্ট নোট করার কমান্ড
            if (lower.contains("নোট") && (lower.contains("সমস্যা") || lower.contains("ত্রুটি") || lower.contains("রিপোর্ট"))) {
                val path = DoctorLilyDiagnostic.saveReportAsNote(context)
                val msg = "মিজান বস, শেষ ত্রুটির সম্পূর্ণ রিপোর্ট নোট করে সেভ করা হয়েছে: $path"
                LilyElevenLabsSpeaker.speak(context, msg, elevenKey, elevenVoiceId)
                onSpeakStatus(msg)
                return
            }

            // ২. ডক্টর লিলিকে সমস্যা জিজ্ঞাসা করা
            if (lower.contains("কি সমস্যা") || lower.contains("কী সমস্যা") || lower.contains("কেন পারছো না")) {
                val report = DoctorLilyDiagnostic.getLastErrorReport()
                LilyElevenLabsSpeaker.speak(context, report, elevenKey, elevenVoiceId)
                onSpeakStatus(report)
                return
            }

            // ৩. টুডে নিউজ সরাসরি লিলির নিজের কণ্ঠে (ElevenLabs) পড়া
            if (lower.contains("নিউজ") || lower.contains("খবর") || lower.contains("news")) {
                onSpeakStatus("আজকের তাজা খবর খুঁজছি...")
                val ticker = TodayNewsTicker { headline ->
                    val speech = "মিজান বস, আজকের তাজা খবর হলো: $headline"
                    LilyElevenLabsSpeaker.speak(
                        context = context,
                        text = speech,
                        apiKey = elevenKey,
                        voiceId = elevenVoiceId,
                        onError = { err ->
                            DoctorLilyDiagnostic.recordError("News ElevenLabs Speaker", err, "Settings থেকে ElevenLabs API Key ও Voice ID চেক করুন।")
                        }
                    )
                    onSpeakStatus(speech)
                }
                ticker.start()
                return
            }

            // ৪. ব্যাকগ্রাউন্ডে YouTube গান চালানো
            if (isBackground && (lower.contains("youtube") || lower.contains("ইউটিউব") || lower.contains("গান"))) {
                val query = command
                    .replace("ব্যাকগ্রাউন্ডে", "", ignoreCase = true)
                    .replace("background", "", ignoreCase = true)
                    .replace("ইউটিউবে", "", ignoreCase = true)
                    .replace("youtube", "", ignoreCase = true)
                    .replace("গান বাজাও", "", ignoreCase = true)
                    .trim()
                val ytUrl = "https://m.youtube.com/results?search_query=${java.net.URLEncoder.encode(query.ifEmpty { "bangla song" }, "UTF-8")}"
                onStartBackgroundBrowser(ytUrl)
                val msg = "ব্যাকগ্রাউন্ড ব্রাউজারে ইউটিউবে $query চালু করছি।"
                LilyElevenLabsSpeaker.speak(context, msg, elevenKey, elevenVoiceId)
                onSpeakStatus(msg)
                return
            }

            // ৫. ব্যাকগ্রাউন্ডে ব্রাউজ করা
            if (isBackground && (lower.contains("ব্রাউজার") || lower.contains("সার্চ") || lower.contains("খোঁজ"))) {
                val searchUrl = "https://www.google.com/search?q=${java.net.URLEncoder.encode(command, "UTF-8")}"
                onStartBackgroundBrowser(searchUrl)
                val msg = "ব্যাকগ্রাউন্ড ব্রাউজারে কাজ শুরু করেছি।"
                LilyElevenLabsSpeaker.speak(context, msg, elevenKey, elevenVoiceId)
                onSpeakStatus(msg)
                return
            }

            // ৬. সাধারণ অ্যাপ ওপেন করা
            if (lower.contains("ওপেন") || lower.contains("খোলো") || lower.contains("open")) {
                onOpenApp(command)
            }

        } catch (e: Exception) {
            DoctorLilyDiagnostic.recordError(
                functionName = "LilySmartCommandRouter.routeCommand",
                technicalError = e.localizedMessage ?: e.toString(),
                solution = "কমান্ডটি আবার দিন অথবা Settings থেকে প্রয়োজনীয় পারমিশন চেক করুন।"
            )
            onSpeakStatus(DoctorLilyDiagnostic.getLastErrorReport())
        }
    }
}
