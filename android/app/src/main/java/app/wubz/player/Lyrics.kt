package app.wubz.player

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** [time] is in seconds. */
data class LyricLine(val time: Double, val text: String)

/** [lines] are timed; when there are none, [plain] holds the words. */
data class Lyrics(val lines: List<LyricLine>, val plain: String, val recordDuration: Double?) {
    /**
     * Seconds to delay the lines by so they fit the audio. Lyrics are timed to
     * the studio recording, and music videos often add an intro.
     */
    fun shift(song: Song, audioSeconds: Double): Double {
        // Checked against one video. A backup upload of another length needs its own guess.
        val checked = audioSeconds <= 0 || song.duration <= 0 || abs(audioSeconds - song.duration) <= SAME
        if (song.sync == "exact" && checked) return song.lyricOffset
        val length = if (audioSeconds > 0) audioSeconds else song.duration.toDouble()
        val end = lines.lastOrNull()?.time
        if (end == null || length <= 0) return song.lyricOffset
        if (recordDuration != null && recordDuration >= end) {
            val extra = length - recordDuration
            return if (extra > 2 && extra <= 75) extra else 0.0
        }
        val gap = length - end
        return if (gap >= 30) (gap - 5).coerceIn(0.0, 180.0) else 0.0
    }

    /** Index of the line being sung at [seconds], or -1 before the first. */
    fun lineAt(seconds: Double): Int {
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) / 2
            if (lines[mid].time <= seconds + LEAD) {
                found = mid
                low = mid + 1
            } else high = mid - 1
        }
        return found
    }

    /** Milliseconds until the line after [line] is due, at most half a second. */
    fun untilNext(line: Int, seconds: Double, speed: Float): Long {
        val next = lines.getOrNull(line + 1) ?: return 500
        return ceil((next.time - LEAD - seconds) / speed * 1000).toLong().coerceIn(4, 500)
    }

    companion object {
        /** Lines light up this much early, in seconds: the color takes a moment to change. The website does the same (timing.ts). */
        const val LEAD = 0.1

        /** The upload that plays is the one that was checked if its length is this close, in seconds. */
        private const val SAME = 3.0

        private val STAMP = Regex("""\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")

        /** Parses "[mm:ss.xx]text" lines; one line may carry several times. */
        fun parse(lrc: String): List<LyricLine> = lrc.lineSequence().flatMap { raw ->
            val text = raw.replace(STAMP, "").trim().ifEmpty { "♪" }
            STAMP.findAll(raw).map { m ->
                val (min, sec, frac) = m.destructured
                LyricLine(min.toInt() * 60 + sec.toInt() + frac.padEnd(3, '0').toInt() / 1000.0, text)
            }
        }.sortedBy { it.time }.toList()
            .let { all -> all.filterIndexed { i, l -> !(l.text == "♪" && i > 0 && all[i - 1].text == "♪") } }
    }
}

/** Gets lyrics from the WUBZ website's API. */
class LyricsClient(private val client: OkHttpClient, private val base: String = "https://wubz.vercel.app") {
    private val cache = ConcurrentHashMap<String, Lyrics>()

    /** Null when there are none. Throws when offline. Blocks: call it off the main thread. */
    fun get(song: Song): Lyrics? {
        // The catalog was checked: nothing exists for these, and a guess could be another song's words.
        if (song.sync == "none") return null
        cache[song.id]?.let { return it }
        val url = "$base/api/lyrics".toHttpUrl().newBuilder()
            .addQueryParameter("artist", song.mainArtist)
            .addQueryParameter("track", song.title)
            .apply {
                song.lrclibId?.let { addQueryParameter("id", it.toString()) }
                if (song.duration > 0) addQueryParameter("duration", song.duration.toString())
            }.build()
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw IOException("Lyrics: HTTP ${r.code}")
            val o = JSONObject(r.body!!.string())
            val synced = if (o.isNull("syncedLyrics")) "" else o.getString("syncedLyrics")
            val plain = if (o.isNull("plainLyrics")) "" else o.getString("plainLyrics")
            val lyrics = Lyrics(
                Lyrics.parse(synced).map { it.copy(text = Romanize.line(it.text, song.lang)) },
                plain.lines().joinToString("\n") { Romanize.line(it, song.lang) }.trim(),
                if (o.isNull("recordDuration")) null else o.getDouble("recordDuration"),
            )
            if (lyrics.lines.isEmpty() && lyrics.plain.isEmpty()) return null
            cache[song.id] = lyrics
            return lyrics
        }
    }
}
