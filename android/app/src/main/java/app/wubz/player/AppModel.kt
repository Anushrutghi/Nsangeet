package app.wubz.player

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/** What the screens show and do. Talks to [PlaybackService], which does the playing. */
class AppModel(app: Application) : AndroidViewModel(app) {
    val store = Store.get(app)
    val catalog = Catalog(asset("catalog.json"), asset("playlists.json"))
    val lyrics = LyricsClient(YouTube.client)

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

    private fun read(p: Player) {
        index = p.currentMediaItemIndex
        song = queue.getOrNull(index)
        playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playerError == null
        loading = playing && p.playbackState == Player.STATE_BUFFERING
        repeat = p.repeatMode
        problem = p.playerError?.let { "Can’t play this right now. Check your connection, then tap play." }
    }

    /** Seconds into the song. */
    fun position() = (player?.currentPosition ?: 0) / 1000.0

    fun duration(): Double = player?.duration?.takeIf { it > 0 }?.let { it / 1000.0 } ?: song?.duration?.toDouble() ?: 0.0

    fun play(songs: List<Song>, start: Song) {
        val p = player ?: return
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

    override fun onCleared() = MediaController.releaseFuture(connecting)

    private fun asset(name: String) = getApplication<Application>().assets.open(name).bufferedReader().use { it.readText() }
}
