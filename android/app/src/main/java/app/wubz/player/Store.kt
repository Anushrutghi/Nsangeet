package app.wubz.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Likes, recently played, saved playlists and the last queue, kept on the phone. */
class Store private constructor(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("wubz", Context.MODE_PRIVATE)
    private val _likes = MutableStateFlow(read("likes"))
    private val _recents = MutableStateFlow(read("recents"))
    private val _playlists = MutableStateFlow(
        runCatching { playlistsFromJson(JSONArray(prefs.getString("playlists", null) ?: "[]")) }.getOrDefault(emptyList()),
    )
    val likes: StateFlow<List<Song>> = _likes

    /** Lists saved from Spotify links. */
    val playlists: StateFlow<List<Collection>> = _playlists
    val recents: StateFlow<List<Song>> = _recents

    fun toggleLike(song: Song) {
        val old = _likes.value
        _likes.value = if (old.any { it.id == song.id }) old.filter { it.id != song.id } else listOf(song) + old
        write("likes", _likes.value)
    }

    fun addRecent(song: Song) {
        if (_recents.value.firstOrNull()?.id == song.id) return
        _recents.value = (listOf(song) + _recents.value.filter { it.id != song.id }).take(60)
        write("recents", _recents.value)
    }

    fun clearRecents() {
        _recents.value = emptyList()
        write("recents", emptyList())
    }

    fun savePlaylist(list: Collection) {
        _playlists.value = listOf(list) + _playlists.value.filter { it.name != list.name }
        writePlaylists()
    }

    fun removePlaylist(name: String) {
        _playlists.value = _playlists.value.filter { it.name != name }
        writePlaylists()
    }

    private fun writePlaylists() = prefs.edit { putString("playlists", playlistsToJson(_playlists.value).toString()) }

    /** Likes, history and playlists as text, for the user to keep somewhere safe. */
    fun backup(): String = JSONObject()
        .put("wubz", 1)
        .put("likes", JSONArray(Song.listToJson(_likes.value)))
        .put("recents", JSONArray(Song.listToJson(_recents.value)))
        .put("playlists", playlistsToJson(_playlists.value))
        .toString()

    /** Adds what a backup holds to what is here. Throws if the text isn't a backup. */
    fun restore(text: String) {
        val o = JSONObject(text)
        require(o.has("wubz")) { "Not a WUBZ backup" }
        val likes = Song.listFromJson(o.getJSONArray("likes").toString())
        val recents = Song.listFromJson(o.getJSONArray("recents").toString())
        val playlists = playlistsFromJson(o.getJSONArray("playlists"))
        _likes.value = (_likes.value + likes).distinctBy { it.id }
        _recents.value = (_recents.value + recents).distinctBy { it.id }.take(60)
        _playlists.value = (_playlists.value + playlists).distinctBy { it.name }
        write("likes", _likes.value)
        write("recents", _recents.value)
        writePlaylists()
    }

    fun saveQueue(songs: List<Song>) = write("queue", songs)

    fun savePlace(index: Int, position: Long) = prefs.edit {
        putInt("index", index)
        putLong("position", position)
    }

    fun queue() = read("queue")
    fun index() = prefs.getInt("index", 0)
    fun position() = prefs.getLong("position", 0)

    private fun read(key: String) =
        runCatching { Song.listFromJson(prefs.getString(key, null) ?: "[]") }.getOrDefault(emptyList())

    private fun write(key: String, songs: List<Song>) = prefs.edit { putString(key, Song.listToJson(songs)) }

    companion object {
        private fun playlistsToJson(lists: List<Collection>) = JSONArray(
            lists.map { JSONObject().put("name", it.name).put("songs", JSONArray(Song.listToJson(it.songs))) },
        )

        private fun playlistsFromJson(a: JSONArray) = List(a.length()) {
            val o = a.getJSONObject(it)
            Collection(o.getString("name"), Song.listFromJson(o.getJSONArray("songs").toString()))
        }.filter { it.songs.isNotEmpty() }

        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }
    }
}
