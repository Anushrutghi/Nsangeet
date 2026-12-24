package app.wubz.player

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageInstaller
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import java.io.IOException
import java.util.Calendar
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

const val SITE = "https://wubz.anushrut.com.np"

/** What the screens show and do. Talks to [PlaybackService], which does the playing. */
class AppModel(app: Application) : AndroidViewModel(app) {
    val store = Store.get(app)
    val settings = Settings.get(app)
    val catalog = Catalog(asset("catalog.json"), asset("playlists.json"))
    val remixes = Song.listFromJson(asset("remixes.json"))
    var lyrics = LyricsClient(YouTube.client)
        internal set // by tests
    private val spotify = Spotify(YouTube.client, YouTube)

    /** Settings asks to see the opening again. */
    var playOpening by mutableStateOf(false)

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

    /** Goes on with imports that were cut off when the app closed. */
    fun resumeImports() = store.playlists.value.mapNotNull { it.link }.filter { it !in imports }.forEach(::findSongs)

    private val listener get() = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) readQueue(player)
            read(player)
        }
    }

    private fun readQueue(p: Player) {
        val now = List(p.mediaItemCount) { p.getMediaItemAt(it).toSong() }.filterNotNull()
        if (now != queue) queue = now
    }

    /** Fills the screens without a player, for tests that look at them. */
    internal fun showForTest(songs: List<Song>, at: Int) {
        queue = songs
        index = at
        song = songs[at]
        playing = true
    }

    private fun read(p: Player) {
        val to = p.currentMediaItemIndex
        if (to != index) {
            // A song that ended by itself always goes on.
            if (!asked) heading = if (to < index && to > 0) -1 else 1
            asked = false
        }
        index = to
        song = queue.getOrNull(index)
        playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playerError == null
        loading = playing && p.playbackState == Player.STATE_BUFFERING
        repeat = p.repeatMode
        problem = p.playerError?.let { "Can’t play this right now. Check your connection, then tap play." }
    }

    /** Seconds into what is playing: the song, or the part of it that Remix picked. */
    fun position() = (Extras.position() ?: player?.currentPosition ?: 0) / 1000.0

    /** Where the playing part starts in the song. */
    fun partStart() = player?.currentMediaItem?.startsAt ?: 0.0

    fun songLength() = if (partStart() > 0) song?.duration?.toDouble() ?: 0.0 else duration()

    fun duration(): Double = player?.duration?.takeIf { it > 0 }?.let { it / 1000.0 } ?: song?.duration?.toDouble() ?: 0.0

    /** The list that is playing. */
    var from by mutableStateOf("WUBZ")
        private set

    fun play(songs: List<Song>, start: Song, name: String = "WUBZ") {
        val p = player ?: return
        from = name
        Extras.dropParty()
        p.setMediaItems(songs.map { it.toMediaItem() }, songs.indexOf(start).coerceAtLeast(0), 0)
        p.prepare()
        p.play()
    }

    fun shufflePlay(songs: List<Song>, name: String = "WUBZ") = songs.shuffled().let { if (it.isNotEmpty()) play(it, it[0], name) }

    /** Plays songs like this one, starting with it. */
    fun radio(song: Song) {
        val name = "${song.title} radio"
        if (!song.id.startsWith("yt-")) return play(listOf(song) + catalog.radio(song), song, name)
        play(listOf(song), song, name)
        viewModelScope.launch {
            val more = attempt { YouTube.similar(song) } ?: return@launch say("Can’t reach YouTube right now")
            val p = player ?: return@launch
            val have = queue.map { it.id }.toSet()
            if (this@AppModel.song?.id == song.id) p.addMediaItems(more.filter { it.id !in have }.map { it.toMediaItem() })
        }
    }

    // ---------- short messages ----------

    var message by mutableStateOf<String?>(null)
        private set
    private var hide: Job? = null

    /** What Undo does, while the message can be undone. */
    var undo by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun say(text: String, onUndo: (() -> Unit)? = null) {
        message = text
        undo = onUndo
        hide?.cancel()
        hide = viewModelScope.launch {
            delay(if (onUndo == null) 2_200 else 5_000)
            message = null
            undo = null
        }
    }

    // ---------- new versions of the app ----------

    /** The version on the website, when it is newer than this one. */
    var update by mutableStateOf<String?>(null)
        private set
    private val installed = app.packageManager.getPackageInfo(app.packageName, 0)
    val version get() = installed.versionName.orEmpty()

    /** Whether to show the update now: once each time WUBZ is opened, and when asked for. */
    var offering by mutableStateOf(false)
    var getting by mutableStateOf<Getting>(Getting.No)
        private set
    internal var checked = 0L

    /** WUBZ came to the front. It can stay in memory for days, so this looks again after a few hours. */
    fun opened() {
        if (getting == Getting.Allow && getApplication<Application>().packageManager.canRequestPackageInstalls()) return getUpdate()
        if (System.currentTimeMillis() - checked > 6 * 3_600_000L) checkForUpdate()
    }

    /** What the website says about its app: version and fingerprint. Blocks. */
    private fun newestVersion() =
        YouTube.client.newCall(Request.Builder().url("${BuildConfig.UPDATES}/app.json").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            JSONObject(r.body!!.string())
        }

    fun checkForUpdate(tell: Boolean = false) {
        viewModelScope.launch {
            val newest = attempt { newestVersion() }
            if (newest != null) {
                checked = System.currentTimeMillis()
                offer(newest.takeIf { it.optLong("code") > PackageInfoCompat.getLongVersionCode(installed) }?.optString("version"))
            }
            if (tell && update == null) say(if (newest == null) "Can’t check right now" else "You have the newest version")
        }
    }

    internal fun offer(version: String?) {
        if (version != update && getting !is Getting.Loading && getting != Getting.Installing) getting = Getting.No
        update = version
        if (version != null) offering = true
    }

    /** Downloads the new version and puts it in place, all from inside the app. */
    fun getUpdate() {
        if (getting is Getting.Loading || getting == Getting.Installing) return
        val app = getApplication<Application>()
        if (!app.packageManager.canRequestPackageInstalls()) {
            getting = Getting.Allow
            return
        }
        getting = Getting.Loading(0f)
        viewModelScope.launch {
            val file = File(app.cacheDir, "update/wubz.apk")
            val code = PackageInfoCompat.getLongVersionCode(installed)
            val ok = attempt {
                // Asked again now: the website may have a newer one since WUBZ opened.
                downloadExact(YouTube.client, "${BuildConfig.UPDATES}/wubz.apk", newestVersion().optString("sha256"), file) { getting = Getting.Loading(it) }
                versionIn(app, file) > code
            }
            if (ok != true) return@launch run { getting = Getting.Failed }
            getting = Getting.Installing
            installAnswer.value = null
            if (attempt { install(app, file) } == null) return@launch run { getting = Getting.Failed }
            // Only a "no" comes back: when it works, Android closes this version.
            val answer = installAnswer.filterNotNull().first()
            getting = if (answer == PackageInstaller.STATUS_FAILURE_ABORTED) Getting.Ready(file) else Getting.Failed
        }
    }

    fun toggle() {
        val p = player ?: return
        if (playing) return p.pause()
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.play()
    }

    /** Which way the user went last: 1 to later songs, -1 back. */
    var heading = 1
        private set
    private var asked = false

    private fun head(way: Int) {
        heading = way
        asked = true
    }

    /** The song [by] places further, as the player would go there. */
    fun neighbour(by: Int): Song? {
        val i = index + by
        return if (repeat == Player.REPEAT_MODE_ALL && queue.size > 1) queue[i.mod(queue.size)] else queue.getOrNull(i)
    }

    fun next() { head(1); moveTo { it.seekToNextMediaItem() } }
    fun previous() { head(-1); moveTo { it.seekToPrevious() } }
    fun previousSong() { head(-1); moveTo { it.seekToPreviousMediaItem() } }
    fun jumpTo(i: Int) = moveTo { head(if (i < index) -1 else 1); it.seekToDefaultPosition(i); it.play() }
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

    fun addAll(songs: List<Song>) { player?.addMediaItems(songs.map { it.toMediaItem() }) }
    fun removeFromQueue(i: Int) {
        val p = player ?: return
        val song = queue.getOrNull(i) ?: return
        p.removeMediaItem(i)
        say("Removed ${song.title}") { p.addMediaItem(i.coerceAtMost(p.mediaItemCount), song.toMediaItem()) }
    }
    fun moveInQueue(i: Int, to: Int) = player?.moveMediaItem(i, to)

    // ---------- changing a playlist ----------

    private fun songsOf(id: String) = store.playlists.value.find { it.id == id }?.songs

    /** Saves a playlist's new order. If it is what plays, the songs to come follow, and the one that is on goes on. */
    private fun change(id: String, how: (List<Song>) -> List<Song>) {
        val before = songsOf(id) ?: return
        val after = how(before)
        store.setSongs(id, after)
        val p = player ?: return
        val goal = followed(queue, before, after, queue.getOrNull(index)) ?: return
        // Only what is different moves, because putting in a new list would stop the music.
        val now = queue.toMutableList()
        for (i in now.indices.reversed()) if (goal.none { it.id == now[i].id }) { now.removeAt(i); p.removeMediaItem(i) }
        for ((to, song) in goal.withIndex()) if (now.none { it.id == song.id }) { now.add(to, song); p.addMediaItem(to, song.toMediaItem()) }
        oneMove(now.map { it.id }, goal.map { it.id })?.let { (a, b) -> p.moveMediaItem(a, b) }
    }

    fun moveInPlaylist(id: String, from: Int, to: Int) = change(id) { it.moved(from, to) }

    fun removeFromPlaylist(id: String, at: Int) {
        val song = songsOf(id)?.getOrNull(at) ?: return
        change(id) { l -> l.filter { it.id != song.id } }
        say("Removed ${song.title}") { change(id) { l -> if (l.any { it.id == song.id }) l else l.putBack(at, song) } }
    }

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

    /** Everything of the user's in one file; the website reads it too. */
    fun backup() = JSONObject(store.backup()).put("sounds", Settings.soundsToJson(settings.songSounds))
        .put("nudges", JSONObject(settings.nudges)).put("equalizers", Settings.eqsToJson(settings.ownEqs)).toString()

    fun restore(text: String) {
        store.restore(text, catalog.songs)
        JSONObject(text).optJSONObject("sounds")?.let { settings.addSongSounds(Settings.soundsFromJson(it)) }
        JSONObject(text).optJSONObject("nudges")?.let { settings.addNudges(Settings.nudgesFromJson(it)) }
        JSONObject(text).optJSONArray("equalizers")?.let { settings.addEqs(Settings.eqsFromJson(it)) }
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

    private var feed: SearchFeed? = null
    private var search: Job? = null

    fun search(text: String) {
        query = text
        search?.cancel()
        feed = null
        searchFailed = false
        found = emptyList()
        searching = text.isNotBlank()
        if (!searching) return
        if (Spotify.isLink(text)) return readSpotify(text)
        val shared = sharedList(text)
        if (shared != null) {
            opened = shared
            return search("")
        }
        val video = youtubeId(text)
        if (video != null) {
            search = viewModelScope.launch {
                val song = catalog.songs.find { video in it.videoIds } ?: attempt { YouTube.video(video) }
                found = listOfNotNull(song)
                searchFailed = song == null
                searching = false
            }
            return
        }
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

    /** A link that carries a whole playlist. It opens on the website, and here when pasted into search. */
    fun shareLink(list: Collection): String = Uri.parse("$SITE/playlist").buildUpon()
        .appendQueryParameter("name", list.name).appendQueryParameter("songs", list.songs.joinToString("~") { it.id }).build().toString()

    private fun sharedList(text: String): Collection? {
        val uri = Uri.parse(text.trim())
        if (uri.path != "/playlist" || uri.isOpaque) return null
        val byId = catalog.songs.associateBy { it.id }
        val songs = uri.getQueryParameter("songs")?.split("~")?.mapNotNull { byId[it] }?.distinctBy { it.id } ?: return null
        return Collection(uri.getQueryParameter("name")?.take(80) ?: "Shared playlist", songs, note = "Shared with you")
    }

    // ---------- playlists from Spotify and from lists ----------

    /** Saves a pasted list or a CSV file as a playlist and finds its songs. False if it holds no songs. */
    fun importList(text: String, name: String = "Imported playlist"): Boolean {
        val tracks = parseList(text).take(2000)
        if (tracks.isEmpty()) return false
        val key = "list/${UUID.randomUUID()}"
        store.saveImport(key, name, tracks)
        opened = store.playlists.value.first { it.link == key }
        findSongs(key)
        return true
    }

    /** The Spotify list to show now that its link was read. */
    var opened by mutableStateOf<Collection?>(null)
        private set

    fun openedShown() {
        opened = null
    }

    /** Lists whose search is on hold because YouTube can't be reached, and when it goes on. */
    var paused by mutableStateOf<Map<String, Long>>(emptyMap())
        private set
    private val imports = mutableMapOf<String, Job>()

    /** Reads the link, saves the playlist and finds its songs one by one. */
    private fun readSpotify(link: String) {
        search = viewModelScope.launch {
            val list = attempt { spotify.read(link) }
            searching = false
            searchFailed = list == null
            val key = Spotify.key(link)
            if (list == null || key == null) return@launch
            store.saveImport(key, list.name, list.tracks)
            opened = store.playlists.value.first { it.link == key }
            search("")
            findSongs(key)
        }
    }

    private fun toFind(link: String) = store.playlists.value.find { it.link == link }?.wanted.orEmpty().filter { !it.done }.map { it.track }

    /** Reads the playlist's Spotify link again: new songs come in, found ones stay. */
    fun updateFromSpotify(list: Collection) {
        val link = list.link ?: return
        if (updating) return
        updating = true
        viewModelScope.launch {
            val new = attempt { spotify.read("https://open.spotify.com/$link") }
            updating = false
            if (new == null) return@launch say("Can’t reach Spotify right now")
            val had = list.wanted.map { it.track }.toSet()
            val more = new.tracks.count { it !in had }
            store.saveImport(link, new.name, new.tracks)
            say(if (more == 0) "Already up to date" else "$more new ${if (more == 1) "song" else "songs"} from Spotify")
            findSongs(link)
        }
    }

    var updating by mutableStateOf(false)
        private set

    private fun found(link: String, track: SpotifyTrack, song: Song?) =
        store.changeImport(link) { if (it.track == track && !it.done) it.copy(song = song, missing = song == null) else it }

    /** Looks for the songs that are left. Goes on by itself after a break in the connection. */
    fun findSongs(link: String) {
        imports[link]?.cancel()
        paused = paused - link
        imports[link] = viewModelScope.launch {
            // Everything WUBZ has itself, at once and without a search.
            val open = toFind(link).distinct()
            val here = withContext(Dispatchers.Default) { open.associateWith { spotify.here(it, catalog.songs) } }
            if (here.values.any { it != null }) store.changeImport(link) { w -> here[w.track]?.takeIf { !w.done }?.let { w.copy(song = it) } ?: w }
            while (toFind(link).isNotEmpty()) {
                val left = ArrayDeque(toFind(link).distinct())
                var wait = 0L
                List(3) {
                    async {
                        while (wait == 0L) {
                            val track = left.removeFirstOrNull() ?: break
                            if (track !in toFind(link)) continue // tapped, and found, in the meantime
                            val answer = findOnce(track)
                            if (answer.wait > 0) wait = maxOf(wait, answer.wait) else found(link, track, answer.song)
                            delay(300) // too many searches at once make YouTube say no
                        }
                    }
                }.awaitAll()
                if (wait > 0) {
                    paused = paused + (link to System.currentTimeMillis() + wait)
                    delay(wait)
                    paused = paused - link
                }
            }
        }
    }

    /** The song, or how long to wait before asking again. */
    private class Answer(val song: Song?, val wait: Long = 0)

    private suspend fun findOnce(track: SpotifyTrack): Answer {
        for (pause in listOf(0L, 1_500L, 4_000L)) {
            delay(pause)
            try {
                return Answer(withContext(Dispatchers.IO) { spotify.match(track, catalog.songs) })
            } catch (e: CancellationException) {
                throw e
            } catch (_: YouTubeBusy) {
                return Answer(null, 10 * 60_000L) // it said no: leave it alone for a while
            } catch (_: Exception) {
            }
        }
        return Answer(null, 3 * 60_000L)
    }

    /** The song that was tapped before it was found: it goes before all others, and plays. */
    var finding by mutableStateOf<SpotifyTrack?>(null)
        private set

    fun playWanted(list: Collection, track: SpotifyTrack) {
        val link = list.link ?: return
        finding = track
        viewModelScope.launch {
            val answer = findOnce(track)
            if (answer.wait == 0L) found(link, track, answer.song)
            if (finding != track) return@launch // another song was tapped since
            finding = null
            val songs = store.playlists.value.find { it.link == link }?.songs.orEmpty()
            val song = answer.song
            when {
                answer.wait > 0 -> say("YouTube isn’t answering. Try again in a few minutes.")
                song == null -> say("YouTube doesn’t have ${track.title}")
                else -> play(songs.ifEmpty { listOf(song) }, songs.find { it.id == song.id } ?: song, list.name)
            }
        }
    }

    fun retryMissing(link: String) {
        store.changeImport(link) { it.copy(missing = false) }
        findSongs(link)
    }

    fun chooseSong(link: String, track: SpotifyTrack, song: Song) =
        store.changeImport(link) { if (it.track == track) it.copy(song = song, missing = false) else it }

    /** Songs to choose from, or null when YouTube can't be reached. */
    suspend fun songsFor(text: String): List<Song>? = attempt {
        (catalog.search(text).take(3) + YouTube.page(text, Kind.Songs, null).songs + YouTube.page(text, Kind.Videos, null).songs)
            .distinctBy { it.id }.take(12)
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
