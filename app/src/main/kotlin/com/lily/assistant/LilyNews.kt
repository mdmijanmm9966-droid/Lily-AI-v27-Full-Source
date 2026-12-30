package com.lily.assistant

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Real headlines for the news bubble: Bangladesh politics + AI models/news.
 *  Free Google News RSS, no key. Headline rotates every 10 minutes. */
object LilyNews {
    data class Item(val title: String, val link: String, val topic: String)

    @Volatile private var cache: List<Item> = emptyList()
    @Volatile private var fetchedAt = 0L

    private fun fetch(query: String, topic: String, lang: String): List<Item> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = "https://news.google.com/rss/search?q=$q&hl=$lang&gl=BD&ceid=BD:$lang"
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        val xml = c.inputStream.bufferedReader().use { it.readText() }
        val out = mutableListOf<Item>()
        for (m in Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml)) {
            val block = m.groupValues[1]
            val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                .find(block)?.groupValues?.get(1)
                ?.replace(Regex("<!\\[CDATA\\[(.*?)]]>", RegexOption.DOT_MATCHES_ALL), "$1")
                ?.replace("&amp;", "&")?.replace("&quot;", "\"")?.trim().orEmpty()
            val link = Regex("<link>(.*?)</link>").find(block)?.groupValues?.get(1)?.trim().orEmpty()
            if (title.isNotBlank()) out.add(Item(title, link, topic))
            if (out.size >= 8) break
        }
        return out
    }

    /** Interleaved politics + AI headlines; cached 10 minutes. */
    fun headlines(): List<Item> {
        val now = System.currentTimeMillis()
        if (cache.isNotEmpty() && now - fetchedAt < 10 * 60 * 1000L) return cache
        val politics = try { fetch("বাংলাদেশ রাজনীতি", "🇧🇩 রাজনীতি", "bn") } catch (_: Exception) { emptyList() }
        val ai = try { fetch("AI model Gemini OpenAI Claude new release", "🤖 AI", "en") } catch (_: Exception) { emptyList() }
        val mixed = mutableListOf<Item>()
        for (i in 0 until maxOf(politics.size, ai.size)) {
            politics.getOrNull(i)?.let { mixed.add(it) }
            ai.getOrNull(i)?.let { mixed.add(it) }
        }
        if (mixed.isNotEmpty()) { cache = mixed; fetchedAt = now }
        return cache
    }

    /** The headline for the current 10-minute slot. */
    fun current(): Item? {
        val list = headlines()
        if (list.isEmpty()) return null
        val slot = (System.currentTimeMillis() / (10 * 60 * 1000L)).toInt()
        return list[slot % list.size]
    }
}
