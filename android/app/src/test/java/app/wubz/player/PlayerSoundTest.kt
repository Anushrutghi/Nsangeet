package app.wubz.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The parts that Android's player calls, in the order it calls them. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class PlayerSoundTest {
    private val rate = 44100
    private fun tone(frames: Int, channels: Int, from: Int = 0) = ShortArray(frames * channels) { (sin(2 * PI * 220 * (from + it / channels) / rate) * 8000).toInt().toShort() }

    private fun AudioProcessor.play(pcm: ShortArray): ShortArray {
        val b = ByteBuffer.allocateDirect(pcm.size * 2).order(ByteOrder.nativeOrder())
        b.asShortBuffer().put(pcm)
        queueInput(b)
        assertEquals(0, b.remaining())
        return read()
    }

    private fun AudioProcessor.read(): ShortArray = output.order(ByteOrder.nativeOrder()).let { o -> ShortArray(o.remaining() / 2).also { o.asShortBuffer().get(it); o.position(o.limit()) } }
    private fun bend(p: ShortArray) = (4 until p.size).maxOf { abs(p[it] - 2 * p[it - 2] + p[it - 4]) }

    @Test
    fun effectsGoOnWhenTheSpeedChanges() {
        val fx = FxProcessor(levels = null)
        assertEquals(2, fx.configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT)).channelCount)
        fx.flush(AudioProcessor.StreamMetadata.DEFAULT)
        fx.fx = Fx(reverb = 0.6f, bass = 6f)
        val a = fx.play(tone(rate, 1))
        // A new speed: the player lets everything run out, and goes on.
        fx.queueEndOfStream()
        assertTrue(fx.isEnded)
        fx.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val b = fx.play(tone(rate, 1, rate))
        assertEquals(rate * 2, a.size)
        assertTrue("${bend(a + b)}", bend((a + b).drop(rate).toShortArray()) < 200)
        // The user jumps elsewhere: nothing old is heard.
        fx.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(fx.play(ShortArray(rate)).all { it.toInt() == 0 })
    }

    @Test
    fun speedIsLeftAloneWhenItIsUsual() {
        val t = TempoProcessor()
        t.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        t.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(false, t.isActive)
        t.speed = 2f
        t.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(t.isActive)
        var n = 0
        repeat(20) { n += t.play(tone(4000, 2, it * 4000)).size / 2 }
        t.queueEndOfStream()
        n += t.read().size / 2
        assertTrue(t.isEnded)
        assertEquals(40_000.0, n.toDouble(), 1500.0)
    }

    @Test
    fun songsWithoutEffectsPassUntouched() {
        val fx = FxProcessor(levels = null)
        fx.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        fx.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val song = tone(5000, 2)
        assertArrayEquals(song, fx.play(song))
    }
}
