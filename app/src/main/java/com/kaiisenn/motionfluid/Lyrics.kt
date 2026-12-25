package com.kaiisenn.motionfluid

import android.net.Uri
import android.util.LruCache
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/** Lirik tersinkron dari LRCLIB. Hanya dipanggil bila pengguna mengaktifkannya. */
object LyricsRepo {
    private val cache = LruCache<String, List<LyricLine>>(24)

    /** Panggil dari thread IO. */
    fun fetch(title: String, artist: String, durationMs: Long): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        val key = "$title|$artist"
        cache.get(key)?.let { return it }
        return runCatching {
            val url = Uri.parse("https://lrclib.net/api/search").buildUpon()
                .appendQueryParameter("track_name", title)
                .appendQueryParameter("artist_name", artist)
                .build().toString()
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 6_000
            connection.readTimeout = 6_000
            connection.setRequestProperty("User-Agent", "MotionFluid (github.com/Kaiisenn/Motion-fluid)")
            try {
                if (connection.responseCode != 200) return emptyList()
                val results = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                val best = (0 until results.length()).map { results.getJSONObject(it) }
                    .filter { !it.isNull("syncedLyrics") && it.optString("syncedLyrics").isNotBlank() }
                    .minByOrNull { abs(it.optDouble("duration", 0.0) * 1000 - durationMs) }
                val lines = best?.let { parseLrc(it.getString("syncedLyrics")) }.orEmpty()
                cache.put(key, lines)
                lines
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(emptyList())
    }
}
