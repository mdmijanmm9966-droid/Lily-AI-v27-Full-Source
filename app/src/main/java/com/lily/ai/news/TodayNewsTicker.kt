package com.lily.ai.news

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * প্রতিদিন প্রতি ১০ মিনিট পরপর ক্যাশ ছাড়া একদম তাজা বাংলা নিউজ নিয়ে আসবে।
 */
class TodayNewsTicker(
    private val onHeadlineUpdated: (String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val intervalMs = 10 * 60 * 1000L // ১০ মিনিট
    private var isRunning = false

    private val tickerRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            fetchFreshBanglaNews()
            handler.postDelayed(this, intervalMs)
        }
    }

    fun start() {
        if (isRunning) return
        isRunning = true
        fetchFreshBanglaNews()
        handler.postDelayed(tickerRunnable, intervalMs)
    }

    fun stop() {
        isRunning = false
        handler.removeCallbacks(tickerRunnable)
    }

    private fun fetchFreshBanglaNews() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // timestamp যোগ করা হয়েছে যাতে প্রতি ১০ মিনিটে নতুন নিউজ আসে
                val rssUrl = "https://news.google.com/rss?hl=bn&gl=BD&ceid=BD:bn&t=${System.currentTimeMillis()}"
                val conn = URL(rssUrl).openConnection() as HttpURLConnection
                conn.useCaches = false
                conn.setRequestProperty("Cache-Control", "no-cache")
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                val xml = conn.inputStream.bufferedReader().readText()
                conn.disconnect()

                val parsed = parseRssTitles(xml).take(5)
                if (parsed.isNotEmpty()) {
                    val headline = parsed.first()
                    handler.post { onHeadlineUpdated(headline) }
                }
            } catch (_: Exception) {
                handler.post {
                    onHeadlineUpdated("নেটওয়ার্ক দুর্বল থাকায় নতুন খবর লোড করা যায়নি।")
                }
            }
        }
    }

    private fun parseRssTitles(xml: String): List<String> {
        val list = mutableListOf<String>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var insideItem = false
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "item") insideItem = true
                        if (insideItem && parser.name == "title") {
                            val title = parser.nextText().trim()
                            if (title.isNotEmpty()) list.add(title)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "item") insideItem = false
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {}
        return list
    }
}
