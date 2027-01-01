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
 * অ্যাপের উপরে দেখানোর জন্য আজকের নিউজ হেডলাইন।
 * প্রতি ১০ মিনিট পরপর অটোমেটিক নতুন হেডলাইন আনবে এবং লিলিকে দিয়ে পড়ে শোনাবে।
 */
class TodayNewsTicker(
    private val onHeadlineUpdated: (String) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val intervalMs = 10 * 60 * 1000L // ১০ মিনিট
    private var headlines = listOf<String>()
    private var currentIndex = 0
    private var isRunning = false

    private val tickerRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            if (headlines.isNotEmpty()) {
                val headline = headlines[currentIndex % headlines.size]
                currentIndex++
                onHeadlineUpdated(headline)
            } else {
                fetchLatestBanglaNews()
            }
            handler.postDelayed(this, intervalMs)
        }
    }

    fun start() {
        if (isRunning) return
        isRunning = true
        fetchLatestBanglaNews()
        handler.postDelayed(tickerRunnable, intervalMs)
    }

    fun stop() {
        isRunning = false
        handler.removeCallbacks(tickerRunnable)
    }

    private fun fetchLatestBanglaNews() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Google News Bangladesh Bangla RSS feed (হালকা ও ফ্রি)
                val rssUrl = "https://news.google.com/rss?hl=bn&gl=BD&ceid=BD:bn"
                val conn = URL(rssUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                val xml = conn.inputStream.bufferedReader().readText()
                conn.disconnect()

                val parsed = parseRssTitles(xml).take(10)
                if (parsed.isNotEmpty()) {
                    headlines = parsed
                    currentIndex = 0
                    val first = headlines[0]
                    currentIndex++
                    handler.post { onHeadlineUpdated(first) }
                }
            } catch (_: Exception) {
                handler.post {
                    onHeadlineUpdated("নেটওয়ার্ক দুর্বল থাকায় আজকের খবর লোড করা যায়নি।")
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
