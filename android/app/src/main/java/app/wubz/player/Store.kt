package app.wubz.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One time a song was played. */
data class Play(val song: Song, val at: Long)

/** Likes, history, playlists and the last queue, kept on the phone. */
class Store private constructor(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("wubz", Context.MODE_PRIVATE)
    private val _likes = MutableStateFlow(read("likes"))
    private val _recents = MutableStateFlow(read("recents"))
    private val _history = MutableStateFlow(
        runCatching { historyFromJson(JSONArray(prefs.getString("history", null) ?: "[]")) }.getOrDefault(emptyList()),
    )
    private val _searches = MutableStateFlow(
        runCatching { strings(JSONArray(prefs.getString("searches", null) ?: "[]")) }.getOrDefault(emptyList()),
    )
    private val _playlists = MutableStateFlow(
        runCatching { playlistsFromJson(JSONArray(prefs.getString("playlists", null) ?: "[]")) }.getOrDefault(emptyList()),
    )
    val likes: StateFlow<List<Song>> = _likes
    val recents: StateFlow<List<Song>> = _recents

    /** Newest first. */
    val history: StateFlow<List<Play>> = _history
    val searches: StateFlow<List<String>> = _searches

    /** The user's own playlists, newest first. */
    val playlists: StateFlow<List<Collection>> = _playlists

    fun toggleLike(song: Song) {
        val old = _likes.value
        _likes.value = if (old.any { it.id == song.id }) old.filter { it.id != song.id } else listOf(song) + old
        write("likes", _likes.value)
    }

    fun addRecent(song: Song) {
        if (_recents.value.firstOrNull()?.id == song.id) return
        _recents.value = (listOf(song) + _recents.value.filter { it.id != song.id }).take(60)
        _history.value = (listOf(Play(song, System.currentTimeMillis())) + _history.value).take(300)
        write("recents", _recents.value)
        writeHistory()
    }

    fun clearRecents() {
        _recents.value = emptyList()
        _history.value = emptyList()
        write("recents", emptyList())
        writeHistory()
        clearSearches()
    }

    fun addSearch(text: String) {
        val s = text.trim().take(80)
        if (s.length < 2) return
        _searches.value = (listOf(s) + _searches.value.filter { !it.equals(s, ignoreCase = true) }).take(12)
        writeSearches()
    }

    fun clearSearches() {
        _searches.value = emptyList()
        writeSearches()
    }

    private fun writeSearches() {
        val now = _searches.value
        save("searches") { JSONArray(now).toString() }
    }

    // ---------- playlists ----------

    fun createPlaylist(name: String, songs: List<Song> = emptyList()): Collection {
        val list = Collection(name.trim().take(80).ifEmpty { "New playlist" }, songs.distinctBy { it.id }, id = newId())
        _playlists.value = listOf(list) + _playlists.value
        writePlaylists()
        return list
    }

    private fun change(id: String, edit: (Collection) -> Collection) {
        _playlists.value = _playlists.value.map { if (it.id == id) edit(it) else it }
        writePlaylists()
    }

    fun describe(id: String, name: String, about: String) =
        change(id) { it.copy(name = name.trim().take(80).ifEmpty { it.name }, about = about.trim().take(300)) }

    fun setSongs(id: String, songs: List<Song>) = change(id) { it.copy(songs = songs) }

    /** False if every song was already there. */
    fun addTo(id: String, songs: List<Song>): Boolean {
        val have = _playlists.value.find { it.id == id }?.songs?.map { it.id }?.toSet() ?: return false
        val fresh = songs.filter { it.id !in have }.distinctBy { it.id }
        if (fresh.isNotEmpty()) change(id) { it.copy(songs = it.songs + fresh) }
        return fresh.isNotEmpty()
    }

    fun removePlaylist(id: String) {
        _playlists.value = _playlists.value.filter { it.id != id }
        writePlaylists()
    }

    /** Saves a list to be found. The same link again updates the playlist and keeps what was found. */
    fun saveImport(link: String, name: String, tracks: List<SpotifyTrack>) {
        val old = _playlists.value.find { it.link == link }
        // Songs that any playlist found before, and those this one looked for in vain, need no new search.
        val known = _playlists.value.flatMap { it.wanted }.filter { it.song != null }.associateBy { it.track } +
            old?.wanted.orEmpty().filter { it.done }.associateBy { it.track }
        val wanted = tracks.map { known[it] ?: Wanted(it) }
        val was = songsOf(old?.wanted.orEmpty()).map { it.id }.toSet()
        val has = old?.songs.orEmpty().map { it.id }.toSet()
        // Songs you took out stay out, and songs you added stay in.
        val songs = (songsOf(wanted).filter { it.id in has || it.id !in was } + old?.songs.orEmpty().filter { it.id !in was }).distinctBy { it.id }
        val list = Collection(old?.name ?: name, songs, link, wanted, old?.id ?: newId(), old?.about.orEmpty())
        _playlists.value = listOf(list) + _playlists.value.filter { it !== old }
        writePlaylists()
    }

    fun changeImport(link: String, change: (Wanted) -> Wanted) {
        _playlists.value = _playlists.value.map { list ->
            if (list.link != link) return@map list
            val wanted = list.wanted.map(change)
            val before = songsOf(list.wanted)
            val after = songsOf(wanted)
            // Once the user changed the list by hand, new finds go to the end.
            val songs = if (list.songs == before) after else (list.songs + (after - before.toSet())).distinctBy { it.id }
            list.copy(songs = songs, wanted = wanted)
        }
        writePlaylists()
    }

    private fun songsOf(wanted: List<Wanted>) = wanted.mapNotNull { it.song }.distinctBy { it.id }

    private fun writePlaylists() {
        val now = _playlists.value
        save("playlists") { playlistsToJson(now).toString() }
    }

    private fun writeHistory() {
        val now = _history.value
        save("history") { historyToJson(now).toString() }
    }

    // Long lists take a while to turn into text and to save, and an import changes them for every song it finds.
    // On the thread that draws the app, that would freeze it.
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "store") }
    private val waiting = ConcurrentHashMap<String, () -> String>()

    /** Saves [text] soon. When it changes again before that, only the last one is saved. */
    private fun save(key: String, text: () -> String) {
        if (waiting.put(key, text) != null) return
        writer.execute { waiting.remove(key)?.let { prefs.edit(commit = true) { putString(key, it()) } } }
    }

    /** Waits until all is saved. */
    internal fun settle() { writer.submit {}.get() }

    // ---------- backup ----------

    /** Everything as text, in the website's own format, so either one can read the other's. */
    fun backup(): String {
        val lists = _playlists.value
        val songs = (_likes.value + _recents.value + _history.value.map { it.song } + lists.flatMap { it.songs }).distinctBy { it.id }
        return JSONObject()
            .put("wubz", 2)
            .put("likes", ids(_likes.value))
            .put("recents", ids(_recents.value))
            .put("history", JSONArray(_history.value.map { JSONObject().put("id", it.song.id).put("at", it.at) }))
            .put("searches", JSONArray(_searches.value))
            .put("songs", JSONArray(songs.map { it.copy(sync = it.sync ?: "approx").toJson() }))
            .put("playlists", JSONArray(lists.map { p ->
                val o = JSONObject().put("id", p.id).put("name", p.name).put("about", p.about).put("trackIds", ids(p.songs))
                if (p.link != null) {
                    o.put("from", if (p.fromSpotify) "spotify" else "list").put("wanted", wantedToJson(p.wanted))
                    if (p.fromSpotify) o.put("link", "https://open.spotify.com/${p.link}")
                }
                o
            }))
            .toString()
    }

    /** Adds what a backup of the app or the website holds to what is here. Throws if the text isn't one. */
    fun restore(text: String, catalog: List<Song> = emptyList()) {
        val o = JSONObject(text)
        require(o.has("wubz")) { "Not a WUBZ backup" }
        val b = if (o.getInt("wubz") == 1) firstFormat(o) else secondFormat(o, catalog)
        _likes.value = (_likes.value + b.likes).distinctBy { it.id }
        _recents.value = (_recents.value + b.recents).distinctBy { it.id }.take(60)
        _history.value = (_history.value + b.history).distinct().sortedByDescending { it.at }.take(300)
        _searches.value = (_searches.value + b.searches).distinct().take(12)
        val ids = _playlists.value.map { it.id }.toSet()
        val links = _playlists.value.mapNotNull { it.link }.toSet()
        _playlists.value = _playlists.value + b.playlists.filter { it.id !in ids && it.link !in links }
        write("likes", _likes.value)
        write("recents", _recents.value)
        writeSearches()
        writeHistory()
        writePlaylists()
    }

    private class Backup(
        val likes: List<Song>, val recents: List<Song>, val history: List<Play>, val searches: List<String>, val playlists: List<Collection>,
    )

    private fun firstFormat(o: JSONObject) = Backup(
        Song.listFromJson(o.getJSONArray("likes").toString()),
        Song.listFromJson(o.getJSONArray("recents").toString()),
        emptyList(), emptyList(), playlistsFromJson(o.getJSONArray("playlists")),
    )

    private fun secondFormat(o: JSONObject, catalog: List<Song>): Backup {
        val known = objects(o.optJSONArray("songs")).mapNotNull { runCatching { Song.fromJson(it) }.getOrNull() }
            .filter { it.videoIds.isNotEmpty() }.associateBy { it.id } + catalog.associateBy { it.id }
        fun songs(a: JSONArray?) = strings(a).mapNotNull { known[it] }
        return Backup(
            songs(o.optJSONArray("likes")),
            songs(o.optJSONArray("recents")),
            objects(o.optJSONArray("history")).mapNotNull { h -> known[h.optString("id")]?.let { Play(it, h.optLong("at")) } },
            strings(o.optJSONArray("searches")),
            objects(o.optJSONArray("playlists")).map { p ->
                val link = when {
                    p.has("link") -> Spotify.key(p.getString("link"))
                    p.has("wanted") -> "list/${p.getString("id")}"
                    else -> null
                }
                Collection(
                    p.getString("name"), songs(p.optJSONArray("trackIds")), link,
                    if (link == null) emptyList() else wantedFromJson(p.optJSONArray("wanted"), known),
                    p.getString("id"), p.optString("about"),
                )
            },
        )
    }

    // ---------- the last queue ----------

    fun saveQueue(songs: List<Song>) = write("queue", songs)

    fun savePlace(index: Int, position: Long) = writer.execute {
        prefs.edit(commit = true) {
            putInt("index", index)
            putLong("position", position)
        }
    }

    /** Ask for this one first: it waits for what is still being saved. */
    fun queue(): List<Song> {
        settle()
        return read("queue")
    }
    fun index() = prefs.getInt("index", 0)
    fun position() = prefs.getLong("position", 0)

    private fun read(key: String) =
        runCatching { Song.listFromJson(prefs.getString(key, null) ?: "[]") }.getOrDefault(emptyList())

    private fun write(key: String, songs: List<Song>) = save(key) { Song.listToJson(songs) }

    companion object {
        private fun newId() = UUID.randomUUID().toString()
        private fun ids(songs: List<Song>) = JSONArray(songs.map { it.id })
        private fun strings(a: JSONArray?) = List(a?.length() ?: 0) { a!!.getString(it) }
        private fun objects(a: JSONArray?) = List(a?.length() ?: 0) { a!!.getJSONObject(it) }

        private fun historyToJson(plays: List<Play>) = JSONArray(plays.map { JSONObject().put("song", it.song.toJson()).put("at", it.at) })
        private fun historyFromJson(a: JSONArray) = objects(a).map { Play(Song.fromJson(it.getJSONObject("song")), it.getLong("at")) }

        private fun wantedToJson(wanted: List<Wanted>) = JSONArray(wanted.map { w ->
            JSONObject().put("title", w.track.title).put("artist", w.track.artist).put("seconds", w.track.seconds)
                .put("id", w.song?.id).put("missing", w.missing)
        })

        private fun wantedFromJson(a: JSONArray?, songs: Map<String, Song>) = objects(a).map { w ->
            Wanted(
                SpotifyTrack(w.getString("title"), w.optString("artist"), w.optInt("seconds")),
                if (w.isNull("id")) null else songs[w.getString("id")],
                w.optBoolean("missing"),
            )
        }

        private fun playlistsToJson(lists: List<Collection>) = JSONArray(
            lists.map { list ->
                val o = JSONObject().put("id", list.id).put("name", list.name).put("about", list.about)
                    .put("songs", JSONArray(Song.listToJson(list.songs)))
                if (list.link != null) o.put("link", list.link).put("wanted", wantedToJson(list.wanted))
                // Found songs that the user took out of the list are still needed to know they were found.
                val here = list.songs.mapTo(HashSet()) { it.id }
                val out = list.wanted.mapNotNull { it.song }.filter { it.id !in here }
                if (out.isNotEmpty()) o.put("removed", JSONArray(Song.listToJson(out)))
                o
            },
        )

        private fun playlistsFromJson(a: JSONArray) = objects(a).map { o ->
            val songs = Song.listFromJson(o.getJSONArray("songs").toString())
            val removed = o.optJSONArray("removed")?.let { Song.listFromJson(it.toString()) }.orEmpty()
            val name = o.getString("name")
            Collection(
                name, songs, if (o.isNull("link")) null else o.getString("link"),
                wantedFromJson(o.optJSONArray("wanted"), (songs + removed).associateBy { it.id }),
                // Playlists from before 0.4 were known by their name.
                o.optString("id").ifEmpty { "name-$name" }, o.optString("about"),
            )
        }

        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }
    }
}
