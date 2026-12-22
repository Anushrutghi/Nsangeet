package app.wubz.player

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screens show and do. Talks to [PlaybackService], which does the playing. */
class AppModel(app: Application) : AndroidViewModel(app) {
    val store = Store.get(app)
    val settings = Settings.get(app)
    val catalog = Catalog(asset("catalog.json"), asset("playlists.json"))
    val remixes = Song.listFromJson(asset("remixes.json"))
    val lyrics = LyricsClient(YouTube.client)
    private val spotify = Spotify(YouTube.client, YouTube)

    var song by mutableStateOf<Song?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_ALL)
        private set
    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set

    private var player: MediaController? = null
    private val connecting = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java)),
    ).buildAsync()

    init {
        connecting.addListener({
            if (connecting.isCancelled) return@addListener
            runCatching { connecting.get() }
                .onSuccess {
                    player = it
                    it.addListener(listener)
                    readQueue(it)
                    read(it)
                }
                .onFailure { problem = "Could not start the player" }
        }, ContextCompat.getMainExecutor(app))
    }

    private val listener get() = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) readQueue(player)
            read(player)
        }
    }

    private fun readQueue(p: Player) {
        queue = List(p.mediaItemCount) { p.getMediaItemAt(it).toSong() }.filterNotNull()
    }

    /** Fills the screens without a player, for tests that look at them. */
    internal fun showForTest(songs: List<Song>, at: Int) {
        queue = songs
        index = at
        song = songs[at]
        playing = true
    }

    private fun read(p: Player) {
        index = p.currentMediaItemIndex
        song = queue.getOrNull(index)
        playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playerError == null
        loading = playing && p.playbackState == Player.STATE_BUFFERING
        repeat = p.repeatMode
        problem = p.playerError?.let { "Can’t play this right now. Check your connection, then tap play." }
    }

    /** Seconds into what is playing: the song, or the part of it that Remix picked. */
    fun position() = (player?.currentPosition ?: 0) / 1000.0

    /** Where the playing part starts in the song. */
    fun partStart() = player?.currentMediaItem?.startsAt ?: 0.0

    fun songLength() = if (partStart() > 0) song?.duration?.toDouble() ?: 0.0 else duration()

    fun duration(): Double = player?.duration?.takeIf { it > 0 }?.let { it / 1000.0 } ?: song?.duration?.toDouble() ?: 0.0

    fun play(songs: List<Song>, start: Song) {
        val p = player ?: return
        Extras.dropParty()
        p.setMediaItems(songs.map { it.toMediaItem() }, songs.indexOf(start).coerceAtLeast(0), 0)
        p.prepare()
        p.play()
    }

    fun shufflePlay(songs: List<Song>) = songs.shuffled().let { if (it.isNotEmpty()) play(it, it[0]) }

    fun toggle() {
        val p = player ?: return
        if (playing) return p.pause()
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.play()
    }

    fun next() = moveTo { it.seekToNextMediaItem() }
    fun previous() = moveTo { it.seekToPrevious() }
    fun previousSong() = moveTo { it.seekToPreviousMediaItem() }
    fun jumpTo(i: Int) = moveTo { it.seekToDefaultPosition(i); it.play() }
    fun seek(seconds: Double) = moveTo { it.seekTo((seconds * 1000).toLong()) }

    private fun moveTo(step: (Player) -> Unit) {
        val p = player ?: return
        step(p)
        // After an error the player is idle and needs waking up.
        if (p.playbackState == Player.STATE_IDLE && p.playWhenReady) p.prepare()
    }

    fun playNext(song: Song) = add(song) { index + 1 }
    fun addToQueue(song: Song) = add(song) { it.mediaItemCount }

    private fun add(song: Song, at: (Player) -> Int) {
        val p = player ?: return
        if (p.mediaItemCount == 0) play(listOf(song), song) else p.addMediaItem(at(p), song.toMediaItem())
    }

    fun removeFromQueue(i: Int) = player?.removeMediaItem(i)

    /** Mixes up the songs still to come, leaving the current one playing. */
    fun shuffleUpcoming() {
        val p = player ?: return
        val rest = queue.drop(index + 1) + queue.take(index)
        if (rest.isEmpty()) return
        val from = index
        p.removeMediaItems(from + 1, p.mediaItemCount)
        p.removeMediaItems(0, from)
        p.addMediaItems(rest.shuffled().map { it.toMediaItem() })
    }

    fun cycleRepeat() {
        player?.repeatMode = when (repeat) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
    }

    fun artist(song: Song) = catalog.artists.find { it.name == song.mainArtist }

    // ---------- search ----------

    var query by mutableStateOf("")
        private set
    var found by mutableStateOf<List<Song>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var searchFailed by mutableStateOf(false)
        private set

    /** The name of the shared Spotify playlist, album or song being shown. */
    var spotifyName by mutableStateOf<String?>(null)
        private set
    private var feed: SearchFeed? = null
    private var search: Job? = null

    fun search(text: String) {
        query = text
        search?.cancel()
        feed = null
        spotifyName = null
        searchFailed = false
        found = emptyList()
        searching = text.isNotBlank()
        if (!searching) return
        if (Spotify.isLink(text)) return readSpotify(text)
        val next = SearchFeed(text.trim(), catalog, YouTube)
        feed = next
        found = next.songs
        search = viewModelScope.launch {
            delay(400) // wait for a pause in typing
            load(next)
        }
    }

    /** The next page of results, when the end of the list comes into view. */
    fun moreResults() {
        val f = feed ?: return
        if (searching || f.done || searchFailed) return
        search = viewModelScope.launch { load(f) }
    }

    fun retrySearch() = search(query)

    private suspend fun load(f: SearchFeed) {
        searching = true
        val ok = attempt { f.more() }
        if (feed !== f) return
        found = f.songs
        searchFailed = ok == null
        searching = false
    }

    private fun readSpotify(link: String) {
        search = viewModelScope.launch {
            val list = attempt { spotify.read(link) }
            spotifyName = list?.name
            searchFailed = list == null
            for (some in list?.tracks.orEmpty().chunked(5)) {
                val songs = some.map { track -> async { attempt { spotify.match(track) } } }.awaitAll()
                found = (found + songs.filterNotNull()).distinctBy { it.id }
            }
            searching = false
        }
    }

    // ---------- fresh songs for Home ----------

    class Shelf(val title: String, val songs: List<Song>)

    var fresh by mutableStateOf<List<Shelf>>(emptyList())
        private set
    private var freshFor: String? = null

    /** Loads the shelves that come from YouTube, again only when the last played song changed. */
    fun loadFresh() {
        val last = store.recents.value.firstOrNull()
        val key = last?.id ?: "none"
        if (freshFor == key) return
        freshFor = key
        val year = Calendar.getInstance().get(Calendar.YEAR)
        viewModelScope.launch {
            val jobs = buildList {
                if (last != null) add("Because you played ${last.title}" to { YouTube.similar(last) })
                add("New Nepali songs" to { YouTube.page("new nepali songs $year", Kind.Songs, null).songs })
                add("New Hindi songs" to { YouTube.page("new bollywood songs $year", Kind.Songs, null).songs })
                for ((title, id) in YouTube.CHARTS) add(title to { YouTube.playlist(id) })
            }.map { (title, load) -> async { attempt(load)?.takeIf { it.isNotEmpty() }?.let { Shelf(title, it.take(40)) } } }
            val shelves = jobs.awaitAll().filterNotNull()
            if (shelves.isEmpty()) freshFor = null else fresh = shelves // offline: try again next time
        }
    }

    /** Runs a network call off the main thread; null if it fails. */
    private suspend fun <T> attempt(call: () -> T): T? = try {
        withContext(Dispatchers.IO) { call() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override fun onCleared() = MediaController.releaseFuture(connecting)

    private fun asset(name: String) = getApplication<Application>().assets.open(name).bufferedReader().use { it.readText() }
}
