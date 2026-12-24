package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** How the sound is shaped. The default changes nothing. */
data class Fx(
    /** Decibels for each of [BANDS]. */
    val eq: List<Float> = List(BANDS.size) { 0f },
    /** Extra low bass, in decibels. */
    val bass: Float = 0f,
    /** 0 to 1. */
    val reverb: Float = 0f,
    /** Moves the sound around your head: 0 to 1. */
    val spin: Float = 0f,
    /** Takes the singer out: 0 to 1. Works when the voice is in the middle of a stereo song. */
    val voice: Float = 0f,
    /** Spreads the sound to the sides: 0 to 1. */
    val wide: Float = 0f,
    /** Brings loud and quiet songs to about the same level. */
    val even: Boolean = false,
) {
    val isNeutral get() = eq.all { it == 0f } && bass == 0f && reverb == 0f && spin == 0f && voice == 0f && wide == 0f && !even

    companion object {
        val BANDS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    }
}

/** A standard second-order filter (RBJ cookbook) for two channels. Its strength can change while sound runs through it. */
private class Filter(hz: Double, private val shelf: Boolean, rate: Int) {
    private val w = 2 * PI * minOf(hz, rate * 0.45) / rate
    private val cosine = cos(w)
    private val sine = sin(w)
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val z1 = DoubleArray(2)
    private val z2 = DoubleArray(2)

    /** In decibels: how strong it is, and how strong it should become. */
    var db = 0.0
        private set
    var goal = 0.0

    val works get() = db != 0.0 || goal != 0.0

    /** Goes a part of the way to [goal]; 1 goes all the way. */
    fun move(part: Double) {
        if (db == goal) return
        db += (goal - db) * part
        if (abs(goal - db) < 0.02) db = goal
        if (db == 0.0) {
            // Nothing left to do: start clean the next time.
            z1.fill(0.0)
            z2.fill(0.0)
        }
        if (shelf) shelf() else peak()
    }

    private fun peak() {
        val a = 10.0.pow(db / 40)
        val alpha = sine / 2.8 // Q = 1.4, one octave
        val a0 = 1 + alpha / a
        b0 = (1 + alpha * a) / a0
        b1 = -2 * cosine / a0
        b2 = (1 - alpha * a) / a0
        a1 = b1
        a2 = (1 - alpha / a) / a0
    }

    private fun shelf() {
        val a = 10.0.pow(db / 40)
        val k = sqrt(a) * sine * sqrt(2.0)
        val a0 = (a + 1) + (a - 1) * cosine + k
        b0 = a * ((a + 1) - (a - 1) * cosine + k) / a0
        b1 = 2 * a * ((a - 1) - (a + 1) * cosine) / a0
        b2 = a * ((a + 1) - (a - 1) * cosine - k) / a0
        a1 = -2 * ((a - 1) + (a + 1) * cosine) / a0
        a2 = ((a + 1) + (a - 1) * cosine - k) / a0
    }

    /** Runs [n] sounds of one channel through it. */
    fun run(sound: DoubleArray, n: Int, ch: Int) {
        val b0 = b0; val b1 = b1; val b2 = b2; val a1 = a1; val a2 = a2
        var s1 = z1[ch]
        var s2 = z2[ch]
        for (i in 0 until n) {
            val x = sound[i]
            val y = b0 * x + s1
            s1 = b1 * x - a1 * y + s2
            s2 = b2 * x - a2 * y
            sound[i] = y
        }
        // Numbers too small to hear make some processors very slow.
        z1[ch] = if (abs(s1) < TINY) 0.0 else s1
        z2[ch] = if (abs(s2) < TINY) 0.0 else s2
    }
}

private const val TINY = 1e-15

/** A room made of echoes that feed back into themselves (the Freeverb design). */
private class Reverb(rate: Int) {
    private class Echo(size: Int) {
        val line = FloatArray(size)
        var at = 0
        var soft = 0f

        /** Adds what comes back from this echo to [out]. */
        fun comb(sound: DoubleArray, out: FloatArray, n: Int) {
            val line = line
            var at = at
            var soft = soft
            for (i in 0 until n) {
                val y = line[at]
                soft = y * 0.75f + soft * 0.25f
                line[at] = sound[i].toFloat() + soft * 0.84f
                if (++at == line.size) at = 0
                out[i] += y
            }
            this.at = at
            this.soft = if (abs(soft) < 1e-15f) 0f else soft
        }

        fun pass(out: FloatArray, n: Int) {
            val line = line
            var at = at
            for (i in 0 until n) {
                val held = line[at]
                line[at] = out[i] + held * 0.5f
                out[i] = held - out[i] * 0.5f
                if (++at == line.size) at = 0
            }
            this.at = at
        }

        fun clear() {
            line.fill(0f)
            soft = 0f
        }
    }

    private fun lines(sizes: List<Int>, rate: Int) = Array(2) { ch -> Array(sizes.size) { Echo((sizes[it] + ch * 23) * rate / 44100 + 1) } }
    private val combs = lines(listOf(1116, 1188, 1277, 1356, 1422, 1491), rate)
    private val passes = lines(listOf(556, 441, 341), rate)

    /** Writes the room's answer to [sound] into [out]. */
    fun run(sound: DoubleArray, out: FloatArray, n: Int, ch: Int) {
        out.fill(0f, 0, n)
        for (e in combs[ch]) e.comb(sound, out, n)
        for (i in 0 until n) out[i] /= combs[ch].size
        for (e in passes[ch]) e.pass(out, n)
    }

    fun clear() {
        for (side in combs) for (e in side) e.clear()
        for (side in passes) for (e in side) e.clear()
    }
}

/**
 * Applies [Fx] to interleaved 16-bit sound, one or two channels. It works on short blocks, and every
 * change fades in over about 30 ms, so moving a slider or picking an effect never clicks.
 */
class SoundShaper(private val rate: Int, private val channels: Int) {
    private var fx = Fx()
    private var fresh = true

    // One slider each: where it is now, and how much it moves for each sound in this block.
    private val now = DoubleArray(PARTS)
    private val goal = DoubleArray(PARTS).also { it[GAIN] = 1.0 }
    private val step = DoubleArray(PARTS)

    private val filters = Array(Fx.BANDS.size + 1) { if (it == 0) Filter(110.0, true, rate) else Filter(Fx.BANDS[it - 1].toDouble(), false, rate) }
    private val room by lazy(LazyThreadSafetyMode.NONE) { Reverb(rate) }
    private var roomUsed = false
    /** How much of the sound goes into the room: a room that is just opened fills up softly. */
    private var feed = 0.0
    private val fed = DoubleArray(BLOCK)
    private var angle = 0.0
    private var left = 1.0
    private var right = 1.0
    private var level = TARGET
    private var limit = 1.0
    private var low1 = 0.0
    private var low2 = 0.0

    private val sound = Array(2) { DoubleArray(BLOCK) }
    private val echo = Array(2) { FloatArray(BLOCK) }
    private val lowKeep = 1 - exp(-2 * PI * 150 / rate)
    private val release = exp(-1.0 / (rate * 0.15))
    private val slow = exp(-1.0 / (rate * 3.0))
    /** The part of the way that sliders go in one block. */
    private val pace = 1 - exp(-BLOCK / (rate * 0.010))

    fun set(next: Fx) {
        if (next === fx && !fresh) return
        if (next != fx) {
            fx = next
            filters[0].goal = next.bass.toDouble()
            for (i in next.eq.indices) filters[i + 1].goal = next.eq[i].toDouble()
            // Turn everything down a little when boosting, so the limiter has less to do.
            goal[GAIN] = 10.0.pow(-maxOf(0f, next.bass * 0.5f, (next.eq.maxOrNull() ?: 0f) * 0.5f) / 20.0)
            goal[VOICE] = next.voice.toDouble()
            goal[WIDE] = next.wide.toDouble()
            goal[ROOM] = next.reverb.toDouble()
            goal[SPIN] = next.spin.toDouble()
            goal[EVEN] = if (next.even) 1.0 else 0.0
        }
        if (fresh) {
            // A song starts with its sound; only changes fade.
            fresh = false
            goal.copyInto(now)
            for (f in filters) f.move(1.0)
        }
    }

    /** Nothing to do, and nothing still fading. */
    private fun rests(): Boolean {
        if (!fx.isNeutral || limit < 0.9999) return false
        for (i in 0 until PARTS) if (now[i] != goal[i]) return false
        for (f in filters) if (f.works) return false
        return true
    }

    fun run(pcm: ShortArray, size: Int = pcm.size) {
        fresh = false
        var at = 0
        while (at + channels <= size) {
            if (rests()) {
                emptyRoom()
                return
            }
            val n = minOf(BLOCK, (size - at) / channels)
            block(pcm, at, n)
            at += n * channels
        }
    }

    private fun block(pcm: ShortArray, at: Int, n: Int) {
        for (i in 0 until PARTS) {
            val far = goal[i] - now[i]
            // The last bit goes at once: it is too small to hear.
            val to = if (abs(far) < 0.0005) goal[i] else now[i] + far * pace
            step[i] = (to - now[i]) / n
        }
        for (ch in 0 until channels) {
            val s = sound[ch]
            var i = at + ch
            for (k in 0 until n) {
                s[k] = pcm[i] / 32768.0
                i += channels
            }
        }
        val stereo = channels == 2
        if (stereo && (moves(VOICE) || moves(WIDE))) sides(n)
        val even = moves(EVEN)
        if (even) listen(n)
        for (f in filters) if (f.works) {
            f.move(pace)
            for (ch in 0 until channels) f.run(sound[ch], n, ch)
        }
        for (ch in 0 until channels) {
            val s = sound[ch]
            var gain = now[GAIN]
            for (k in 0 until n) {
                gain += step[GAIN]
                s[k] *= gain
            }
        }
        if (moves(ROOM)) echoes(n) else emptyRoom()
        if (even) {
            val g = sqrt(TARGET / level).coerceIn(0.4, 2.0)
            var mix = now[EVEN]
            for (k in 0 until n) {
                mix += step[EVEN]
                val gain = 1 + (g - 1) * mix
                for (ch in 0 until channels) sound[ch][k] *= gain
            }
        }
        if (stereo && moves(SPIN)) turn(n)
        // Limiter: catch peaks at once, let go slowly, so boosts never crackle.
        val a = sound[0]
        val b = sound[channels - 1]
        var i = at
        for (k in 0 until n) {
            val peak = maxOf(abs(a[k]), abs(b[k]))
            limit = 1 - (1 - limit) * release
            if (peak * limit > CEILING) limit = CEILING / peak
            pcm[i] = (a[k] * limit * 32767).toInt().toShort()
            if (stereo) pcm[i + 1] = (b[k] * limit * 32767).toInt().toShort()
            i += channels
        }
        for (p in 0 until PARTS) now[p] = if (abs(goal[p] - now[p]) < 0.0005) goal[p] else now[p] + step[p] * n
    }

    private fun moves(part: Int) = now[part] != 0.0 || goal[part] != 0.0

    /** Takes out what both ears share, which is where the singer is, and spreads the rest. */
    private fun sides(n: Int) {
        val l = sound[0]
        val r = sound[1]
        var voice = now[VOICE]
        var wide = now[WIDE]
        for (k in 0 until n) {
            voice += step[VOICE]
            wide += step[WIDE]
            val mid = (l[k] + r[k]) / 2
            val side = (l[k] - r[k]) / 2 * (1 + wide * 0.9)
            // The bass sits in the middle too, and stays.
            low1 += (mid - low1) * lowKeep
            low2 += (low1 - low2) * lowKeep
            val middle = mid * (1 - voice) + low2 * voice
            l[k] = middle + side
            r[k] = middle - side
        }
    }

    /** Follows the loudness over seconds, and ignores silence. */
    private fun listen(n: Int) {
        for (k in 0 until n) {
            var power = 0.0
            for (ch in 0 until channels) power += sound[ch][k] * sound[ch][k] / channels
            if (power > 1e-6) level = level * slow + power * (1 - slow)
        }
    }

    /** Old echoes must not be there when the room is used again. */
    private fun emptyRoom() {
        if (!roomUsed) return
        room.clear()
        roomUsed = false
        feed = 0.0
    }

    private fun echoes(n: Int) {
        roomUsed = true
        val from = feed
        feed += (1 - feed) * pace
        val more = (feed - from) / n
        for (ch in 0 until channels) {
            val s = sound[ch]
            val e = echo[ch]
            for (k in 0 until n) fed[k] = s[k] * (from + more * (k + 1))
            room.run(fed, e, n, ch)
            var amount = now[ROOM]
            for (k in 0 until n) {
                amount += step[ROOM]
                s[k] = s[k] * (1 - amount * 0.35) + e[k] * amount * 0.9
            }
        }
    }

    /** Moves the sound around the head: once around every 10 seconds. */
    private fun turn(n: Int) {
        angle += 2 * PI * 0.1 * n / rate
        if (angle > 2 * PI) angle -= 2 * PI
        val spin = now[SPIN] + step[SPIN] * n
        val where = (sin(angle) * spin * 0.85 + 1) * PI / 4
        val toLeft = cos(where) * 1.41
        val toRight = sin(where) * 1.41
        // Between two blocks the way is so short that a straight line does.
        val stepLeft = (toLeft - left) / n
        val stepRight = (toRight - right) / n
        val l = sound[0]
        val r = sound[1]
        var part = now[SPIN]
        for (k in 0 until n) {
            part += step[SPIN]
            left += stepLeft
            right += stepRight
            val keep = 1 - part * 0.8
            val mid = (l[k] + r[k]) / 2 * (1 - keep)
            l[k] = l[k] * keep + mid * left
            r[k] = r[k] * keep + mid * right
        }
    }

    private companion object {
        /** Sounds that are worked on together: less than a thousandth of a second. */
        const val BLOCK = 32
        const val GAIN = 0
        const val VOICE = 1
        const val WIDE = 2
        const val ROOM = 3
        const val SPIN = 4
        const val EVEN = 5
        const val PARTS = 6
        const val CEILING = 0.97

        /** Mean power of a song at a comfortable level, about -15 dB. */
        const val TARGET = 0.032
    }
}

/** Splits sound into [BARS] levels from bass to treble, for the moving bars on screen. */
class Levels(private val rate: Int, private val channels: Int, private val publish: (FloatArray) -> Unit) {
    // Each band is the difference between two smoothed copies of the sound. Every two sounds
    // are taken as one: the bars look the same, for half the work.
    private val smooth = DoubleArray(BARS + 1)
    private val amount = DoubleArray(BARS + 1) { 1 - exp(-2 * PI * EDGES[it] / (rate / 2.0)) }
    private val energy = DoubleArray(BARS)
    private var frames = 0

    fun read(pcm: ShortArray, size: Int = pcm.size) {
        val scale = 1 / (32768.0 * channels * 2)
        val pair = channels * 2
        var i = 0
        while (i + pair <= size) {
            var sum = 0
            for (c in 0 until pair) sum += pcm[i + c]
            val x = sum * scale
            var below = 0.0
            for (b in 0..BARS) {
                val y = smooth[b] + (x - smooth[b]) * amount[b]
                smooth[b] = y
                if (b > 0) energy[b - 1] += (y - below) * (y - below)
                below = y
            }
            i += pair
            if (++frames >= rate / 60) flush()
        }
    }

    private fun flush() {
        publish(FloatArray(BARS) { b ->
            val db = 10 * log10(energy[b] / frames + 1e-9)
            ((db + 48) / 38).toFloat().coerceIn(0f, 1f)
        })
        energy.fill(0.0)
        frames = 0
    }

    companion object {
        const val BARS = 7
        private val EDGES = listOf(40.0, 90.0, 180.0, 400.0, 900.0, 2200.0, 5500.0, 13000.0)
    }
}
