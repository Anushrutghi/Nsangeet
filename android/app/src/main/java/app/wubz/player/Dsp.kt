package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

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
    /** An old cassette: 0 to 1. */
    val tape: Float = 0f,
    /** A small old radio: 0 to 1. */
    val radio: Float = 0f,
    /** Under water: 0 to 1. */
    val water: Float = 0f,
    /** Seconds that [spin] takes to go around once. */
    val turn: Float = 10f,
) {
    val isNeutral get() = eq.all { it == 0f } && bass == 0f && reverb == 0f && spin == 0f && voice == 0f && wide == 0f && !even &&
        tape == 0f && radio == 0f && water == 0f

    companion object {
        val BANDS = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    }
}

private const val TINY = 1e-15

/** A standard second-order filter (RBJ cookbook) for two channels. */
internal class Biquad(private val rate: Int) {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private val z1 = DoubleArray(2)
    private val z2 = DoubleArray(2)

    private fun turn(hz: Double) = 2 * PI * minOf(hz, rate * 0.45) / rate

    fun peak(hz: Double, q: Double, db: Double) = apply {
        val w = turn(hz)
        val a = 10.0.pow(db / 40)
        val alpha = sin(w) / (2 * q)
        put(1 + alpha * a, -2 * cos(w), 1 - alpha * a, 1 + alpha / a, -2 * cos(w), 1 - alpha / a)
    }

    fun lowpass(hz: Double, q: Double = 0.7071) = apply {
        val c = cos(turn(hz))
        val alpha = sin(turn(hz)) / (2 * q)
        put((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun highpass(hz: Double, q: Double = 0.7071) = apply {
        val c = cos(turn(hz))
        val alpha = sin(turn(hz)) / (2 * q)
        put((1 + c) / 2, -1 - c, (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    private fun put(n0: Double, n1: Double, n2: Double, d0: Double, d1: Double, d2: Double) {
        b0 = n0 / d0; b1 = n1 / d0; b2 = n2 / d0; a1 = d1 / d0; a2 = d2 / d0
    }

    /** How much it lets through at [hz], as power. */
    fun power(hz: Double): Double {
        val w = 2 * PI * hz / rate
        fun size(k0: Double, k1: Double, k2: Double): Double {
            val re = k0 + k1 * cos(w) + k2 * cos(2 * w)
            val im = k1 * sin(w) + k2 * sin(2 * w)
            return re * re + im * im
        }
        return size(b0, b1, b2) / size(1.0, a1, a2)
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

    fun clear() {
        z1.fill(0.0)
        z2.fill(0.0)
    }
}

/** One band whose strength can change while sound runs through it. */
private class Band(private val hz: Double, private val q: Double, rate: Int) {
    val filter = Biquad(rate)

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
        if (db == 0.0) filter.clear() // Nothing left to do: start clean the next time.
        filter.peak(hz, q, db)
    }
}

/** Remembers the last moments of a sound, to hear it a little later or at a changing pace. [most] is in sounds. */
internal class Late(most: Int) {
    private val size = Integer.highestOneBit(most + 8) * 2
    private val line = DoubleArray(size)
    private var at = 0

    fun put(x: Double) {
        at = (at + 1) and (size - 1)
        line[at] = x
    }

    /** The sound of [ago] sounds before the last one, also between two of them. */
    fun get(ago: Double): Double {
        val back = maxOf(ago, 1.0)
        val whole = back.toInt()
        val t = back - whole
        val m = size - 1
        val a = line[(at - whole + 1) and m]
        val b = line[(at - whole) and m]
        val c = line[(at - whole - 1) and m]
        val d = line[(at - whole - 2) and m]
        // A smooth curve through four points keeps the high notes that a straight line loses.
        val c1 = (c - a) / 2
        val c2 = a - 2.5 * b + 2 * c - d / 2
        val c3 = (d - a) / 2 + 1.5 * (b - c)
        return ((c3 * t + c2) * t + c1) * t + b
    }

    /** The same with a straight line: enough for echoes, and quicker. */
    fun near(ago: Double): Double {
        val whole = ago.toInt()
        val b = line[(at - whole) and (size - 1)]
        return b + (line[(at - whole - 1) and (size - 1)] - b) * (ago - whole)
    }

    fun clear() = line.fill(0.0)
}

/**
 * Keeps peaks under the ceiling. It hears each one 5 ms before it is played and turns down smoothly
 * in that time, so loud songs with strong effects neither crackle nor jump.
 */
private class Limiter(rate: Int) {
    val ahead = rate / 200
    private val late = Array(2) { DoubleArray(ahead) }
    private val release = 1 - exp(-1.0 / (rate * 0.12))
    private val turns = DoubleArray(ahead) { 1.0 }
    private var sum = ahead.toDouble()
    private var at = 0

    // The lowest gain of the last [ahead] sounds, kept as a line of candidates.
    private val low = DoubleArray(ahead + 1)
    private val due = LongArray(ahead + 1)
    private var first = 0
    private var count = 0
    private var time = 0L
    private var gain = 1.0

    fun run(l: DoubleArray, r: DoubleArray, n: Int) {
        val room = low.size
        for (k in 0 until n) {
            val peak = maxOf(abs(l[k]), abs(r[k]))
            val want = if (peak > CEILING) CEILING / peak else 1.0
            while (count > 0 && low[(first + count - 1) % room] >= want) count--
            val end = (first + count) % room
            low[end] = want
            due[end] = time + ahead
            count++
            if (due[first] <= time) {
                first = (first + 1) % room
                count--
            }
            time++
            gain = minOf(low[first], gain + (1 - gain) * release)
            sum += gain - turns[at]
            turns[at] = gain
            val now = (sum / ahead).coerceIn(0.0, 1.0)
            val a = late[0][at]
            val b = late[1][at]
            late[0][at] = l[k]
            late[1][at] = r[k]
            l[k] = (a * now).coerceIn(-CEILING, CEILING)
            r[k] = (b * now).coerceIn(-CEILING, CEILING)
            if (++at == ahead) {
                at = 0
                sum = turns.sum() // so rounding never adds up
            }
        }
    }

    fun clear() {
        for (side in late) side.fill(0.0)
        turns.fill(1.0)
        sum = ahead.toDouble()
        gain = 1.0
        count = 0
        at = 0
    }

    private companion object {
        const val CEILING = 0.97
    }
}

/**
 * Bass that small speakers can play too. It adds overtones of the deepest notes, and
 * the ear hears the note itself from them.
 */
private class Overtones(rate: Int) {
    private val low = Biquad(rate).lowpass(105.0)
    private val floor = Biquad(rate).highpass(115.0)
    private val top = Biquad(rate).lowpass(420.0)
    private val fall = exp(-1.0 / (rate * 0.06))
    private var loud = 0.0
    private val deep = DoubleArray(BLOCK)

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        for (k in 0 until n) deep[k] = (l[k] + r[k]) / 2
        low.run(deep, n, 0)
        for (k in 0 until n) {
            loud = maxOf(abs(deep[k]), loud * fall)
            // Works the same for quiet and for loud notes.
            val x = if (loud > 1e-4) deep[k] / loud else 0.0
            deep[k] = (0.75 * tanh(2.6 * x) + 0.55 * abs(x)) * loud
        }
        floor.run(deep, n, 0)
        top.run(deep, n, 0)
        var amount = from
        for (k in 0 until n) {
            amount += step
            l[k] += deep[k] * amount
            r[k] += deep[k] * amount
        }
    }

    fun clear() {
        low.clear(); floor.clear(); top.clear()
        loud = 0.0
    }
}

/** Spreads a song to the sides. Also gives songs without any stereo some, and adds nothing on a single speaker. */
private class Wide(rate: Int) {
    private class Pass(size: Int, private val g: Double) {
        private val line = DoubleArray(size)
        private var at = 0
        fun next(x: Double): Double {
            val held = line[at]
            val y = held - g * x
            line[at] = x + g * y
            if (++at == line.size) at = 0
            return y
        }
        fun clear() = line.fill(0.0)
    }

    private val passes = listOf(0.0031 to 0.6, 0.0073 to 0.55, 0.0127 to 0.5).map { (s, g) -> Pass((s * rate).toInt(), g) }
    private val floor = Biquad(rate).highpass(280.0)
    private val spread = DoubleArray(BLOCK)
    private val fill = 1 - exp(-1.0 / (rate * 0.012))
    /** It fills up softly: a sudden start would come back as a click. */
    private var feed = 0.0

    fun run(l: DoubleArray, r: DoubleArray, n: Int, from: Double, step: Double) {
        for (k in 0 until n) {
            feed += (1 - feed) * fill
            var x = (l[k] + r[k]) / 2 * feed * feed
            for (p in passes) x = p.next(x)
            spread[k] = x
        }
        floor.run(spread, n, 0)
        var wide = from
        for (k in 0 until n) {
            wide += step
            val mid = (l[k] + r[k]) / 2
            val side = (l[k] - r[k]) / 2 * (1 + wide * 0.9) + spread[k] * wide * 0.4
            l[k] = mid + side
            r[k] = mid - side
        }
    }

    fun clear() {
        for (p in passes) p.clear()
        floor.clear()
        feed = 0.0
    }
}

/** Sounds that are worked on together: less than a thousandth of a second. */
internal const val BLOCK = 32

/**
 * Applies [Fx] to stereo 16-bit sound (left, right, left…). It works on short blocks, and every change
 * fades in, so moving a slider or picking an effect never clicks. While nothing is on, songs pass untouched.
 */
class SoundShaper(rate: Int, /** Tells whether a song has no stereo at all, while the voice is being removed. */ onMono: (Boolean) -> Unit = {}) {
    private var fx = Fx()
    private var fresh = true

    // One slider each: where it is now, and how much it moves for each sound in this block.
    private val now = DoubleArray(PARTS)
    private val goal = DoubleArray(PARTS).also { it[GAIN] = 1.0 }
    private val step = DoubleArray(PARTS)

    private val rate = rate
    private val bands = Array(Fx.BANDS.size + 2) {
        when (it) {
            0 -> Band(62.0, 0.65, rate) // the bass slider: deep, but not the rumble below
            1 -> Band(290.0, 0.9, rate) // makes room for it, so voices stay clear
            else -> Band(Fx.BANDS[it - 2].toDouble(), 1.4, rate)
        }
    }
    private val voices = VoiceRemover(rate, onMono)
    private val spread by lazy(LazyThreadSafetyMode.NONE) { Wide(rate) }
    private val overtones by lazy(LazyThreadSafetyMode.NONE) { Overtones(rate) }
    private val tape by lazy(LazyThreadSafetyMode.NONE) { Tape(rate) }
    private val radio by lazy(LazyThreadSafetyMode.NONE) { OldRadio(rate) }
    private val water by lazy(LazyThreadSafetyMode.NONE) { Water(rate) }
    private val around by lazy(LazyThreadSafetyMode.NONE) { Around(rate) }
    private val room by lazy(LazyThreadSafetyMode.NONE) { Room(rate) }
    private val used = BooleanArray(PARTS)
    private var level = TARGET

    /** 0: the song as it is; 1: the shaped one, which comes a few milliseconds later. */
    private var mix = 0.0
    private var heard = 0
    private val limiter = Limiter(rate)

    private val sound = Array(2) { DoubleArray(BLOCK) }
    private val song = Array(2) { DoubleArray(BLOCK) }
    private val slow = exp(-1.0 / (rate * 3.0))
    /** The part of the way that sliders go in one block. */
    private val pace = 1 - exp(-BLOCK / (rate * 0.010))
    private val fade = 1.0 / (rate * 0.02)

    fun set(next: Fx) {
        if (next === fx && !fresh) return
        if (next != fx) {
            fx = next
            bands[0].goal = next.bass.toDouble()
            bands[1].goal = next.bass * -0.22
            for (i in next.eq.indices) bands[i + 2].goal = next.eq[i].toDouble()
            goal[GAIN] = 10.0.pow(-boost(next) * 0.6 / 20)
            goal[DEEP] = next.bass / 12.0
            goal[VOICE] = next.voice.toDouble()
            goal[WIDE] = next.wide.toDouble()
            goal[ROOM] = next.reverb.toDouble()
            goal[SPIN] = next.spin.toDouble()
            goal[EVEN] = if (next.even) 1.0 else 0.0
            goal[TAPE] = next.tape.toDouble()
            goal[RADIO] = next.radio.toDouble()
            goal[WATER] = next.water.toDouble()
        }
        if (fresh) {
            // A song starts with its sound; only changes fade.
            fresh = false
            goal.copyInto(now)
            for (b in bands) b.move(1.0)
            if (!next.isNeutral) mix = 1.0
            if (next.voice > 0) voices.startAtOnce()
        }
    }

    /** How much louder all boosts together make a usual song, in decibels. Bands that overlap add up. */
    private fun boost(fx: Fx): Double {
        if (fx.bass == 0f && fx.eq.all { it == 0f }) return 0.0
        val all = listOf(Biquad(rate).peak(62.0, 0.65, fx.bass.toDouble()), Biquad(rate).peak(290.0, 0.9, fx.bass * -0.22)) +
            fx.eq.mapIndexed { i, db -> Biquad(rate).peak(Fx.BANDS[i].toDouble(), 1.4, db.toDouble()) }
        var before = 0.0
        var after = 0.0
        var hz = 32.0
        while (hz < rate * 0.42) {
            // Songs have most of their power around 80 Hz, and less with every octave above.
            val usual = if (hz < 80) (hz / 80).pow(2) else 80 / hz
            before += usual
            after += usual * all.fold(1.0) { p, f -> p * f.power(hz) }
            hz *= 1.26
        }
        return maxOf(0.0, 10 * log10(after / before))
    }

    /** Nothing to do, and nothing still fading. */
    private fun settled(): Boolean {
        if (!fx.isNeutral) return false
        for (i in 0 until PARTS) if (now[i] != goal[i]) return false
        for (b in bands) if (b.works) return false
        return true
    }

    /** [size] counts both channels. */
    fun run(pcm: ShortArray, size: Int = pcm.size) {
        fresh = false
        var at = 0
        while (at + 2 <= size) {
            val calm = settled()
            if (calm && mix == 0.0) {
                if (heard > 0) rest()
                return
            }
            val n = minOf(BLOCK, (size - at) / 2)
            block(pcm, at, n, calm)
            at += n * 2
        }
    }

    /** Old sound must not be there the next time. */
    private fun rest() {
        heard = 0
        limiter.clear()
        for (p in 0 until PARTS) leave(p)
    }

    private fun leave(part: Int) {
        if (!used[part]) return
        used[part] = false
        when (part) {
            VOICE -> voices.clear()
            WIDE -> spread.clear()
            DEEP -> overtones.clear()
            TAPE -> tape.clear()
            RADIO -> radio.clear()
            WATER -> water.clear()
            SPIN -> around.clear()
            ROOM -> room.clear()
        }
    }

    /** Whether a part has work to do in this block. */
    private fun moves(part: Int): Boolean {
        val on = now[part] != 0.0 || goal[part] != 0.0
        if (on) used[part] = true else leave(part)
        return on
    }

    private fun block(pcm: ShortArray, at: Int, n: Int, calm: Boolean) {
        for (i in 0 until PARTS) {
            val far = goal[i] - now[i]
            // The last bit goes at once: it is too small to hear.
            val to = if (abs(far) < 0.0005) goal[i] else now[i] + far * pace
            step[i] = (to - now[i]) / n
        }
        val l = sound[0]
        val r = sound[1]
        for (k in 0 until n) {
            l[k] = pcm[at + 2 * k] / 32768.0
            r[k] = pcm[at + 2 * k + 1] / 32768.0
        }
        l.copyInto(song[0], 0, 0, n)
        r.copyInto(song[1], 0, 0, n)

        // The voice remover needs a moment to fill, and fades itself in and out.
        if (now[VOICE] != 0.0 || goal[VOICE] != 0.0 || voices.busy) {
            used[VOICE] = true
            voices.run(l, r, n, now[VOICE], goal[VOICE] != 0.0)
        } else leave(VOICE)
        val even = moves(EVEN)
        if (even) listen(n)
        if (moves(WIDE)) spread.run(l, r, n, now[WIDE], step[WIDE])
        if (moves(DEEP)) overtones.run(l, r, n, now[DEEP], step[DEEP])
        for (b in bands) if (b.works) {
            b.move(pace)
            b.filter.run(l, n, 0)
            b.filter.run(r, n, 1)
        }
        if (moves(TAPE)) tape.run(l, r, n, now[TAPE], step[TAPE])
        if (moves(RADIO)) radio.run(l, r, n, now[RADIO], step[RADIO])
        if (moves(WATER)) water.run(l, r, n, now[WATER], step[WATER])
        if (moves(SPIN)) around.run(l, r, n, now[SPIN], step[SPIN], fx.turn.toDouble())
        if (moves(ROOM)) room.run(l, r, n, now[ROOM], step[ROOM])

        val g = if (even) sqrt(TARGET / level).coerceIn(0.4, 2.0) else 1.0
        var gain = now[GAIN]
        var part = now[EVEN]
        for (k in 0 until n) {
            gain += step[GAIN]
            part += step[EVEN]
            val all = gain * (1 + (g - 1) * part)
            l[k] *= all
            r[k] *= all
        }
        limiter.run(l, r, n)

        // From the song to the shaped one once that has filled up, and back when everything is off.
        val up = if (calm) -fade else if (heard >= limiter.ahead) fade else 0.0
        if (heard < limiter.ahead) heard += n
        for (k in 0 until n) {
            if (up != 0.0) mix = (mix + up).coerceIn(0.0, 1.0)
            val a = song[0][k] + (l[k] - song[0][k]) * mix
            val b = song[1][k] + (r[k] - song[1][k]) * mix
            pcm[at + 2 * k] = round(a)
            pcm[at + 2 * k + 1] = round(b)
        }
        for (p in 0 until PARTS) now[p] = if (abs(goal[p] - now[p]) < 0.0005) goal[p] else now[p] + step[p] * n
    }

    private fun round(x: Double) = Math.round(x * 32768).coerceIn(-32768, 32767).toInt().toShort()

    /** Follows the loudness over seconds, and ignores silence. */
    private fun listen(n: Int) {
        for (k in 0 until n) {
            val power = (sound[0][k] * sound[0][k] + sound[1][k] * sound[1][k]) / 2
            if (power > 1e-6) level = level * slow + power * (1 - slow)
        }
    }

    private companion object {
        const val GAIN = 0
        const val VOICE = 1
        const val WIDE = 2
        const val ROOM = 3
        const val SPIN = 4
        const val EVEN = 5
        const val DEEP = 6
        const val TAPE = 7
        const val RADIO = 8
        const val WATER = 9
        const val PARTS = 10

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
