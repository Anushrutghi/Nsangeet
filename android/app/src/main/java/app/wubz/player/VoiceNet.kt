package app.wubz.player

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.exp

/** Shares work between a few threads, the calling one included. */
internal class Crew(private val size: Int, private val onStart: () -> Unit = {}) {
    private val others: ExecutorService? = if (size > 1) Executors.newFixedThreadPool(size - 1) { r ->
        Thread({ onStart(); r.run() }, "voice").apply { isDaemon = true }
    } else null

    /** Does [job] for 0 until [n], and waits until all are done. */
    fun each(n: Int, job: (Int) -> Unit) {
        val next = AtomicInteger()
        val all = Runnable {
            while (true) {
                val i = next.getAndIncrement()
                if (i >= n) break
                job(i)
            }
        }
        val rest: List<Future<*>> = others?.let { o -> List(minOf(size, n) - 1) { o.submit(all) } }.orEmpty()
        all.run()
        rest.forEach { it.get() }
    }

    fun release() { others?.shutdownNow() }
}

/**
 * Knows voices by their sound: the voice half of Spleeter (Deezer, MIT licence), a network that was trained on songs
 * whose singer was recorded apart. It looks at a picture of the sound, [WIDTH] pitches wide and some moments high,
 * and tells for each point how much of it is voice. The numbers it learned come from `scripts/build-voice.py`.
 */
internal class VoiceNet(data: ByteArray, private val crew: Crew) {
    /** [weights] holds one row for each thing that comes out, in steps of [scale]. */
    private class Layer(val from: Int, val to: Int, val weights: ByteArray, val scale: FloatArray, val bias: FloatArray, val gain: FloatArray?, val shift: FloatArray?)

    private val down: List<Layer>
    private val up: List<Layer>
    private val last: Layer

    init {
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val name = ByteArray(8).also { if (data.size > 8) b.get(it) }
        if (String(name, Charsets.US_ASCII) != "WUBZVOX1") throw IOException("Not a voice file")
        fun floats(n: Int) = FloatArray(n) { b.getFloat() }
        fun layer(from: Int, to: Int, points: Int, more: Boolean): Layer {
            val scale = floats(to)
            val bias = floats(to)
            val gain = if (more) floats(to) else null
            val shift = if (more) floats(to) else null
            return Layer(from, to, ByteArray(from * to * points).also { b.get(it) }, scale, bias, gain, shift)
        }
        down = List(6) { layer(SIZES[it], SIZES[it + 1], 25, it < 5) }
        up = List(6) { i ->
            val to = if (i == 5) 1 else SIZES[5 - i]
            val from = if (i == 0) 512 else SIZES[6 - i] * 2
            layer(from, to, 25, true).let { l ->
                // All inputs of one point next to each other: that is the order in which they are added up.
                val turned = ByteArray(l.weights.size)
                for (o in 0 until to) for (f in 0 until from) for (k in 0 until 25) turned[(o * 25 + k) * from + f] = l.weights[(o * from + f) * 25 + k]
                Layer(from, to, turned, l.scale, l.bias, l.gain, l.shift)
            }
        }
        last = layer(1, 2, 16, false)
        if (b.hasRemaining()) throw IOException("Not a voice file")
    }

    /**
     * [sound] has the strength of every pitch: the left ear and then the right, each [height] moments of [WIDTH].
     * [height] is a multiple of 64. Returns the part that is voice, from 0 to 1, in the same order.
     */
    fun run(sound: FloatArray, height: Int): FloatArray {
        require(height % 64 == 0 && sound.size == 2 * height * WIDTH)
        val kept = ArrayList<FloatArray>(6)
        var x = sound
        var h = height
        var w = WIDTH
        for (l in down) {
            val y = shrink(l, x, h, w)
            h /= 2
            w /= 2
            kept += y
            if (l.gain != null) {
                val plane = h * w
                x = FloatArray(y.size)
                val to = x
                crew.each(l.to) { o ->
                    val g = l.gain[o]
                    val s = l.shift!![o]
                    for (i in o * plane until (o + 1) * plane) {
                        val v = y[i] * g + s
                        to[i] = if (v < 0) v * 0.2f else v
                    }
                }
            }
        }
        x = kept[5]
        for ((i, l) in up.withIndex()) {
            x = grow(l, if (i == 0) listOf(x) else listOf(kept[5 - i], x), h, w)
            h *= 2
            w *= 2
        }
        return finish(x, h, w)
    }

    /** Each point of the result sees 5 × 5 points, and the result is half as wide and high. */
    private fun shrink(l: Layer, x: FloatArray, h: Int, w: Int): FloatArray {
        val oh = h / 2
        val ow = w / 2
        val out = FloatArray(l.to * oh * ow)
        val rows = minOf(oh, maxOf(1, BATCH / ow))
        val seen = l.from * 25
        crew.each((oh + rows - 1) / rows) { part ->
            val top = part * rows
            val high = minOf(rows, oh - top)
            val n = high * ow
            // What is seen, laid out so that one weight belongs to one row.
            val p = FloatArray(seen * n)
            for (c in 0 until l.from) for (ky in 0 until 5) for (r in 0 until high) {
                val y = 2 * (top + r) + ky - 1
                if (y < 0 || y >= h) continue
                val line = (c * h + y) * w
                for (kx in 0 until 5) {
                    val at = (c * 25 + ky * 5 + kx) * n + r * ow
                    val first = if (kx == 0) 1 else 0
                    val end = minOf(ow, (w - kx + 2) / 2)
                    for (i in first until end) p[at + i] = x[line + 2 * i + kx - 1]
                }
            }
            val sums = FloatArray(l.to * n)
            var k = 0
            while (k < seen) {
                val end = minOf(k + TILE, seen)
                for (o in 0 until l.to) add(sums, o * n, n, p, k, end, l.weights, o * seen)
                k = end
            }
            for (o in 0 until l.to) {
                val at = (o * oh + top) * ow
                for (i in 0 until n) out[at + i] = sums[o * n + i] * l.scale[o] + l.bias[o]
            }
        }
        return out
    }

    /** The way back: each point spreads over 5 × 5 points of a result that is twice as wide and high. */
    private fun grow(l: Layer, parts: List<FloatArray>, h: Int, w: Int): FloatArray {
        val oh = h * 2
        val ow = w * 2
        val each = l.from / parts.size
        val out = FloatArray(l.to * oh * ow)
        val rows = minOf(h, maxOf(1, BATCH / w))
        crew.each(l.to) { o ->
            val sums = FloatArray(25 * rows * w)
            val p = FloatArray(l.from * rows * w)
            val plane = o * oh * ow
            var top = 0
            while (top < h) {
                val high = minOf(rows, h - top)
                val n = high * w
                for (c in 0 until l.from) System.arraycopy(parts[c / each], (c % each * h + top) * w, p, c * n, n)
                sums.fill(0f)
                var k = 0
                while (k < l.from) {
                    val end = minOf(k + TILE, l.from)
                    for (s in 0 until 25) add(sums, s * n, n, p, k, end, l.weights, (o * 25 + s) * l.from)
                    k = end
                }
                for (ky in 0 until 5) for (r in 0 until high) {
                    val y = 2 * (top + r) + ky - 1
                    if (y < 0 || y >= oh) continue
                    val line = plane + y * ow
                    for (kx in 0 until 5) {
                        val at = (ky * 5 + kx) * n + r * w
                        val first = if (kx == 0) 1 else 0
                        val end = minOf(w, (ow - kx + 2) / 2)
                        for (i in first until end) out[line + 2 * i + kx - 1] += sums[at + i]
                    }
                }
                top += high
            }
            val scale = l.scale[o]
            val bias = l.bias[o]
            val g = l.gain!![o]
            val s = l.shift!![o]
            for (i in plane until plane + oh * ow) {
                val v = out[i] * scale + bias
                out[i] = (if (v < 0) 0f else v) * g + s
            }
        }
        return out
    }

    /** One last look at 4 × 4 points with gaps between them, for each ear. */
    private fun finish(x: FloatArray, h: Int, w: Int): FloatArray {
        val out = FloatArray(2 * h * w)
        crew.each(2 * h) { row ->
            val o = row / h
            val y = row % h
            val at = row * w
            for (k in 0 until 16) {
                val iy = y + k / 4 * 2 - 3
                if (iy < 0 || iy >= h) continue
                val move = k % 4 * 2 - 3
                val weight = last.weights[o * 16 + k] * last.scale[o]
                val line = iy * w + move
                for (i in maxOf(0, -move) until minOf(w, w - move)) out[at + i] += x[line + i] * weight
            }
            for (i in at until at + w) out[i] = 1 / (1 + exp(-(out[i] + last.bias[o])))
        }
        return out
    }

    /** Adds rows [k] until [end] of [p] to one row of [to], each times its weight. Nearly all the time goes here. */
    private fun add(to: FloatArray, at: Int, n: Int, p: FloatArray, k: Int, end: Int, weights: ByteArray, from: Int) {
        var i = k
        while (i + 4 <= end) {
            val a = weights[from + i].toFloat()
            val b = weights[from + i + 1].toFloat()
            val c = weights[from + i + 2].toFloat()
            val d = weights[from + i + 3].toFloat()
            val pa = i * n
            val pb = pa + n
            val pc = pb + n
            val pd = pc + n
            for (j in 0 until n) to[at + j] += p[pa + j] * a + p[pb + j] * b + p[pc + j] * c + p[pd + j] * d
            i += 4
        }
        while (i < end) {
            val a = weights[from + i].toFloat()
            val pa = i * n
            for (j in 0 until n) to[at + j] += p[pa + j] * a
            i++
        }
    }

    companion object {
        /** Pitches from 0 to 11 kHz. */
        const val WIDTH = 1024
        private val SIZES = intArrayOf(2, 16, 32, 64, 128, 256, 512)
        /** Points that are worked out together, and rows that fit in the fastest memory at once. */
        private const val BATCH = 128
        private const val TILE = 64
    }
}
