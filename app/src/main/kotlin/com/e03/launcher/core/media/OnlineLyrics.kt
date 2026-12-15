package com.e03.launcher.core.media

import com.e03.launcher.core.LrcParser
import com.e03.launcher.core.LyricTimeline
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** 无自带歌词时的公开歌词兜底：网易 → QQ → 酷狗，失败静默返回空。 */
object OnlineLyrics {
    private const val UA = "Mozilla/5.0 (Linux; Android 9) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
    private val cache = ConcurrentHashMap<String, LyricTimeline>()
    private val inFlight = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "e03-lyrics").apply { isDaemon = true } }

    fun cached(title: String, artist: String): LyricTimeline? = cache[key(title, artist)]

    fun isPending(title: String, artist: String): Boolean = inFlight.contains(key(title, artist))

    fun request(title: String, artist: String, onDone: () -> Unit) {
        if (title.isBlank()) return
        val k = key(title, artist)
        if (cache.containsKey(k) || !inFlight.add(k)) return
        val lastFail = failedAt[k] ?: 0L
        if (System.currentTimeMillis() - lastFail < 60_000L) {
            inFlight.remove(k)
            return
        }
        executor.execute {
            val result = runCatching { fetch(title, artist) }.getOrNull()
            if (result != null) cache[k] = result else failedAt[k] = System.currentTimeMillis()
            inFlight.remove(k)
            if (result != null) onDone()
        }
    }

    private fun key(title: String, artist: String) = (title.trim().lowercase() + "|" + artist.trim().lowercase())

    private fun fetch(title: String, artist: String): LyricTimeline? {
        val q = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8")
        return fetchNetease(q) ?: fetchQq(encodedTitle) ?: fetchKugou(encodedTitle)
    }

    private fun fetchNetease(q: String): LyricTimeline? {
        val search = getJson("https://music.163.com/api/search/get/web?s=$q&type=1&limit=1") ?: return null
        val id = search.optJSONObject("result")?.optJSONArray("songs")?.optJSONObject(0)?.optLong("id") ?: return null
        if (id <= 0L) return null
        val json = getJson("https://music.163.com/api/song/lyric?id=$id&lv=1&tv=-1") ?: return null
        return LrcParser.parse(json.optJSONObject("lrc")?.optString("lyric"))
    }

    private fun fetchQq(title: String): LyricTimeline? {
        val search = getJson(
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w=$title&format=json&n=1",
            referer = "https://y.qq.com/",
        ) ?: return null
        val mid = search.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")
            ?.optJSONObject(0)?.optString("songmid") ?: return null
        if (mid.isBlank()) return null
        val lyric = getJson(
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&format=json&nobase64=1",
            referer = "https://y.qq.com/",
        )?.optString("lyric")
        return LrcParser.parse(lyric)
    }

    private fun fetchKugou(title: String): LyricTimeline? {
        val search = getJson("https://mobilecdn.kugou.com/api/v3/search/song?keyword=$title&page=1&pagesize=1") ?: return null
        val hash = search.optJSONObject("data")?.optJSONArray("info")?.optJSONObject(0)?.optString("hash") ?: return null
        if (hash.isBlank()) return null
        val candidate = getJson("https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$title&hash=$hash")
            ?.optJSONArray("candidates")?.optJSONObject(0) ?: return null
        val id = candidate.optString("id")
        val access = candidate.optString("accesskey")
        if (id.isBlank() || access.isBlank()) return null
        val lyricJson = getJson("https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$access&fmt=lrc&charset=utf8")
            ?: return null
        val content = lyricJson.optString("content")
        if (content.isBlank()) return null
        val raw = runCatching { String(Base64.getDecoder().decode(content), Charsets.UTF_8) }.getOrNull()
        return LrcParser.parse(raw)
    }

    private fun getJson(url: String, referer: String? = null): JSONObject? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.setRequestProperty("User-Agent", UA)
        if (referer != null) connection.setRequestProperty("Referer", referer)
        connection.inputStream.use { stream ->
            BufferedReader(stream.reader()).use { it.readText() }
        }.let(::JSONObject)
    }.getOrNull()
}
