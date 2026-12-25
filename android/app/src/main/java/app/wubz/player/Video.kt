package app.wubz.player

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val pictures by lazy { SongSource(YouTube.client) { id, quality -> YouTube.videoUrl(id, quality) } }

/** Finds a video's address before it is needed, which is the slow part of starting it. */
private fun lookUp(id: String, quality: Quality) { runCatching { pictures.open(id, 0, quality).close() } }

/**
 * Keeps the picture with the sound. The sound is never touched: the picture runs a little faster or slower,
 * too little to see, waits when it is early, and jumps only when it is far off.
 */
class Follower {
    sealed interface Step {
        /** Play at the song's speed times [by]. */
        data class Go(val by: Float) : Step
        data object Wait : Step
        /** Go to the sound's place and [ahead] milliseconds further, because getting there takes time. */
        data class Jump(val ahead: Long) : Step
    }

    private var ahead = 300.0
    private var landing = false
    private var jumped = -10_000L
    private var fixing = false
    private val lately = ArrayDeque<Double>()
    private var by = 1f
    private var last = 0L

    /** [off]: how far the picture is ahead of the sound, in milliseconds; below 0 it is late. [now] is any clock in milliseconds. */
    fun step(off: Long, now: Long): Step {
        // Many phones tell the place of the sound in steps of up to a quarter of a second. Over the last second that evens out,
        // when what was corrected since each reading is counted in.
        val moved = (by - 1.0) * (now - last)
        last = now
        for (i in lately.indices) lately[i] += moved
        if (lately.isNotEmpty() && abs(off - lately.average()) > 400) lately.clear()
        lately += off.toDouble()
        if (lately.size > 12) lately.removeFirst()
        val usual = lately.average()
        if (landing) {
            landing = false
            // What was missing this time is added to the next jump.
            ahead = (ahead - off * 0.7).coerceIn(0.0, 8000.0)
        }
        // On a slow connection, jumping again and again would show nothing at all.
        if ((off < -900 || off > 2500) && now - jumped > 3000) {
            jumped = now
            landing = true
            lately.clear()
            by = 1f
            return Step.Jump(ahead.toLong())
        }
        if (off > 150 && usual > 150) {
            lately.clear()
            by = 1f
            return Step.Wait
        }
        if (abs(usual) > 25) fixing = true else if (abs(usual) < 8) fixing = false
        // In steps of two hundredths: every change of speed is a little work for the player.
        by = if (fixing) 1 - ((usual / 1000).coerceIn(-0.25, 0.25) * 50).roundToInt() / 50f else 1f
        return Step.Go(by)
    }

    /** Another video. How far ahead to begin, as it takes longer to load than a place in one that is there. */
    fun start(now: Long): Long {
        jumped = now
        landing = false
        fixing = false
        lately.clear()
        by = 1f
        return FIRST
    }

    private companion object {
        const val FIRST = 1200L
    }
}

/**
 * The videos of the songs, without sound: that stays with [PlaybackService], so it carries on when the screen goes off.
 * Lives as long as videos are on, so going to full screen and back loads nothing again.
 */
@OptIn(UnstableApi::class)
class VideoState(context: Context) {
    private val cache = SongCache.get(context)
    internal val quality get() = cache.videoQuality

    /** Width by height. */
    var shape by mutableFloatStateOf(16f / 9f)
        private set

    /** The song whose video is on the screen. */
    var ready by mutableStateOf<String?>(null)
        internal set

    /** The song whose video can't be shown. */
    var failed by mutableStateOf<String?>(null)
        internal set

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { SongDataSource(pictures, quality) }))
        .build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(size: VideoSize) { if (size.height > 0) shape = size.width * size.pixelWidthHeightRatio / size.height }
                override fun onRenderedFirstFrame() { ready = currentMediaItem?.mediaId }
                override fun onPlayerError(error: PlaybackException) { ready = null; failed = currentMediaItem?.mediaId }
            })
        }
}

/** The videos while they are on, following the song. [shown]: false while something else is in their place. */
@Composable
fun rememberVideo(model: AppModel, song: Song, shown: Boolean): VideoState {
    val context = LocalContext.current
    val state = remember { VideoState(context) }
    var front by remember { mutableStateOf(true) }
    val seen by rememberUpdatedState(shown && front)
    val picture by Extras.picture.collectAsStateWithLifecycle()
    DisposableEffect(state) {
        Extras.video.value = true
        onDispose {
            Extras.video.value = false
            state.player.release()
        }
    }
    // Nobody looks while WUBZ is in the background, so only the sound goes on.
    LifecycleStartEffect(state) {
        front = true
        onStopOrDispose { front = false; state.player.pause() }
    }
    val video = picture?.takeIf { it.song == song.id }?.video
    LaunchedEffect(state, song.id, video) {
        state.ready = null
        state.failed = null
        state.player.stop()
        if (video == null) return@LaunchedEffect
        val follower = Follower()
        fun place() = ((model.partStart() + model.position()) * 1000).toLong()
        fun clock() = System.nanoTime() / 1_000_000
        val item = MediaItem.Builder().setMediaId(song.id).setUri(Uri.parse("wubz://song/$video")).build()
        state.player.setMediaItem(item, place() + follower.start(clock()))
        state.player.prepare()
        while (true) {
            follow(state.player, follower, model, ::place, ::clock, seen)
            delay(100)
        }
    }
    LaunchedEffect(picture?.next) { picture?.next?.let { withContext(Dispatchers.IO) { lookUp(it, state.quality) } } }
    return state
}

private fun follow(player: ExoPlayer, follower: Follower, model: AppModel, place: () -> Long, clock: () -> Long, seen: Boolean) {
    val runs = seen && model.playing && !model.loading
    if (player.playbackState == Player.STATE_ENDED && place() < player.duration - 1000) player.seekTo(place())
    if (player.playbackState != Player.STATE_READY) {
        player.playWhenReady = runs
        return
    }
    val off = player.currentPosition - place()
    if (!runs) {
        player.playWhenReady = false
        // Paused, the picture still goes where the song was moved to.
        if (seen && !model.loading && abs(off) > 250) player.seekTo(place())
        return
    }
    when (val step = follower.step(off, clock())) {
        is Follower.Step.Jump -> player.seekTo(place() + (step.ahead * model.settings.speed).toLong())
        Follower.Step.Wait -> player.playWhenReady = false
        is Follower.Step.Go -> {
            val speed = model.settings.speed * step.by
            if (abs(player.playbackParameters.speed - speed) > 0.005f) player.playbackParameters = PlaybackParameters(speed)
            player.playWhenReady = true
        }
    }
}

/** Where the video is drawn. Only one at a time: the newest gets it. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(state: VideoState, modifier: Modifier) {
    AndroidView({ TextureView(it).also(state.player::setVideoTextureView) }, modifier, onRelease = state.player::clearVideoTextureView)
}
