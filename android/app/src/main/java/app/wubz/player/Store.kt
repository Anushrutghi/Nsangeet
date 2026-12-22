package app.wubz.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Likes, recently played and the last queue, kept on the phone. */
class Store private constructor(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("wubz", Context.MODE_PRIVATE)
    private val _likes = MutableStateFlow(read("likes"))
    private val _recents = MutableStateFlow(read("recents"))
    val likes: StateFlow<List<Song>> = _likes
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
        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }
    }
}
