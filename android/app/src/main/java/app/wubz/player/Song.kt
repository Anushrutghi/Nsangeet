package app.wubz.player

import org.json.JSONArray
import org.json.JSONObject

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val lang: String,
    /** Best upload first, then backups. */
    val videoIds: List<String>,
    /** Seconds; 0 when unknown. */
    val duration: Int = 0,
    val lrclibId: Long? = null,
    /** How well lyrics fit this video: exact, approx, plain, none; null for songs found by search. */
    val sync: String? = null,
    val lyricOffset: Double = 0.0,
    /** Square cover. Catalog songs have none and use the video's thumbnail. */
    val art: String? = null,
    /** Views of its most played official video, December 2026; 0 when unknown. */
    val views: Long = 0,
) {
    val cover get() = art ?: "https://i.ytimg.com/vi/${videoIds[0]}/mqdefault.jpg"
    val largeCover get() = art ?: "https://i.ytimg.com/vi/${videoIds[0]}/hqdefault.jpg"

    /** "Sushant KC ft. Jhuma Limbu" becomes "Sushant KC". */
    val mainArtist get() = artist.split(FEATURING)[0].trim()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist).put("lang", lang)
        .put("videoIds", JSONArray(videoIds)).put("duration", duration)
        .put("lrclibId", lrclibId).put("sync", sync).put("lyricOffset", lyricOffset).put("art", art).put("views", views)

    companion object {
        private val FEATURING = Regex("""\s*(?:&|,|\bft\.?|\bfeat\.?)\s*""", RegexOption.IGNORE_CASE)

        fun fromJson(o: JSONObject): Song {
            val ids = o.getJSONArray("videoIds")
            return Song(
                id = o.getString("id"),
                title = o.getString("title"),
                artist = o.getString("artist"),
                lang = o.optString("lang"),
                videoIds = List(ids.length()) { ids.getString(it) },
                duration = o.optInt("duration"),
                lrclibId = if (o.isNull("lrclibId")) null else o.getLong("lrclibId"),
                sync = if (o.isNull("sync")) null else o.getString("sync"),
                lyricOffset = o.optDouble("lyricOffset", 0.0),
                art = if (o.isNull("art")) null else o.getString("art"),
                views = o.optLong("views"),
            )
        }

        fun listFromJson(text: String): List<Song> {
            val a = JSONArray(text)
            return List(a.length()) { fromJson(a.getJSONObject(it)) }
        }

        fun listToJson(songs: List<Song>) = JSONArray(songs.map { it.toJson() }).toString()
    }
}

/** 6400000000 becomes "6.4B plays". */
fun plays(views: Long): String {
    val (n, unit) = when {
        views >= 1_000_000_000 -> views / 1e9 to "B"
        views >= 1_000_000 -> views / 1e6 to "M"
        else -> views / 1e3 to "K"
    }
    return String.format(java.util.Locale.ROOT, if (n < 10 && unit != "K") "%.1f" else "%.0f", n) + "$unit plays"
}

/** A list of songs with a page of its own: a playlist or an artist. */
data class Collection(
    val name: String,
    val songs: List<Song>,
    /** The Spotify list it came from, and what became of each of its songs. */
    val link: String? = null,
    val wanted: List<Wanted> = emptyList(),
)

/** The songs that ship with the app, from the same files the website uses. */
class Catalog(catalogJson: String, playlistsJson: String) {
    val songs = Song.listFromJson(catalogJson).filter { it.videoIds.isNotEmpty() }

    /** The most played songs of all time, by YouTube views. */
    val hits = Collection("All-time hits", songs.sortedByDescending { it.views }.take(100))
    val nepalHits = Collection("Biggest in Nepal", songs.filter { it.lang == "ne" }.sortedByDescending { it.views }.take(30))
    val artists = songs.groupBy { it.mainArtist }.map { Collection(it.key, it.value) }
        .sortedWith(compareByDescending<Collection> { it.songs.size }.thenBy { it.name })
    val playlists: List<Collection> = run {
        val byId = songs.associateBy { it.id }
        val a = JSONArray(playlistsJson)
        List(a.length()) {
            val p = a.getJSONObject(it)
            val ids = p.getJSONArray("trackIds")
            Collection(p.getString("name"), List(ids.length()) { i -> byId[ids.getString(i)] }.filterNotNull())
        }.filter { it.songs.isNotEmpty() }
    }

    fun search(query: String): List<Song> {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return songs.filter { s ->
            val text = "${s.title} ${s.artist}".lowercase()
            words.all { it in text }
        }
    }
}
