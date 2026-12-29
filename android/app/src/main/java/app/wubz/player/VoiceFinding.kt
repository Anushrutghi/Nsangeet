package app.wubz.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.inspector.MediaExtractorCompat
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reads the sound of a song ahead of the player, from any place, at the [VoiceMap.RATE] that the network knows.
 * It uses the player's own way to take songs apart, so both agree on what is heard when. Blocks.
 */
@OptIn(UnstableApi::class)
internal class SongReader(source: DataSource.Factory, uri: Uri) {
    private val extractor = MediaExtractorCompat(DefaultExtractorsFactory(), source)
    private var codec: MediaCodec? = null
    private var rate = 0
    private var channels = 0

    // Sound that was read, as the song has it. The first of it is sound number [start] of the song.
    private val kept = Array(2) { FloatArray(0) }
    private var start = 0L
    private var size = 0
    private var placed = false
    private var fed = false
    private var ended = false

    private val info = MediaCodec.BufferInfo()
    private var raw = ShortArray(0)
    private var pcm = ShortArray(0)
    private var sample: ByteBuffer = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.nativeOrder())

    init {
        try {
            extractor.setDataSource(uri, 0)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IOException("No sound in this song")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            if (mime != "audio/raw") codec = MediaCodec.createDecoderByType(mime).also {
                it.configure(format, null, null, 0)
                it.start()
            }
        } catch (e: Throwable) {
            release()
            throw e
        }
    }

    /** Gives [n] sounds from number [from] for both ears, with silence before and after the song. Null when all of it is after the end. */
    fun read(from: Long, n: Int): Array<FloatArray>? {
        val ratio = rate.toDouble() / VoiceMap.RATE
        val a = (from * ratio).toLong() - REACH * 2
        val b = ((from + n) * ratio).toLong() + REACH * 2
        if (!placed || maxOf(a, 0) < start || a > start + size + rate) seek(maxOf(a, 0))
        drop(a)
        while (!ended && start + size < b) more()
        if (ended && start + size <= (from * ratio).toLong()) return null
        return Array(2) { ch -> convert(kept[ch], from, n, ratio) }
    }

    private fun seek(to: Long) {
        // Decoders need a moment before what they give is right.
        extractor.seekTo(maxOf(0, to * 1_000_000 / rate - 200_000), MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        codec?.flush()
        start = to // until the first sound tells exactly
        size = 0
        placed = false
        fed = false
        ended = false
    }

    private fun drop(before: Long) {
        val n = (before - start).coerceIn(0, size.toLong()).toInt()
        if (n == 0) return
        for (k in kept) k.copyInto(k, 0, n, size)
        start += n
        size -= n
    }

    private fun more() {
        val c = codec
        if (c == null) {
            val n = take(sample)
            if (n < 0) ended = true else {
                sample.position(0).limit(n)
                add(sample, extractor.sampleTime)
                extractor.advance()
            }
            return
        }
        if (!fed) {
            val i = c.dequeueInputBuffer(0)
            if (i >= 0) {
                val n = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                if (n < 0) {
                    c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    fed = true
                } else {
                    c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }
        val o = c.dequeueOutputBuffer(info, 5_000)
        if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            rate = c.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else if (o >= 0) {
            if (info.size > 0) add(c.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }, info.presentationTimeUs)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) ended = true
            c.releaseOutputBuffer(o, false)
        }
        if (Thread.interrupted()) throw InterruptedException()
    }

    private fun take(into: ByteBuffer): Int {
        val need = extractor.sampleSize
        if (need > into.capacity()) sample = ByteBuffer.allocateDirect(need.toInt()).order(ByteOrder.nativeOrder())
        sample.clear()
        return extractor.readSampleData(sample, 0)
    }

    private fun add(sound: ByteBuffer, timeUs: Long) {
        val frames = sound.remaining() / 2 / channels
        if (raw.size < frames * channels) raw = ShortArray(frames * channels)
        if (pcm.size < frames * 2) pcm = ShortArray(frames * 2)
        sound.order(ByteOrder.nativeOrder()).asShortBuffer().get(raw, 0, frames * channels)
        toStereo(raw, channels, frames, pcm)
        if (!placed) {
            placed = true
            start = Math.round(timeUs / 1e6 * rate)
        }
        for (ch in 0..1) {
            if (kept[ch].size < size + frames) kept[ch] = kept[ch].copyOf(maxOf(size + frames, kept[ch].size * 2))
            for (i in 0 until frames) kept[ch][size + i] = pcm[i * 2 + ch] / 32768f
        }
        size += frames
    }

    private fun convert(x: FloatArray, from: Long, n: Int, ratio: Double): FloatArray {
        val out = FloatArray(n)
        if (rate == VoiceMap.RATE) {
            for (i in 0 until n) {
                val at = from + i - start
                if (at in 0 until size) out[i] = x[at.toInt()]
            }
            return out
        }
        val curve = curve(minOf(1.0, 1 / ratio) * 0.96)
        for (i in 0 until n) {
            val at = (from + i) * ratio - start
            val whole = Math.floor(at).toLong()
            val line = ((at - whole) * PHASES).toInt() * REACH * 2
            var sum = 0f
            for (k in 0 until REACH * 2) {
                val j = whole + k - REACH + 1
                if (j in 0 until size) sum += x[j.toInt()] * curve[line + k]
            }
            out[i] = sum
        }
        return out
    }

    /** What each sound counts for one that lies between two of them, without letting pitches through that don't fit. */
    private var curve: FloatArray? = null
    private fun curve(cut: Double) = curve ?: FloatArray(PHASES * REACH * 2) {
        val far = it % (REACH * 2) - REACH + 1 - (it / (REACH * 2) + 0.5) / PHASES
        val wave = if (abs(far) < 1e-9) cut else sin(PI * far * cut) / (PI * far)
        (wave * (0.5 + 0.5 * cos(PI * (far / REACH).coerceIn(-1.0, 1.0)))).toFloat()
    }.also { curve = it }

    fun release() {
        runCatching { codec?.release() }
        codec = null
        extractor.release()
    }

    private companion object {
        const val REACH = 16
        const val PHASES = 512
    }
}

/** A song whose voice should be found, by the last part of its address, and the second from which it is needed. */
data class Spot(val song: String, val seconds: Double)

/**
 * Keeps the [VoiceMap]s of the songs that play a little ahead of the player, while the voice is being removed. What it
 * needs for that is fetched once, about as much as three songs. If any of it fails, the songs play on, with the
 * [VoiceRemover]'s guess instead.
 */
@OptIn(UnstableApi::class)
class VoiceFinding(
    private val source: DataSource.Factory,
    private val load: () -> ByteArray,
    /** How long to wait after the data for the network couldn't be fetched, in milliseconds. */
    private val retry: Long = 30_000,
) {
    private val maps = object : LinkedHashMap<String, VoiceMap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VoiceMap>) = size > 3
    }
    private val lock = Object()
    private var wanted = emptyList<Spot>()
    private var thread: Thread? = null
    private val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)

    /** What each song has after its last sound: nothing to find there. */
    private val ends = HashMap<String, Int>()
    private val failed = HashMap<String, Int>()
    private var tooSlow = false

    fun map(song: String): VoiceMap? = synchronized(maps) { maps[song] }

    /** The songs to work on, the most urgent first. None: it lets go of everything it holds in memory but the maps. */
    fun want(spots: List<Spot>) {
        synchronized(lock) {
            if (spots == wanted || tooSlow) return
            wanted = spots
            if (spots.isNotEmpty() && thread == null) thread = Thread(::work, "voices").apply { isDaemon = true; start() }
            lock.notifyAll()
        }
    }

    fun release() = synchronized(lock) {
        wanted = emptyList()
        thread?.interrupt()
        lock.notifyAll()
    }

    /** The next piece to make. */
    private fun next(lead: Double): Pair<String, Int>? {
        for ((i, spot) in wanted.withIndex()) {
            if ((failed[spot.song] ?: 0) >= 3) continue
            val map = map(spot.song) ?: VoiceMap()
            // One that would come too late isn't started.
            val first = ((spot.seconds + if (i == 0) lead else 0.0) / PIECE).toInt()
            val last = minOf(((spot.seconds + if (i == 0) AHEAD else AHEAD_NEXT) / PIECE).toInt(), (ends[spot.song] ?: Int.MAX_VALUE) - 1)
            return spot.song to ((first..last).firstOrNull { !map.has(it) } ?: continue)
        }
        return null
    }

    private fun work() {
        runCatching { Process.setThreadPriority(PRIORITY) }
        val crew = Crew(threads) { runCatching { Process.setThreadPriority(PRIORITY) } }
        var finder: VoiceFinder? = null
        var reader: Pair<String, SongReader>? = null
        var cost = 0.0
        var slow = 0
        try {
            while (true) {
                val (song, piece) = synchronized(lock) {
                    var n = next(cost)
                    while (n == null) {
                        if (wanted.isEmpty()) {
                            thread = null
                            return
                        }
                        lock.wait()
                        n = next(cost)
                    }
                    n
                }
                try {
                    val f = finder ?: VoiceFinder(VoiceNet(load(), crew)).also { finder = it }
                    if (reader?.first != song) {
                        reader?.second?.release()
                        reader = null
                        reader = song to SongReader(source, Uri.parse("wubz://song/$song"))
                    }
                    val sound = reader!!.second.read(piece.toLong() * VoiceMap.PIECE * VoiceMap.STEP - VoiceFinder.BEFORE, VoiceFinder.SOUNDS)
                    if (sound == null) {
                        synchronized(lock) { ends[song] = piece }
                        continue
                    }
                    val from = System.nanoTime()
                    val part = f.piece(sound[0], sound[1])
                    synchronized(maps) { maps.getOrPut(song) { VoiceMap() } }.put(piece, part)
                    synchronized(lock) { failed.remove(song) }
                    cost = (System.nanoTime() - from) / 1e9
                    // The first ones run before the phone has made the code fast.
                    slow = if (cost > PIECE * 0.8) slow + 1 else 0
                    if (slow >= 5) {
                        Log.w(TAG, "This phone is too slow: $cost s for $PIECE s")
                        synchronized(lock) { tooSlow = true; wanted = emptyList(); thread = null }
                        return
                    }
                } catch (e: InterruptedException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "No voice for $song", e)
                    reader?.second?.release()
                    reader = null
                    if (finder == null) pause(retry)
                    else {
                        synchronized(lock) { failed.merge(song, 1, Int::plus) }
                        pause(2_000)
                    }
                }
            }
        } catch (e: InterruptedException) {
            synchronized(lock) { thread = null }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "No room to find voices", e)
            synchronized(lock) { tooSlow = true; wanted = emptyList(); thread = null }
        } finally {
            reader?.second?.release()
            crew.release()
        }
    }

    /** Waits, but not once nothing is wanted any more. */
    private fun pause(ms: Long) = synchronized(lock) {
        val end = System.nanoTime() + ms * 1_000_000
        while (wanted.isNotEmpty()) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            lock.wait(left)
        }
    }

    companion object {
        private const val TAG = "WUBZ"
        /** Behind the screen and the player, but not so far that the phone puts it on its slowest cores. */
        private const val PRIORITY = 4
        /** Seconds in a piece, and how far ahead of the player to be in this song and in the next. */
        private const val PIECE = VoiceMap.PIECE / VoiceMap.MOMENTS
        private const val AHEAD = 45.0
        private const val AHEAD_NEXT = 12.0

        /** Made by `scripts/build-voice.py`. A new one needs a new name, because older versions of WUBZ ask for theirs. */
        const val FILE = "voice-1.bin"
        const val FINGERPRINT = "d1f90c2efe76e0d0a7daa292cbe48373440aed9c45f800ba9d42006e9427d831"

        fun create(context: Context, cache: SongCache): VoiceFinding {
            val file = File(context.filesDir, FILE)
            return VoiceFinding(cache.behindPlayer, {
                downloadExact(YouTube.client, "${BuildConfig.UPDATES}/$FILE", FINGERPRINT, file) {}
                file.readBytes()
            })
        }
    }
}
