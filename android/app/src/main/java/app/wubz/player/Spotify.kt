package app.wubz.player

import java.io.IOException
import kotlin.math.abs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** What Spotify's public page says about a song. Its audio can't be played here. */
data class SpotifyTrack(val title: String, val artist: String, val seconds: Int)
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

    /** The same song on YouTube, or null. Blocks. */
    fun match(track: SpotifyTrack): Song? {
        val found = source.page("${track.title} ${track.artist}", Kind.Songs, null).songs
        val wanted = songKey(Song("", track.title, track.artist, "", listOf("")))
        val close = found.filter { track.seconds == 0 || it.duration == 0 || abs(it.duration - track.seconds) <= 10 }
        return close.find { songKey(it) == wanted }
            ?: found.find { songKey(it) == wanted }
            ?: close.find { songKey(it).substringBefore('|') == wanted.substringBefore('|') }
    }

    companion object {
        private val LINK = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(playlist|album|track)/([A-Za-z0-9]+)""")
        private val DATA = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

        fun isLink(text: String) = LINK.containsMatchIn(text)
    }
}
