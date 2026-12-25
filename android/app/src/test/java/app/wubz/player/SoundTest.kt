package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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

    private fun shaped(pcm: ShortArray, fx: Fx) = pcm.copyOf().also { SoundShaper(rate).apply { set(fx) }.run(it) }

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

    /** What the sliders say must be what is heard, also when many of them are up. */
    @Test
    fun equalizerSoundsAsItIsDrawn() {
        for (hz in listOf(44100, 48000)) {
            val curve = Curve(hz)
            for ((eq, name) in EQ_PRESETS + (List(10) { 12f } to "all up") + (List(10) { -12f } to "all down")) {
                val filters = curve.solve(eq).mapIndexed { i, db -> Biquad(hz).apply { Curve.shape(this, i, db) } }
                fun heard(at: Double) = filters.sumOf { 10 * kotlin.math.log10(it.power(at)) }
                for (i in eq.indices) {
                    assertEquals("$name at ${Fx.BANDS[i]}", eq[i].toDouble(), heard(Fx.BANDS[i].toDouble()), 1.0)
                    if (i < 9) assertEquals("$name above ${Fx.BANDS[i]}", (eq[i] + eq[i + 1]) / 2.0, heard(Fx.BANDS[i] * sqrt(2.0)), 2.0)
                }
            }
        }
    }

    @Test
    fun bassLeavesVoicesAlone() {
        val deep = EQ_PRESETS.first { it.second == "Deep bass" }.first
        for (fx in listOf(Fx(bass = 9f), Fx(bass = 12f), Fx(eq = deep))) {
            // The preset itself takes a decibel off here.
            val wanted = if (fx.bass > 0) 0.0 else -1.0
            val change = 20 * kotlin.math.log10(loudness(shaped(tone(1000.0), fx)) / loudness(tone(1000.0)))
            assertTrue("$fx $change", change - wanted > -2 && change - wanted < 0.5)
        }
        // Much too much bass under a voice: the bass gives way, and the voice stays.
        val both = tone(60.0, 0.6, 3.0).also { val v = tone(1500.0, 0.15, 3.0); for (i in it.indices) it[i] = (it[i] + v[i]).toShort() }
        fun voice(p: ShortArray): Double {
            var a = 0.0
            var b = 0.0
            for (i in rate * 2 until rate * 4 step 2) {
                a += p[i] * sin(2 * PI * 1500 * (i / 2) / rate)
                b += p[i] * cos(2 * PI * 1500 * (i / 2) / rate)
            }
            return sqrt(a * a + b * b)
        }
        assertTrue("${voice(shaped(both, Fx(bass = 12f))) / voice(both)}", voice(shaped(both, Fx(bass = 12f))) > voice(both) * 0.6)
    }

    @Test
    fun boostsNeverClip() {
        val out = shaped(tone(60.0, 0.98), Fx(bass = 12f, eq = List(10) { 12f }, reverb = 1f, spin = 1f, voice = 0.5f, wide = 1f))
        assertTrue(out.maxOf { abs(it.toInt()) } <= 32767 * 0.975)
    }

    @Test
    fun karaokeTakesOutTheMiddleOnly() {
        val fx = Fx(voice = 1f)
        // Something at the side makes it a stereo song.
        fun ShortArray.withSide() = also { for (i in indices) it[i] = (it[i] + sin(2 * PI * 3000 * (i / 2) / rate) * if (i % 2 == 0) 2000 else -2000).toInt().toShort() }
        fun level(pcm: ShortArray, hz: Double): Double {
            var a = 0.0
            var b = 0.0
            for (i in rate until pcm.size step 2) {
                a += pcm[i] * sin(2 * PI * hz * (i / 2) / rate)
                b += pcm[i] * cos(2 * PI * hz * (i / 2) / rate)
            }
            return sqrt(a * a + b * b)
        }
        assertTrue("voice", level(shaped(tone(1000.0).withSide(), fx), 1000.0) < level(tone(1000.0), 1000.0) * 0.03)
        assertTrue("bass", level(shaped(tone(50.0).withSide(), fx), 50.0) > level(tone(50.0), 50.0) * 0.9)
        assertEquals("side", 1.0, level(shaped(tone(1000.0).withSide(), fx), 3000.0) / level(tone(1000.0).withSide(), 3000.0), 0.05)
        // The same tone, but opposite in each ear: an instrument at the side.
        val side = tone(1000.0).apply { for (i in indices step 2) this[i] = (-this[i]).toShort() }
        assertEquals(1.0, loudness(shaped(side, fx)) / loudness(side), 0.03)
        assertTrue("wide", loudness(shaped(side, Fx(wide = 1f))) > loudness(side) * 1.7)
    }

    /** A click is a sudden bend in the sound. */
    @Test
    fun changesNeverClick() {
        fun bend(p: ShortArray) = (4 until p.size).maxOf { abs(p[it] - 2 * p[it - 2] + p[it - 4]) }
        for (fx in listOf(Fx(voice = 1f), Fx(bass = 9f), Fx(spin = 1f), Fx(wide = 1f), Fx(reverb = 0.6f), Fx(tape = 1f), Fx(water = 1f), Fx(eq = List(10) { if (it % 2 == 0) 5f else -4f }))) {
            val shaper = SoundShaper(rate)
            val out = tone(220.0, 0.27).toList().chunked(4096).flatMapIndexed { i, part ->
                part.toShortArray().also { shaper.set(if (i / 3 % 2 == 1) fx else Fx()); shaper.run(it) }.toList()
            }
            assertTrue("$fx ${bend(out.toShortArray())}", bend(out.toShortArray()) < if (fx.tape > 0) 1200 else 600) // a cassette crackles by itself
        }
    }

    @Test
    fun turningEverythingOffGivesTheSongBack() {
        val shaper = SoundShaper(rate)
        shaper.set(Fx(List(10) { 4f }, 6f, 0.5f, 1f, 1f, 1f, true))
        shaper.run(tone(440.0))
        shaper.set(Fx())
        shaper.run(tone(440.0))
        val song = tone(440.0)
        assertArrayEquals(song, song.copyOf().also { shaper.run(it) })
    }

    /** A song that is the same in both ears would lose everything with its singer. */
    @Test
    fun karaokeLeavesMonoSongsWhole() {
        var mono: Boolean? = null
        val song = tone(1000.0, 0.2, 5.0)
        val out = song.copyOf().also { SoundShaper(rate) { mono = it }.apply { set(Fx(voice = 1f)) }.run(it) }
        assertEquals(true, mono)
        assertEquals(1.0, loudness(out) / loudness(song), 0.03)
    }

    /** Turned up far too much, a pure tone must stay pure: a harsh limiter would add others. */
    @Test
    fun loudBoostsStayClean() {
        val out = shaped(tone(1000.0, 0.95, 3.0), Fx(eq = List(10) { 12f }))
        var a = 0.0
        var b = 0.0
        var all = 0.0
        val from = rate * 2
        for (i in from until from + rate * 2 step 2) {
            val x = out[i] / 32768.0
            a += x * sin(2 * PI * 1000 * (i / 2) / rate)
            b += x * cos(2 * PI * 1000 * (i / 2) / rate)
            all += x * x
        }
        val pure = (a * a + b * b) * 2 / rate
        assertTrue("${(all - pure) / all}", (all - pure) / all < 1e-4)
        assertTrue(loudness(out) > 0.6)
    }

    /** Every effect must be heard at once, and not because it is louder or softer. */
    @Test
    fun effectsAreHeardAtTheSameLoudness() {
        val random = java.util.Random(5)
        val low = DoubleArray(2)
        // Music in short: strong lows, soft highs, a little different in each ear.
        val song = ShortArray(rate * 2 * 6) { i ->
            low[i % 2] += (random.nextGaussian() * 0.35 - low[i % 2]) * 0.06
            ((low[i % 2] + low[0] * 0.5) * 16000).toInt().coerceIn(-32768, 32767).toShort()
        }
        for (e in Effect.entries) {
            val s = e.sound
            val out = shaped(song, Fx(s.equalizer, s.bass, s.reverb, s.spin, s.voice, s.wide, false, s.tape, s.radio, s.water))
            val change = 20 * kotlin.math.log10(loudness(out) / loudness(song))
            assertTrue("$e $change dB", abs(change) < 6)
            if (s.speed == 1f && s.pitch == 1f && e != Effect.Normal) assertTrue("$e", loudness(ShortArray(song.size) { (out[it] - song[it]).coerceIn(-32768, 32767).toShort() }) > loudness(song) * 0.3)
        }
    }

    @Test
    fun allChannelsAreHeardInStereo() {
        fun mixed(channels: Int, on: Int) = ShortArray(2).also { toStereo(ShortArray(channels) { if (it == on) 10000 else 0 }, channels, 1, it) }.toList().map { it.toInt() }
        assertEquals(listOf(10000, 10000), mixed(1, 0))
        assertEquals(listOf(0, 10000), mixed(2, 1))
        assertEquals("center", listOf(4200, 4200), mixed(6, 2))
        assertEquals("cinema bass", listOf(0, 0), mixed(6, 3))
        assertEquals("back left", listOf(4200, 0), mixed(6, 4))
        assertEquals("back right", listOf(0, 4200), mixed(4, 3))
    }

    private fun played(pcm: ShortArray, vararg parts: Pair<Double, Double>): ShortArray {
        val t = Tempo(rate)
        val out = mutableListOf<ShortArray>()
        val each = pcm.size / parts.size / 2 * 2
        for ((n, part) in parts.withIndex()) {
            t.set(part.first, part.second)
            var i = n * each
            while (i < (n + 1) * each) {
                val size = minOf(4000, (n + 1) * each - i)
                t.put(pcm.copyOfRange(i, i + size), size)
                t.take { a, c -> out += a.copyOf(c) }
                i += size
            }
            t.end()
            t.take { a, c -> out += a.copyOf(c) }
        }
        return ShortArray(out.sumOf { it.size }).also { all -> var at = 0; for (o in out) { o.copyInto(all, at); at += o.size } }
    }

    private fun notes(pcm: ShortArray): Double {
        val part = pcm.copyOfRange(pcm.size / 4 / 2 * 2, pcm.size / 4 * 3 / 2 * 2)
        return (2 until part.size step 2).count { part[it - 2] < 0 && part[it] >= 0 } / (part.size / 2.0 / rate)
    }

    @Test
    fun speedAndPitchGoWhereTheyShould() {
        for ((speed, pitch) in listOf(1.25 to 1.25, 0.85 to 0.85, 1.0 to 1.3, 1.0 to 0.8, 2.0 to 1.0, 0.5 to 1.0)) {
            val out = played(tone(440.0, 0.3, 4.0), speed to pitch)
            assertEquals("length at $speed $pitch", 4.0 / speed, out.size / 2.0 / rate, 0.12) // the last tenth of a second isn't slowed down
            assertEquals("tone at $speed $pitch", 440 * pitch, notes(out), 440 * pitch * 0.006)
        }
    }

    /** High notes that are played faster must not come back as false lower ones. */
    @Test
    fun highNotesStayClean() {
        val out = played(tone(9000.0, 0.4), 1.25 to 1.25)
        var a = 0.0
        var b = 0.0
        var all = 0.0
        var sum = 0.0
        val from = out.size / 4 / 2 * 2
        val n = 32768
        for (i in 0 until n) {
            val w = 0.5 - 0.5 * cos(2 * PI * i / n)
            val x = out[from + i * 2] * w
            a += x * sin(2 * PI * 11250 * i / rate)
            b += x * cos(2 * PI * 11250 * i / rate)
            all += x * x
            sum += w * w
        }
        val pure = 2 * (a * a + b * b) / (n * 0.5) / (n * 0.5) * sum
        assertTrue("${(all - pure) / all}", (all - pure) / all < 1e-6)
    }

    @Test
    fun newSpeedsNeverClick() {
        fun bend(p: ShortArray) = (4 until p.size).maxOf { abs(p[it] - 2 * p[it - 2] + p[it - 4]) }
        for (parts in listOf(arrayOf(1.0 to 1.2, 1.0 to 0.9, 1.3 to 1.3), arrayOf(1.5 to 1.0, 0.75 to 1.0, 1.25 to 1.0))) {
            val out = played(tone(220.0, 0.27, 3.0), *parts)
            assertTrue("${bend(out)}", bend(out) < 900)
        }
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
        // The nearest wall answers within 25 ms.
        val quiet = rate / 4 * 2
        val clap = ShortArray(rate * 2) { if (it / 2 in 11025..11035) 20000 else 0 }
        val hall = shaped(clap, Fx(reverb = 0.8f))
        assertTrue(loudness(hall.copyOfRange(quiet + rate * 14 / 1000 * 2, quiet + rate * 26 / 1000 * 2), 0) > 0.002)
    }

    @Test
    fun spinMovesFromEarToEar() {
        val out = shaped(tone(440.0, 0.3, 10.0), Fx(spin = 1f))
        fun ear(second: Double, ch: Int) = loudness(out.copyOfRange((second * rate).toInt() * 2, ((second + 0.5) * rate).toInt() * 2), 0, 2, ch)
        assertTrue(ear(2.3, 1) > ear(2.3, 0) * 1.8)
        assertTrue(ear(7.3, 0) > ear(7.3, 1) * 1.8)
        // Bass stays in the middle.
        val bass = shaped(tone(80.0, 0.3, 4.0), Fx(spin = 1f)).let { it.copyOfRange(rate * 4, rate * 5) }
        assertEquals(1.0, loudness(bass, 0, 2, 0) / loudness(bass, 0, 2, 1), 0.3)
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
