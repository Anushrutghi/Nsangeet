package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundTest {
    private val rate = 44100

    private fun tone(hz: Double, volume: Double = 0.2, seconds: Double = 2.0) =
        ShortArray((rate * seconds).toInt() * 2) { (sin(2 * PI * hz * (it / 2) / rate) * volume * 32767).toInt().toShort() }

    private fun loudness(pcm: ShortArray, from: Int = pcm.size / 2, step: Int = 1, offset: Int = 0): Double {
        val part = (from + offset until pcm.size step step).map { pcm[it] / 32768.0 }
        return sqrt(part.sumOf { it * it } / part.size)
    }

    private fun shaped(pcm: ShortArray, fx: Fx) = pcm.copyOf().also { SoundShaper(rate, 2).apply { set(fx) }.run(it) }

    @Test
    fun neutralChangesNothing() = tone(440.0).let { assertArrayEquals(it, shaped(it, Fx())) }

    @Test
    fun bassLiftsLowNotesOnly() {
        val fx = Fx(bass = 9f)
        val low = loudness(shaped(tone(50.0), fx)) / loudness(tone(50.0))
        val high = loudness(shaped(tone(3000.0), fx)) / loudness(tone(3000.0))
        assertTrue("low $low high $high", low / high > 2.3 && low > 1.2)
    }

    @Test
    fun equalizerChangesItsOwnBand() {
        val fx = Fx(eq = List(10) { if (it == 5) -12f else 0f })
        assertEquals(0.25, loudness(shaped(tone(1000.0), fx)) / loudness(tone(1000.0)), 0.03)
        assertEquals(1.0, loudness(shaped(tone(60.0), fx)) / loudness(tone(60.0)), 0.05)
    }

    @Test
    fun boostsNeverClip() {
        val out = shaped(tone(60.0, 0.98), Fx(bass = 12f, eq = List(10) { 12f }, reverb = 1f, spin = 1f, voice = 0.5f, wide = 1f))
        assertTrue(out.maxOf { abs(it.toInt()) } <= 32767 * 0.975)
    }

    @Test
    fun karaokeTakesOutTheMiddleOnly() {
        val fx = Fx(voice = 1f)
        assertTrue("voice", loudness(shaped(tone(1000.0), fx)) < loudness(tone(1000.0)) * 0.06)
        assertTrue("bass", loudness(shaped(tone(50.0), fx)) > loudness(tone(50.0)) * 0.7)
        // The same tone, but opposite in each ear: an instrument at the side.
        val side = tone(1000.0).apply { for (i in indices step 2) this[i] = (-this[i]).toShort() }
        assertEquals(1.0, loudness(shaped(side, fx)) / loudness(side), 0.03)
        assertTrue("wide", loudness(shaped(side, Fx(wide = 1f))) > loudness(side) * 1.7)
    }

    /** A click is a sudden bend in the sound. */
    @Test
    fun changesNeverClick() {
        fun bend(p: ShortArray) = (4 until p.size).maxOf { abs(p[it] - 2 * p[it - 2] + p[it - 4]) }
        for (fx in listOf(Fx(voice = 1f), Fx(bass = 9f), Fx(spin = 1f), Fx(wide = 1f), Fx(reverb = 0.6f), Fx(eq = List(10) { if (it % 2 == 0) 5f else -4f }))) {
            val shaper = SoundShaper(rate, 2)
            val out = tone(220.0, 0.27).toList().chunked(4096).flatMapIndexed { i, part ->
                part.toShortArray().also { shaper.set(if (i / 3 % 2 == 1) fx else Fx()); shaper.run(it) }.toList()
            }
            assertTrue("$fx ${bend(out.toShortArray())}", bend(out.toShortArray()) < 600)
        }
    }

    @Test
    fun turningEverythingOffGivesTheSongBack() {
        val shaper = SoundShaper(rate, 2)
        shaper.set(Fx(List(10) { 4f }, 6f, 0.5f, 1f, 1f, 1f, true))
        shaper.run(tone(440.0))
        shaper.set(Fx())
        shaper.run(tone(440.0))
        val song = tone(440.0)
        assertArrayEquals(song, song.copyOf().also { shaper.run(it) })
    }

    @Test
    fun goesBackForLoopsAndMoreRounds() {
        assertEquals(null, jumpBack(5_000, 200_000, null))
        assertEquals(0L, jumpBack(199_900, 200_000, null))
        assertEquals(null, jumpBack(39_000, 200_000, Loop(30.0, 40.0)))
        assertEquals(30_000L, jumpBack(40_010, 200_000, Loop(30.0, 40.0)))
        assertEquals("a part up to the very end", 190_000L, jumpBack(199_900, 200_000, Loop(190.0, 200.0)))
    }

    @Test
    fun reverbRingsOnAndDiesAway() {
        val pcm = tone(440.0, 0.5, 0.5) + ShortArray(rate * 2 * 6)
        val out = shaped(pcm, Fx(reverb = 0.8f))
        assertTrue(loudness(out.copyOfRange(rate + 2000, rate + 12000), 0) > 0.005)
        assertTrue(loudness(out.copyOfRange(out.size - rate, out.size), 0) < 0.001)
    }

    @Test
    fun spinMovesFromEarToEar() {
        val out = shaped(tone(440.0, 0.3, 10.0), Fx(spin = 1f))
        fun ear(second: Double, ch: Int) = loudness(out.copyOfRange((second * rate).toInt() * 2, ((second + 0.5) * rate).toInt() * 2), 0, 2, ch)
        assertTrue(ear(2.3, 1) > ear(2.3, 0) * 1.8)
        assertTrue(ear(7.3, 0) > ear(7.3, 1) * 1.8)
    }

    @Test
    fun evenVolumeBringsSongsCloser() {
        val fx = Fx(even = true)
        val quiet = loudness(shaped(tone(440.0, 0.08, 14.0), fx), rate * 24)
        val loud = loudness(shaped(tone(440.0, 0.9, 14.0), fx), rate * 24)
        assertTrue("$quiet $loud", loud / quiet < 3.5)
    }

    @Test
    fun barsFollowTheirPitch() {
        fun bars(hz: Double): FloatArray {
            var last = FloatArray(0)
            Levels(rate, 2) { last = it }.read(tone(hz, 0.4))
            return last
        }
        val bass = bars(60.0)
        val treble = bars(6000.0)
        assertTrue(bass[0] > bass[5] && treble[5] > treble[0])
    }

    @Test
    fun remixStartsAtTheChorusAndEndsOnALine() {
        val lines = List(30) { LyricLine(10.0 + it * 6, if (it % 8 == 4) "this is the chorus" else "line number $it here") }
        val song = Song("a", "t", "a", "en", listOf("v"), 200, sync = "exact")
        assertEquals(Hook(34.0, 64.0), findHook(song, Lyrics(lines, "", null), 30))
        assertEquals(guessHook(song, 30), findHook(song, null, 30))
        assertEquals(Hook(70.0, 100.0), guessHook(song, 30))
        assertTrue(guessHook(song.copy(duration = 40), 60).let { it.start < it.end && it.end <= 40 })
    }
}
