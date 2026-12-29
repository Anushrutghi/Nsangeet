package app.wubz.player

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Where the voice is in one song: for every moment and pitch, how much of the sound is voice. It is filled piece by
 * piece while the song plays, and read by the thread that plays it.
 */
class VoiceMap {
    private val pieces = ConcurrentHashMap<Int, ByteArray>()

    fun has(piece: Int) = pieces.containsKey(piece)

    /** [part] has [PIECE] moments of [WIDTH] pitches. */
    fun put(piece: Int, part: ByteArray) {
        pieces[piece] = part
        // An hour-long mix would fill the memory.
        if (pieces.size > MOST) pieces.keys.filter { it < piece - MOST / 2 || it > piece + MOST / 2 }.forEach(pieces::remove)
    }

    /** Writes the voice part of every pitch at this time into [to]. False when it isn't known (yet). */
    fun read(seconds: Double, to: FloatArray): Boolean {
        val at = maxOf(0.0, seconds * MOMENTS)
        val first = at.toInt()
        val t = (at - first).toFloat()
        val a = pieces[first / PIECE] ?: return false
        val b = pieces[(first + 1) / PIECE] ?: return false
        val i = first % PIECE * WIDTH
        val j = (first + 1) % PIECE * WIDTH
        for (k in 0 until WIDTH) to[k] = ((a[i + k].toInt() and 255) * (1 - t) + (b[j + k].toInt() and 255) * t) / 255
        return true
    }

    companion object {
        /** Sounds per second, and from one moment to the next, that the network was trained with. */
        const val RATE = 44100
        const val STEP = 1024
        const val MOMENTS = RATE.toDouble() / STEP
        const val PIECE = 224
        const val WIDTH = 512
        /** From one pitch to the next, in hertz. */
        const val PITCH = RATE / 2048.0
        private const val MOST = 160
    }
}

/** Makes the pieces of a [VoiceMap] from sound. */
internal class VoiceFinder(private val net: VoiceNet) {
    private val fourier = Fourier(SIZE)
    private val window = DoubleArray(SIZE) { 0.5 - 0.5 * cos(2 * PI * it / SIZE) }
    private val re = DoubleArray(SIZE)
    private val im = DoubleArray(SIZE)

    /** [l] and [r] are [SOUNDS] long and start [BEFORE] sounds before the piece does. */
    fun piece(l: FloatArray, r: FloatArray): ByteArray {
        val w = VoiceNet.WIDTH
        val loud = FloatArray(2 * HEIGHT * w)
        for (m in 0 until HEIGHT) {
            val from = m * VoiceMap.STEP
            for (i in 0 until SIZE) {
                re[i] = l[from + i] * window[i]
                im[i] = r[from + i] * window[i]
            }
            fourier.run(re, im)
            for (i in 0 until w) {
                val j = (SIZE - i) and (SIZE - 1)
                val lr = (re[i] + re[j]) / 2
                val li = (im[i] - im[j]) / 2
                val rr = (im[i] + im[j]) / 2
                val ri = (re[j] - re[i]) / 2
                loud[m * w + i] = sqrt(lr * lr + li * li).toFloat()
                loud[(HEIGHT + m) * w + i] = sqrt(rr * rr + ri * ri).toFloat()
            }
        }
        val voice = net.run(loud, HEIGHT)
        val out = ByteArray(VoiceMap.PIECE * VoiceMap.WIDTH)
        val line = FloatArray(w)
        for (m in 0 until VoiceMap.PIECE) {
            val a = (m + EDGE) * w
            val b = a + HEIGHT * w
            // Both ears together: singers are nearly always in both.
            for (i in 0 until w) line[i] = (voice[a + i] * loud[a + i] + voice[b + i] * loud[b + i]) / (loud[a + i] + loud[b + i] + 1e-9f)
            for (k in 0 until VoiceMap.WIDTH) {
                val v = line[2 * k] * 0.5f + line[maxOf(0, 2 * k - 1)] * 0.25f + line[2 * k + 1] * 0.25f
                out[m * VoiceMap.WIDTH + k] = (v * 255 + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    companion object {
        private const val SIZE = 4096
        /** The network looks at some more on both sides of a piece, to know what goes on there. */
        private const val HEIGHT = 256
        private const val EDGE = (HEIGHT - VoiceMap.PIECE) / 2
        const val SOUNDS = (HEIGHT - 1) * VoiceMap.STEP + SIZE
        const val BEFORE = EDGE * VoiceMap.STEP + SIZE / 2
    }
}
