package app.wubz.player

import android.app.PendingIntent
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private const val SONG = "song"

fun Song.toMediaItem(part: Hook? = null): MediaItem = MediaItem.Builder()
    .setMediaId(videoIds.joinToString(","))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(Uri.parse(cover))
            .setExtras(Bundle().apply { putString(SONG, toJson().toString()) })
            .build(),
    )
    .apply {
        if (part != null) {
            setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs((part.start * 1000).toLong())
                    .setEndPositionMs((part.end * 1000).toLong())
                    .build(),
            )
        }
    }
    .build()

/** Queues are read often and can hold thousands of songs, so each is only worked out once. */
private val known = LruCache<String, Song>(4000)

fun MediaItem.toSong(): Song? = mediaMetadata.extras?.getString(SONG)?.let { text ->
    known.get(text) ?: Song.fromJson(JSONObject(text)).also { known.put(text, it) }
}

/** Where in the song this item starts, in seconds: not 0 for the parts that Remix plays. */
val MediaItem.startsAt get() = clippingConfiguration.startPositionMs / 1000.0

/** The uploads that this item is played from, best first. */
private val MediaItem.ids get() = localConfiguration?.uri?.lastPathSegment ?: mediaId
private val MediaItem.hasClip get() = ids != mediaId

/** Goes on with another version of the song that is on, from the same place. It may be shorter: [seconds] long, or 0 if unknown. */
fun Player.swapPlaying(item: MediaItem, seconds: Int) {
    val index = currentMediaItemIndex
    val at = if (seconds > 0) minOf(currentPosition, (seconds - 20).coerceAtLeast(0) * 1000L) else currentPosition
    replaceMediaItem(index, item)
    seekTo(index, at)
}

/** A Remix party in progress. */
data class Party(val from: String, val count: Int)

/** A part of the song that plays over and over, in seconds. Without an end it is still being picked. */
data class Loop(val start: Double, val end: Double? = null)

/** Where to go back to from [at], in milliseconds, or null to play on. Just before the end, or the next song would start. */
fun jumpBack(at: Long, length: Long, loop: Loop?): Long? = when {
    loop?.end != null -> if (at >= minOf((loop.end * 1000).toLong(), length - 220)) (loop.start * 1000).toLong() else null
    length - at < 220 -> 0
    else -> null
}

/** What to show for a song: the upload that its sound comes from, so the two always fit. [next] is the one to get ready for. */
data class Picture(val song: String, val video: String, val next: String? = null)

/** Parts of the player that Android's media controls don't cover. The app and its service share one process. */
object Extras {
    val party = MutableStateFlow<Party?>(null)

    val loop = MutableStateFlow<Loop?>(null)

    /** How many times the song has finished since it started. */
    val played = MutableStateFlow(0)

    /** When the sleep timer ends, on [SystemClock.elapsedRealtime]'s clock. */
    val sleepAt = MutableStateFlow<Long?>(null)
    /** The minutes that were chosen for it. */
    var sleepFor = 0

    /** Id of the chosen speaker; null lets the phone decide. Speakers come and go, so it isn't saved. */
    val speaker = MutableStateFlow<Int?>(null)

    /** The song has no stereo, so its singer can't be taken out. */
    val mono = MutableStateFlow(false)

    /** Whether songs are watched. Those that only have a cover then play from their music video. */
    val video = MutableStateFlow(false)

    /** Null while it is looked for. */
    val picture = MutableStateFlow<Picture?>(null)

    val levels: StateFlow<FloatArray> get() = _levels
    internal val _levels = MutableStateFlow(FloatArray(Levels.BARS))

    internal var service: PlaybackService? = null

    /** Milliseconds into what is playing, from the player itself: exact to the sound that is heard. */
    fun position(): Long? = service?.position()

    fun startParty(songs: List<Song>, from: String) = service?.startParty(songs, from)
    fun stopParty() = service?.stopParty()

    /** For when other songs are about to replace the party's. */
    fun dropParty() {
        party.value = null
        service?.forgetHooks()
    }
}

/** Owns the player, so music carries on when the app is minimized or the phone is locked. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var fader: Crossfader
    private lateinit var store: Store
    private lateinit var settings: Settings
    private lateinit var cache: SongCache
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lyrics = LyricsClient(YouTube.client)
    private val shapers = mutableListOf<FxProcessor>()
    private var drops: DropSounds? = null
    @Volatile
    private var voices: VoiceFinding? = null
    private var ticking: Job? = null
    private var hooks: Job? = null
    private var similar: Job? = null
    private var failures = 0
    private var tempo: Job? = null
    private var clips: Job? = null
    /** Some songs in the queue play from their music video. */
    private var clipped = false
    private var savedQueue: List<Song>? = null

    override fun onCreate() {
        super.onCreate()
        Problems.watch(this)
        store = Store.get(this)
        settings = Settings.get(this)
        cache = SongCache.get(this)
        player = newPlayer(main = true)
        fader = Crossfader(
            player, { newPlayer(main = false) },
            seconds = { if (staysOnSong()) 0.0 else if (Extras.party.value != null) PARTY_BLEND else settings.crossfade.toDouble() },
            master = ::sleepVolume,
            onBlend = { if (Extras.party.value != null && settings.dropSounds) boomSoon() },
            onPrepare = { shapers.last().fx = shapers.first().fx },
        )
        player.repeatMode = Player.REPEAT_MODE_ALL
        val saved = store.queue()
        if (saved.isNotEmpty()) {
            player.setMediaItems(saved.map { playable(it.toMediaItem()) }, store.index().coerceIn(saved.indices), store.position())
        }
        settings.nowPlaying(player.currentMediaItem?.toSong()?.id)
        applySettings(slowly = false)
        settings.onChange = { applySettings(slowly = true) }
        player.addListener(Events())
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, WubzActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(AddSongs)
            .build()
        Extras.service = this
        scope.launch { Extras.video.collect { findClips() } }
        scope.launch { Extras.speaker.collect { id -> onBoth { it.setPreferredAudioDevice(speaker(id)) } } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        Extras.service = null
        Extras.party.value = null
        Extras.sleepAt.value = null
        Extras.loop.value = null
        Extras.picture.value = null
        settings.onChange = null
        savePlace()
        scope.cancel()
        session?.release()
        session = null
        fader.release()
        player.release()
        drops?.release()
        voices?.release()
        super.onDestroy()
    }

    private fun newPlayer(main: Boolean): ExoPlayer {
        val shaper = FxProcessor({ Extras._levels.subscriptionCount.value > 0 }, { if (main) Extras.mono.value = it }, { voices?.map(it) }, if (main) { l -> Extras._levels.value = l } else null)
        shapers += shaper
        shaper.fx = settings.fx
        return ExoPlayer.Builder(this, FxRenderers(this, shaper))
            .setMediaSourceFactory(DefaultMediaSourceFactory(cache.factory).setLoadErrorHandlingPolicy(Retries))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    // Load most of a song ahead, so a weak signal doesn't interrupt it.
                    .setBufferDurationsMs(60_000, 300_000, 1_000, 2_500)
                    .build(),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                main, // the main player pauses for calls and other apps, and the other follows it
            )
            .setWakeMode(C.WAKE_MODE_NETWORK) // keep CPU and Wi-Fi awake while locked
            .build()
            .also { it.setPreferredAudioDevice(speaker(Extras.speaker.value)) }
    }

    private fun onBoth(change: (ExoPlayer) -> Unit) {
        change(player)
        fader.follow(change)
    }

    /**
     * Not [both]: a song that is fading out keeps its own sound. [slowly]: a new speed waits until the slider
     * rests, because the player starts its sound anew for each one.
     */
    private fun applySettings(both: Boolean = true, slowly: Boolean) {
        (if (both) shapers else shapers.take(1)).forEach { it.fx = settings.fx }
        tempo?.cancel()
        val sound = PlaybackParameters(settings.speed, settings.pitch)
        val change = { it: ExoPlayer ->
            if (it.playbackParameters != sound) it.playbackParameters = sound
            if (it.skipSilenceEnabled != settings.skipSilence) it.skipSilenceEnabled = settings.skipSilence
        }
        if (slowly && player.playbackParameters != sound) tempo = scope.launch {
            delay(180)
            if (both) onBoth(change) else change(player)
        } else if (both) onBoth(change) else change(player)
        player.setHandleAudioBecomingNoisy(settings.pauseOnUnplug)
    }

    private fun speaker(id: Int?): AudioDeviceInfo? = id?.let {
        getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).find { d -> d.id == id }
    }

    // ---------- while playing ----------

    private fun savePlace() {
        // A party plays parts of songs, so its place means nothing later.
        if (Extras.party.value == null) store.savePlace(player.currentMediaItemIndex, player.currentPosition)
    }

    internal fun position() = player.currentPosition

    private suspend fun tick() {
        var saved = 0L
        while (true) {
            val now = SystemClock.elapsedRealtime()
            fader.tick(now)
            playAgain()
            findVoices()
            if (Extras.sleepAt.value?.let { now >= it } == true) {
                Extras.sleepAt.value = null
                player.pause()
            }
            if (now - saved >= 10_000) {
                saved = now
                savePlace()
            }
            // Blends and loops need a close watch. Otherwise the phone may rest longer.
            delay(if (fader.busy || staysOnSong()) 50 else 250)
        }
    }

    /** While the voice is being removed, says which songs it has to be found in: this one, and soon the next. */
    private fun findVoices() {
        if (settings.fx.voice == 0f) {
            voices?.want(emptyList())
            return
        }
        val item = player.currentMediaItem ?: return
        val spots = mutableListOf(Spot(item.ids, item.startsAt + player.currentPosition / 1000.0))
        val next = player.nextMediaItemIndex
        val left = player.duration - player.currentPosition
        if (next != C.INDEX_UNSET && player.duration != C.TIME_UNSET && left < 30_000) player.getMediaItemAt(next).let { spots += Spot(it.ids, it.startsAt) }
        (voices ?: VoiceFinding.create(this, cache).also { voices = it }).want(spots)
    }

    /** More of this song is to come, so nothing may blend into the next one. */
    private fun staysOnSong() = Extras.party.value == null && (Extras.loop.value?.end != null || Extras.played.value + 1 < settings.sound.times)

    /** Goes back for a looped part, or for another round of the song. */
    private fun playAgain() {
        if (!staysOnSong()) return
        val loop = Extras.loop.value
        val length = player.duration.takeIf { it != C.TIME_UNSET } ?: return
        val to = jumpBack(player.currentPosition, length, loop) ?: return
        if (loop?.end == null) Extras.played.value++
        player.seekTo(to)
    }

    /** The last half minute before the sleep timer ends gets quieter. */
    private fun sleepVolume(): Float {
        val at = Extras.sleepAt.value ?: return 1f
        return ((at - SystemClock.elapsedRealtime()) / 30_000f).coerceIn(0f, 1f)
    }

    private inner class Events : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) && Extras.party.value == null) {
                // This also comes when only a song's length became known.
                val queue = List(p.mediaItemCount) { p.getMediaItemAt(it).toSong() }.filterNotNull()
                if (queue != savedQueue) {
                    savedQueue = queue
                    store.saveQueue(queue)
                }
            }
            if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)) fader.setPlaying(p.playWhenReady)
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                if (p.isPlaying) {
                    failures = 0
                    if (ticking?.isActive != true) ticking = scope.launch { tick() }
                    if (settings.history) p.currentMediaItem?.toSong()?.let(store::addRecent)
                } else if (!p.playWhenReady) {
                    ticking?.cancel()
                    savePlace()
                }
            }
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                Extras.loop.value = null
                Extras.played.value = 0
                settings.nowPlaying(p.currentMediaItem?.toSong()?.id)
                applySettings(both = false, slowly = false)
                Extras.party.value?.let { Extras.party.value = it.copy(count = it.count + 1) }
                findHooksAhead()
                findClips()
                addSimilarAtTheEnd()
            }
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            // Picking a song or seeking ends a blend; the blend's own move to the next song doesn't.
            if (reason == Player.DISCONTINUITY_REASON_SEEK && fader.blendMoved().not()) fader.cancel()
        }

        /** A song that can't be played is skipped; being offline is not the song's fault. */
        override fun onPlayerError(error: PlaybackException) {
            fader.cancel()
            if (error.isOffline() || !player.playWhenReady || !player.hasNextMediaItem() || ++failures > 3) return
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    /** When the last song of the queue starts, line up more like it. */
    private fun addSimilarAtTheEnd() {
        if (!settings.keepGoing || Extras.party.value != null || player.repeatMode == Player.REPEAT_MODE_ONE) return
        if (player.currentMediaItemIndex < player.mediaItemCount - 1) return
        val song = player.currentMediaItem?.toSong() ?: return
        similar?.cancel()
        similar = scope.launch {
            val more = runCatching { runInterruptible(Dispatchers.IO) { YouTube.similar(song) } }.getOrNull() ?: return@launch
            if (player.currentMediaItem?.toSong()?.id != song.id) return@launch
            val have = List(player.mediaItemCount) { player.getMediaItemAt(it).toSong()?.let(::songKey) }.toSet()
            player.addMediaItems(more.filter { songKey(it) !in have }.take(20).map { playable(it.toMediaItem()) })
        }
    }

    // ---------- videos ----------

    /** Gets the video of this song and then of the next. When nobody watches, songs go back to their usual sound. */
    private fun findClips() {
        clips?.cancel()
        if (!Extras.video.value) {
            Extras.picture.value = null
            // The song that is on carries on.
            if (clipped) for (i in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(i)
                if (i != player.currentMediaItemIndex && item.hasClip) player.replaceMediaItem(i, playable(item))
            }
            clipped = player.currentMediaItem?.hasClip == true
            return
        }
        val now = player.currentMediaItem ?: return
        val song = now.toSong() ?: return
        if (Extras.picture.value?.song != song.id) Extras.picture.value = null
        clips = scope.launch {
            // Skipping through songs needs no video of each.
            delay(250)
            useClip(player.currentMediaItemIndex)
            // The sound says which upload it found.
            withTimeoutOrNull(15_000) { while (player.playbackState != Player.STATE_READY) delay(100) }
            val ids = player.currentMediaItem?.ids ?: return@launch
            val picture = Picture(song.id, cache.upload(ids) ?: ids.substringBefore(','))
            Extras.picture.value = picture
            val next = player.nextMediaItemIndex
            if (next == C.INDEX_UNSET || next == player.currentMediaItemIndex) return@launch
            delay(2_000)
            useClip(next)
            if (next < player.mediaItemCount) Extras.picture.value = picture.copy(next = player.getMediaItemAt(next).ids.substringBefore(','))
        }
    }

    /** Lets a song whose upload is only a cover play from its music video. */
    private suspend fun useClip(index: Int) {
        val item = player.getMediaItemAt(index)
        val song = item.toSong() ?: return
        // A party plays parts that were picked for the usual upload.
        if (item.hasClip || Extras.party.value != null) return
        val clip = runCatching { runInterruptible(Dispatchers.IO) { YouTube.clips.find(song) } }.getOrNull() ?: return
        val better = playable(item, clip.id)
        // All that takes long is done while the song still plays.
        if (index == player.currentMediaItemIndex) runCatching { runInterruptible(Dispatchers.IO) { cache.warm(better.ids) } }.onFailure { return }
        currentCoroutineContext().ensureActive()
        if (index >= player.mediaItemCount || player.getMediaItemAt(index).mediaId != item.mediaId || Extras.party.value != null) return
        clipped = true
        if (index != player.currentMediaItemIndex) return player.replaceMediaItem(index, better)
        fader.cancel()
        player.swapPlaying(better, clip.seconds)
    }

    // ---------- Remix ----------

    fun startParty(songs: List<Song>, from: String) {
        if (songs.isEmpty()) return
        fader.cancel()
        val length = settings.remixSeconds.toInt()
        val order = songs.shuffled()
        hooks?.cancel()
        hooks = scope.launch {
            val first = hook(order[0], length)
            Extras.party.value = Party(from, 0)
            // Every song gets a guessed part now, and its real chorus once its lyrics are read.
            player.setMediaItems(order.mapIndexed { i, s -> playable(s.toMediaItem(if (i == 0) first else guessHook(s, length))) })
            player.repeatMode = Player.REPEAT_MODE_ALL
            player.prepare()
            player.play()
            findHooksAhead()
        }
    }

    fun stopParty() {
        if (Extras.party.value == null) return
        hooks?.cancel()
        fader.cancel()
        val index = player.currentMediaItemIndex
        val at = player.currentPosition + (player.currentMediaItem?.clippingConfiguration?.startPositionMs ?: 0)
        val songs = List(player.mediaItemCount) { player.getMediaItemAt(it).toSong() }.filterNotNull()
        Extras.party.value = null
        // The song that is on carries on, whole.
        player.setMediaItems(songs.map { playable(it.toMediaItem()) }, index, at)
    }

    fun forgetHooks() {
        hooks?.cancel()
    }

    private suspend fun hook(song: Song, length: Int): Hook {
        val words = withTimeoutOrNull(3_000) {
            runCatching { runInterruptible(Dispatchers.IO) { lyrics.get(song) } }.getOrNull()
        }
        return findHook(song, words, length)
    }

    private fun findHooksAhead() {
        if (Extras.party.value == null) return
        hooks?.cancel()
        hooks = scope.launch {
            for (step in 1..2) {
                val index = player.currentMediaItemIndex + step
                if (index >= player.mediaItemCount) return@launch
                val item = player.getMediaItemAt(index)
                val song = item.toSong() ?: continue
                val better = playable(song.toMediaItem(hook(song, settings.remixSeconds.toInt())))
                // The next song may already be loaded from this part: only replace it if the part changed.
                if (index != player.currentMediaItemIndex && index < player.mediaItemCount &&
                    player.getMediaItemAt(index).mediaId == item.mediaId &&
                    better.clippingConfiguration != item.clippingConfiguration
                ) {
                    player.replaceMediaItem(index, better)
                }
            }
        }
    }

    private fun boomSoon() {
        scope.launch {
            // Making them takes a moment, and some phones have no room for one more sound.
            val sounds = drops ?: withContext(Dispatchers.Default) { runCatching { DropSounds() }.getOrNull() }?.also { drops = it } ?: return@launch
            sounds.rise()
            delay(1_750)
            if (player.isPlaying) sounds.boom()
        }
    }

    /** Screens send songs; the playable address is added here. */
    private object AddSongs : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            // Headphones, cars and the lock screen may play and pause. What plays is only up to WUBZ itself.
            if (controller.uid != Process.myUid()) {
                Futures.immediateFailedFuture(UnsupportedOperationException())
            } else {
                Futures.immediateFuture(mediaItems.map(::playable).toMutableList())
            }
    }

    /** Keeps trying through a switch from Wi-Fi to mobile data, but not when a song is simply gone. */
    private object Retries : DefaultLoadErrorHandlingPolicy(6) {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
            if (generateSequence<Throwable>(info.exception) { it.cause }.any { it is SongUnavailableException }) {
                C.TIME_UNSET
            } else {
                super.getRetryDelayMsFor(info)
            }
    }

    private companion object {
        const val PARTY_BLEND = 2.5

        /** With a [clip] the song plays from that upload, and from its own if that fails. */
        fun playable(item: MediaItem, clip: String? = null): MediaItem =
            item.buildUpon().setUri("wubz://song/${listOfNotNull(clip, item.mediaId).joinToString(",")}").build()
    }
}
