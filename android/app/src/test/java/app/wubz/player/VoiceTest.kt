package app.wubz.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** Finding the voice in a song, and taking it out at the right time. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceTest {
    private val rate = 48000
    private val file = File("../../public/${VoiceFinding.FILE}")

    /** The strength of one pitch in [pcm] between two seconds. */
    private fun level(pcm: ShortArray, hz: Double, from: Double, to: Double): Double {
        var a = 0.0
        var b = 0.0
        val first = (from * rate).toInt()
        val last = (to * rate).toInt()
        for (i in first until last) {
            a += pcm[i * 2] * sin(2 * PI * hz * i / rate)
            b += pcm[i * 2] * cos(2 * PI * hz * i / rate)
        }
        return 2 * sqrt(a * a + b * b) / (last - first)
    }

    /** Two pitches, the same in both ears: the guess can do nothing here. */
    private fun song(seconds: Double) = ShortArray((seconds * rate).toInt() * 2) { i ->
        val t = (i / 2).toDouble() / rate
        ((sin(2 * PI * 600 * t) + sin(2 * PI * 3000 * t)) * 6000).toInt().toShort()
    }

    private fun wav(pcm: ShortArray): ByteArray = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2)
        putInt(rate).putInt(rate * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
        pcm.forEach(::putShort)
    }.array()

    /** Says that everything below 1500 Hz is voice, in these pieces. */
    private fun map(vararg pieces: Int) = VoiceMap().apply {
        for (p in pieces) put(p, ByteArray(VoiceMap.PIECE * VoiceMap.WIDTH) { if (it % VoiceMap.WIDTH * VoiceMap.PITCH < 1500) -1 else 0 })
    }

    @Test
    fun theFileIsTheOneThatPhonesAskFor() = assertEquals(VoiceFinding.FINGERPRINT, fingerprint(file))

    /** The numbers on the right come from the original network, run by ONNX Runtime. */
    @Test
    fun hearsWhatTheOriginalNetworkHears() {
        val n = 64 * 1024
        val x = FloatArray(2 * n) { i ->
            val m = i / 1024 % 64
            val k = i % 1024
            ((i * 7919L % 1009) / 1009.0 * 30 / (1 + k / 40.0) * (1 + (m / 8 + k / 37) % 3) * (1 - 0.3 * (i / n))).toFloat()
        }
        val wanted = listOf(0.022, 0.065, 0.103, 0.083, 0.036, 0.036, 0.22, 0.175, 0.09, 0.019, 0.002, 0.011, 0.006, 0.0)
        for (threads in 1..3 step 2) {
            val crew = Crew(threads)
            val y = VoiceNet(file.readBytes(), crew).run(x, 64)
            crew.release()
            for ((i, w) in wanted.withIndex()) assertEquals("point $i", w, y[777 + 9973 * i].toDouble(), 0.03)
        }
    }

    @Test(expected = IOException::class)
    fun refusesAnotherFile() { VoiceNet(ByteArray(100), Crew(1)) }

    @Test
    fun takesOutWhatTheMapCallsVoice() {
        var mono = false
        val out = song(6.0).also { SoundShaper(rate) { m -> mono = m }.apply { set(Fx(voice = 1f)); at(map(0, 1), 0) }.run(it) }
        assertTrue("voice ${level(out, 600.0, 1.0, 5.0)}", level(out, 600.0, 1.0, 5.0) < 60)
        assertEquals("music", 6000.0, level(out, 3000.0, 1.0, 5.0), 200.0)
        assertFalse("works without stereo too", mono)
    }

    @Test
    fun followsTheMapInTimeAndNeverClicks() {
        // Only the second piece is known: it starts at 5.2 seconds. The song itself starts here at 2 seconds.
        val out = song(6.0).also { SoundShaper(rate).apply { set(Fx(voice = 1f)); at(map(1, 2), 2L * rate) }.run(it) }
        assertEquals("before", 6000.0, level(out, 600.0, 2.0, 3.0), 200.0)
        assertTrue("after", level(out, 600.0, 4.0, 5.5) < 60)
        fun bend(p: ShortArray) = (4 until p.size).maxOf { abs(p[it] - 2 * p[it - 2] + p[it - 4]) }
        val later = out.copyOfRange(rate / 5, out.size) // a song that starts at its loudest does click
        assertTrue("${bend(later)} ${bend(song(6.0))}", bend(later) < bend(song(6.0)) * 1.1)
    }

    /** Remix plays a part from the middle of a song: the player then counts from the start of that part. */
    @Test
    fun knowsTheSongAndThePlaceInIt() {
        val asked = mutableSetOf<String>()
        val fx = FxProcessor(voices = { asked += it; map(1, 2) }, levels = null)
        fx.fx = Fx(voice = 1f)
        fx.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        val item = MediaItem.Builder().setUri("wubz://song/one,two").build()
        val line = SinglePeriodTimeline(200_000_000L, 30_000_000L, 5_000_000L, 0L, true, false, false, null, item)
        fx.flush(AudioProcessor.StreamMetadata.Builder().setTimeline(line).setPeriodUid(line.getUidOfPeriod(0)).setPositionOffsetUs(1_000_000).build())
        val pcm = song(3.0)
        val b = ByteBuffer.allocateDirect(pcm.size * 2).order(ByteOrder.nativeOrder()).apply { asShortBuffer().put(pcm) }
        fx.queueInput(b)
        val out = ShortArray(pcm.size).also { fx.output.order(ByteOrder.nativeOrder()).asShortBuffer().get(it) }
        assertEquals(setOf("one,two"), asked)
        // It is at second 6 of the song, where the map is known.
        assertTrue(level(out, 600.0, 0.5, 2.5) < 60)
    }

    private fun source(vararg songs: Pair<String, ByteArray>): DataSource.Factory {
        val all = songs.toMap()
        return DataSource.Factory { ByteArrayDataSource { uri -> all[uri.lastPathSegment] ?: throw IOException("gone") } }
    }

    @Test
    fun readsFromAnyPlaceInTheSong() {
        val pcm = song(20.0)
        val r = SongReader(source("a" to wav(pcm)), Uri.parse("wubz://song/a"))
        for (second in listOf(0.0, 2.0, 15.0, 4.0, -0.5, 19.8)) {
            val from = (second * VoiceMap.RATE).toLong()
            val got = r.read(from, 20000)!!
            for (i in 0 until 20000 step 7) {
                val t = (from + i).toDouble() / VoiceMap.RATE
                if (abs(t) < 0.01 || abs(t - 20) < 0.01) continue // the very edge
                val wanted = if (t < 0 || t > 20) 0.0 else (sin(2 * PI * 600 * t) + sin(2 * PI * 3000 * t)) * 6000 / 32768
                assertEquals("$second + $i", wanted, got[1][i].toDouble(), 0.002)
            }
        }
        assertNull(r.read(21L * VoiceMap.RATE, 1000))
        r.release()
    }

    private fun wait(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 60_000_000_000
        while (!done()) {
            assertTrue(what, System.nanoTime() < end)
            ShadowSystemClock.advanceBy(Duration.ofMillis(20)) // the player's own thread waits for it
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    @Test
    fun findsVoicesAheadOfThePlayer() {
        val f = VoiceFinding(source("a" to wav(song(12.0)), "b" to wav(song(6.0))), { file.readBytes() })
        f.want(listOf(Spot("gone", 0.0), Spot("a", 5.5), Spot("b", 0.0)))
        // A song that can't be read keeps nobody waiting for long.
        wait("the songs") { f.map("a")?.has(2) == true && f.map("b")?.has(1) == true }
        assertFalse("already played", f.map("a")!!.has(0))
        assertNull(f.map("gone"))
        // Going back: what is missing there is found too.
        f.want(listOf(Spot("a", 0.0)))
        wait("the start") { f.map("a")!!.has(0) }
        assertTrue(f.map("a")!!.read(0.0, FloatArray(VoiceMap.WIDTH)))
        f.release()
    }

    @Test
    fun withoutTheNetworkSongsJustPlayOn() {
        var tries = 0
        val f = VoiceFinding(source("a" to wav(song(6.0))), { tries++; throw IOException("offline") }, retry = 50)
        f.want(listOf(Spot("a", 0.0)))
        wait("another try") { tries > 1 }
        assertNull(f.map("a"))
        f.release()
    }

    /** The whole way, with the player itself: it has to say which song comes, also for the second one. */
    @Test
    fun thePlayerTellsWhichSongIsOn() {
        val context = RuntimeEnvironment.getApplication()
        val asked = ConcurrentHashMap.newKeySet<String>()
        val fx = FxProcessor(voices = { asked += it; null }, levels = null)
        fx.fx = Fx(voice = 1f)
        val player = ExoPlayer.Builder(context, FxRenderers(context, fx))
            .setMediaSourceFactory(DefaultMediaSourceFactory(source("a" to wav(song(1.0)), "b" to wav(song(1.0))))).build()
        player.setMediaItems(listOf("a", "b").map { MediaItem.fromUri("wubz://song/$it") })
        player.prepare()
        player.play()
        wait("both songs, got $asked ${player.playerError}") { "b" in asked || player.playbackState == Player.STATE_ENDED }
        assertNotNull(player)
        assertEquals(setOf("a", "b"), asked.toSet())
        player.release()
    }
}
