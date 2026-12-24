package app.wubz.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Changes the speed and pitch of stereo 16-bit sound. Speed alone is changed by joining pieces of about 80 ms where
 * they fit best, which is right for music; pitch by playing faster or slower through a clean filter.
 * Android's own way is made for speech, and makes songs rough.
 */
class Tempo(private val rate: Int) {
    /** Frames of left and right, taken from the front and added at the end. */
    private class Line {
        var data = FloatArray(16384)
        var from = 0
        var size = 0

        fun room(frames: Int) {
            if ((from + size + frames) * 2 <= data.size) return
            val to = if ((size + frames) * 2 > data.size) FloatArray((size + frames) * 3) else data
            data.copyInto(to, 0, from * 2, (from + size) * 2)
            data = to
            from = 0
        }

        fun add(l: Float, r: Float) {
            val i = (from + size) * 2
            data[i] = l
            data[i + 1] = r
            size++
        }

        fun drop(frames: Int) {
            from += frames
            size -= frames
        }

        fun clear() {
            from = 0
            size = 0
        }
    }

    private var stretch = 1.0
    private var ratio = 1.0
    private val coming = Line()
    private val joined = Line()

    // ---------- speed ----------

    private var piece = 0
    private var seek = 0
    private val overlap = rate * 12 / 1000
    private val tail = FloatArray(overlap * 2)
    private var hasTail = false
    private var skip = 0.0

    // ---------- pitch ----------

    private val table = FloatArray((PHASES + 1) * TAPS)
    private var place = 0.0
    private var started = false

    private var out = ShortArray(8192)
    private var made = 0

    /** Call it at the start and after [end]. What was heard before stays, so that a change has no gap. */
    fun set(speed: Double, pitch: Double) {
        ratio = pitch
        stretch = speed / pitch
        if (abs(stretch - 1) < 1e-4) stretch = 1.0
        val slow = ((stretch - 0.5) / 1.5).coerceIn(0.0, 1.0) // long pieces when slowed down, shorter when faster
        piece = (rate * (0.090 - 0.040 * slow)).toInt()
        seek = (rate * (0.022 - 0.006 * slow)).toInt()
        // A filter that lets nothing through that the new pitch would fold back as a false tone.
        val edge = 0.95 * minOf(1.0, 1 / ratio)
        for (p in 0..PHASES) {
            var sum = 0.0
            val row = DoubleArray(TAPS) { t ->
                val x = t - (TAPS / 2 - 1) - p.toDouble() / PHASES
                val w = x / (TAPS / 2)
                val window = if (abs(w) >= 1) 0.0 else 0.35875 + 0.48829 * cos(PI * w) + 0.14128 * cos(2 * PI * w) + 0.01168 * cos(3 * PI * w)
                (if (abs(x) < 1e-9) edge else sin(PI * edge * x) / (PI * x)) * window
            }
            for (v in row) sum += v
            for (t in 0 until TAPS) table[p * TAPS + t] = (row[t] / sum).toFloat()
        }
    }

    fun clear() {
        coming.clear()
        joined.clear()
        hasTail = false
        skip = 0.0
        place = 0.0
        started = false
        made = 0
    }

    /** [size] counts both channels. Read the result with [take]. */
    fun put(pcm: ShortArray, size: Int) {
        val to = if (stretch == 1.0) joined else coming
        if (to === joined) begin(pcm, size)
        to.room(size / 2)
        for (i in 0 until size / 2) to.add(pcm[i * 2].toFloat(), pcm[i * 2 + 1].toFloat())
        if (to === coming) join()
        pitch(joined.size)
    }

    /** The song, or this speed, ends here: gives out what is left. */
    fun end() {
        if (stretch != 1.0) {
            if (hasTail) {
                if (coming.size > overlap) {
                    val at = fit(minOf(seek, coming.size - overlap))
                    blend(at)
                    copy(at + overlap, coming.size - at - overlap)
                } else {
                    joined.room(overlap)
                    for (i in 0 until overlap) joined.add(tail[i * 2], tail[i * 2 + 1])
                }
            } else copy(0, coming.size)
            coming.clear()
            hasTail = false
            skip = 0.0
        }
        if (joined.size < TAPS) return
        // The filter looks ahead. What comes next isn't here yet, so it sees the last moments turned around.
        val real = joined.size
        val ahead = TAPS / 2
        joined.room(ahead)
        for (i in 1..ahead) {
            val j = (joined.from + real - 1 - i) * 2
            joined.add(joined.data[j], joined.data[j + 1])
        }
        pitch(joined.size)
        // The next part starts right after the last real sound.
        val left = joined.size - ahead
        val keep = TAPS / 2 - 1
        joined.size = left
        if (left > keep) joined.drop(left - keep)
        place = 0.0
    }

    /** Moves everything that is ready into [to] and returns how much that is. */
    fun take(to: (ShortArray, Int) -> Unit): Int {
        val n = made
        if (n > 0) to(out, n)
        made = 0
        return n
    }

    val waiting get() = made

    private fun join() {
        while (true) {
            // In sounds that were skipped but not all here yet.
            val jump = minOf(skip.toInt(), coming.size)
            coming.drop(jump)
            skip -= jump
            if (skip >= 1 || coming.size < piece + seek) return
            val at = if (hasTail) fit(seek) else 0
            if (hasTail) {
                blend(at)
                copy(at + overlap, piece - 2 * overlap)
            } else copy(at, piece - overlap)
            val from = (coming.from + at + piece - overlap) * 2
            coming.data.copyInto(tail, 0, from, from + overlap * 2)
            hasTail = true
            skip += stretch * (piece - overlap)
        }
    }

    /** Where the next piece continues the last one best: first roughly, then exactly. */
    private fun fit(most: Int): Int {
        var best = 0
        var top = -Double.MAX_VALUE
        for (at in 0 until most step 4) likeness(at, 4).let { if (it > top) { top = it; best = at } }
        top = -Double.MAX_VALUE
        val middle = best
        for (at in maxOf(0, middle - 4)..minOf(most, middle + 4)) {
            if (at + overlap > coming.size) break
            likeness(at, 2).let { if (it > top) { top = it; best = at } }
        }
        return best
    }

    private fun likeness(at: Int, step: Int): Double {
        val data = coming.data
        val from = (coming.from + at) * 2
        var both = 0.0
        var power = 1.0
        var i = 0
        while (i < overlap) {
            val x = data[from + i * 2] + data[from + i * 2 + 1]
            both += x * (tail[i * 2] + tail[i * 2 + 1])
            power += x * x
            i += step
        }
        return both / sqrt(power)
    }

    private fun blend(at: Int) {
        val data = coming.data
        val from = (coming.from + at) * 2
        begin(tail[0], tail[1])
        joined.room(overlap)
        for (i in 0 until overlap) {
            val k = (i + 0.5f) / overlap
            joined.add(tail[i * 2] + (data[from + i * 2] - tail[i * 2]) * k, tail[i * 2 + 1] + (data[from + i * 2 + 1] - tail[i * 2 + 1]) * k)
        }
    }

    private fun copy(at: Int, frames: Int) {
        if (frames <= 0) return
        val from = (coming.from + at) * 2
        begin(coming.data[from], coming.data[from + 1])
        joined.room(frames)
        for (i in 0 until frames) joined.add(coming.data[from + i * 2], coming.data[from + i * 2 + 1])
    }

    private fun begin(pcm: ShortArray, size: Int) { if (size >= 2) begin(pcm[0].toFloat(), pcm[1].toFloat()) }

    /** The filter also looks back, so the first sound is given a past. */
    private fun begin(l: Float, r: Float) {
        if (started) return
        started = true
        joined.room(TAPS)
        repeat(TAPS / 2 - 1) { joined.add(l, r) }
    }

    private fun pitch(size: Int) {
        val need = ((size / ratio).toInt() + 2) * 2
        if (out.size < made + need) out = out.copyOf((made + need) * 2)
        if (ratio == 1.0) {
            // Only the speed changed: sounds pass as they are, in step with the filter's place.
            val from = TAPS / 2 - 1
            var i = 0
            while (i + TAPS <= size) {
                val j = (joined.from + i + from) * 2
                out[made++] = whole(joined.data[j])
                out[made++] = whole(joined.data[j + 1])
                i++
            }
            joined.drop(i)
            return
        }
        val data = joined.data
        while (place.toInt() + TAPS <= size) {
            val at = place.toInt()
            val exact = (place - at) * PHASES
            val p = exact.toInt()
            val t = (exact - p).toFloat()
            var l = 0f
            var r = 0f
            var j = (joined.from + at) * 2
            var c = p * TAPS
            for (i in 0 until TAPS) {
                val w = table[c] + (table[c + TAPS] - table[c]) * t
                l += data[j] * w
                r += data[j + 1] * w
                j += 2
                c++
            }
            out[made++] = whole(l)
            out[made++] = whole(r)
            place += ratio
        }
        val done = minOf(place.toInt(), joined.size)
        joined.drop(done)
        place -= done
    }

    private fun whole(x: Float) = Math.round(x).coerceIn(-32768, 32767).toShort()

    private companion object {
        const val TAPS = 48
        const val PHASES = 256
    }
}
