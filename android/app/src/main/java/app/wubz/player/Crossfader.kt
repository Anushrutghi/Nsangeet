package app.wubz.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Blends the end of one song into the start of the next. The main player keeps
 * the queue and the lock-screen controls; a second player takes over the last
 * seconds of the old song while the main one moves on.
 */
@OptIn(UnstableApi::class)
class Crossfader(
    private val main: ExoPlayer,
    private val newTail: () -> ExoPlayer,
    /** Length of the blend; 0 turns it off. */
    private val seconds: () -> Double,
    /** Quieter for the sleep timer: 0 to 1. */
    private val master: () -> Float,
    private val onBlend: () -> Unit,
    /** The second player is about to take over this song, so it needs the same sound. */
    private val onPrepare: () -> Unit = {},
) {
    private enum class Step { Idle, Ready, Handover, Blending }

    private var tail: ExoPlayer? = null
    private var step = Step.Idle
    private var item: MediaItem? = null
    private var from = 0L
    private var blendMs = 0L
    private var began = 0L
    private var waiting = 0L
    private var heard = false

    /** About to blend, or blending: call [tick] often. */
    val busy get() = step != Step.Idle

    private var moving = false

    /** True once after this moved the main player to the next song itself. */
    fun blendMoved() = moving.also { moving = false }

    /** Call a few times a second while playing, and about 20 times while [busy]. */
    fun tick(now: Long) {
        when (step) {
            Step.Idle -> prepareIfNear()
            Step.Ready -> {
                val t = tail
                if (seconds() <= 0 || t == null || main.currentMediaItem != item || main.currentPosition < from - PREPARE_MS) return cancel()
                if (main.currentPosition >= from) {
                    if (t.playbackState != Player.STATE_READY) return cancel() // too slow: let the song end on its own
                    t.seekTo(main.currentPosition + 60)
                    t.volume = 0f
                    t.play()
                    began = now
                    step = Step.Handover
                }
            }
            Step.Handover -> {
                val t = tail ?: return cancel()
                if (t.isPlaying) {
                    t.volume = master()
                    main.volume = 0f
                    moving = true
                    main.seekToNextMediaItem()
                    onBlend()
                    began = now
                    waiting = now
                    heard = false
                    step = Step.Blending
                } else if (now - began > 1500) {
                    cancel()
                }
            }
            Step.Blending -> {
                // Wait for the new song to make sound before the old one starts to fade.
                if (!main.isPlaying && !heard && now - waiting < 2000) began = now else heard = true
                val k = ((now - began).toDouble() / blendMs).coerceIn(0.0, 1.0)
                main.volume = sin(k * PI / 2).toFloat() * master()
                tail?.volume = cos(k * PI / 2).toFloat() * master()
                if (k >= 1) cancel()
            }
        }
        if (step == Step.Idle || step == Step.Ready) main.volume = master()
    }

    private fun prepareIfNear() {
        val length = seconds()
        val duration = main.duration
        if (length <= 0 || duration == C.TIME_UNSET || !main.hasNextMediaItem() || main.repeatMode == Player.REPEAT_MODE_ONE) return
        val speed = main.playbackParameters.speed
        val start = duration - (length * 1000 * speed).toLong()
        // Never blend more than a third of a song.
        if (start < duration * 2 / 3 || main.currentPosition < start - PREPARE_MS || main.currentPosition > start) return
        item = main.currentMediaItem
        from = start
        blendMs = (length * 1000).toLong()
        val t = tail ?: newTail().also { tail = it }
        onPrepare()
        t.playbackParameters = main.playbackParameters
        t.setMediaItem(item!!, start)
        t.playWhenReady = false
        t.prepare()
        step = Step.Ready
    }

    fun setPlaying(playing: Boolean) {
        if (step == Step.Blending) tail?.playWhenReady = playing
    }

    fun follow(change: (ExoPlayer) -> Unit) {
        tail?.let(change)
    }

    /** Stops blending at once, such as when another song is picked. */
    fun cancel() {
        step = Step.Idle
        item = null
        tail?.stop()
        tail?.clearMediaItems()
        main.volume = master()
    }

    fun release() {
        tail?.release()
        tail = null
        step = Step.Idle
    }

    private companion object {
        const val PREPARE_MS = 9_000L
    }
}
