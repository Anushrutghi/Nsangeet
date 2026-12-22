package app.wubz.player

import java.io.IOException
import kotlin.math.abs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** What Spotify's public page says about a song. Its audio can't be played here. */
data class SpotifyTrack(val title: String, val artist: String, val seconds: Int)

/** A song that an import looks for: found, not found, or still to do. */
data class Wanted(val track: SpotifyTrack, val song: Song? = null, val missing: Boolean = false) {
    val done get() = song != null || missing
}
class SpotifyList(val name: String, val tracks: List<SpotifyTrack>)

/** Reads shared Spotify links and finds the same songs on YouTube. */
class Spotify(private val client: OkHttpClient, private val source: SearchSource, private val base: String = "https://open.spotify.com") {
    /** Blocks: call it off the main thread. */
    fun read(link: String): SpotifyList {
        val (kind, id) = LINK.find(link)?.destructured ?: throw IOException("Not a Spotify link")
        val request = Request.Builder().url("$base/embed/$kind/$id").header("User-Agent", "Mozilla/5.0").build()
        val html = client.newCall(request).execute().use {
            if (!it.isSuccessful) throw IOException("Spotify: HTTP ${it.code}")
            it.body!!.string()
        }
        val data = DATA.find(html)?.groupValues?.get(1) ?: throw IOException("Spotify's page has changed")
        val entity = JSONObject(data).optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")
            ?.optJSONObject("data")?.optJSONObject("entity") ?: throw IOException("This Spotify link is private or gone")
        val list = entity.optJSONArray("trackList")
        val tracks = if (list != null && list.length() > 0) {
            List(list.length()) { list.getJSONObject(it) }.map {
                SpotifyTrack(it.getString("title"), it.optString("subtitle").replace('\u00a0', ' '), it.optInt("duration") / 1000)
            }
        } else {
            val artists = entity.optJSONArray("artists")
            val names = List(artists?.length() ?: 0) { artists!!.getJSONObject(it).getString("name") }
            listOf(SpotifyTrack(entity.getString("name"), names.joinToString(", "), entity.optInt("duration") / 1000))
        }
        return SpotifyList(entity.optString("name"), tracks)
    }

    /**
     * The same song in WUBZ or on YouTube, or null when nothing is surely the same:
     * title, version, artist and length must agree. Blocks.
     */
    fun match(track: SpotifyTrack, catalog: List<Song> = emptyList()): Song? {
        here(track, catalog)?.let { return it }
        for (kind in Kind.entries) pick(track, source.page("${track.title} ${track.artist}", kind, null).songs)?.let { return it }
        return null
    }

    /** The same song in WUBZ itself: needs no search. */
    fun here(track: SpotifyTrack, catalog: List<Song>): Song? = pick(track, catalog)

    private fun pick(track: SpotifyTrack, songs: List<Song>): Song? {
        val title = plain(clean(track.title))
        val artists = track.artist.split(',').map { plain(it) }.filter { it.isNotEmpty() }
        val versions = versions("${track.title} ${track.artist}")
        return songs.mapNotNull { song ->
            if (versions("${song.title} ${song.artist}") != versions) return@mapNotNull null
            val off = if (track.seconds == 0 || song.duration == 0) null else abs(song.duration - track.seconds)
            if (off != null && off > 10) return@mapNotNull null
            val name = plain("${song.title} ${song.artist}")
            val by = artists.isEmpty() || artists.any { it in name }
            val other = plain(clean(song.title))
            // "Ko Hola Tyo 2" is not "Ko Hola Tyo".
            val sequel = NEXT_PART.containsMatchIn(other.substringAfter(title, ""))
            val score = when {
                title.isEmpty() || sequel -> return@mapNotNull null
                other == title && by -> 0
                title in other && by -> 1
                by && off != null && off <= 5 && spelledAlike(clean(track.title), song.title) -> 2
                other == title && off != null && off <= 4 -> 3
                else -> return@mapNotNull null
            }
            song to score * 100 + (off ?: 10)
        }.minByOrNull { it.second }?.first
    }

    private fun versions(text: String) = VERSION.findAll(text.lowercase()).map { it.value }.toSet()

    /** Nepali and Hindi names have many spellings: "Lekaki He Maya", "Lekaki Hey Maya". */
    private fun spelledAlike(title: String, other: String): Boolean {
        val want = WORD.findAll(title.lowercase()).map { it.value }.toList()
        val got = WORD.findAll(other.lowercase()).map { it.value }.toList()
        return want.size > 1 && want.all { w -> got.any { distance(w, it) <= maxOf(1, maxOf(w.length, it.length) / 3) } }
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1).also { it[0] = i }
            for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    companion object {
        private val LINK = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(playlist|album|track)/([A-Za-z0-9]+)""")
        private val DATA = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

        private val EXTRA = Regex("""\s*[(\[][^)\]]*[)\]]|\s+-\s+(?:from|feat|with|single|radio|remaster|\d{4}).*""", RegexOption.IGNORE_CASE)
        private val WORD = Regex("""[\p{L}\p{M}\p{N}]+""")
        private val NEXT_PART = Regex("""^[2-9](?!\d)""")

        private fun clean(title: String) = title.replace(EXTRA, "").ifBlank { title }

        /** The same for every way of sharing one playlist: "playlist/37i9…". */
        fun key(link: String) = LINK.find(link)?.destructured?.let { (kind, id) -> "$kind/$id" }

        fun isLink(text: String) = LINK.containsMatchIn(text)
    }
}
