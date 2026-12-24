package app.wubz.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The rising whoosh before a drop and the deep boom on it. Made here, not recorded. */
class DropSounds {
    private val rise = track(1.8) { t, noise ->
        val k = t / 1.8
        (noise * 0.22 + sin(2 * PI * (180 * t + 260 * t * t)) * 0.12) * k.pow(2.2)
    }
    private val boom = track(1.1) { t, _ ->
        sin(2 * PI * (38 * t + 95 * (1 - exp(-t * 14)) / 14)) * exp(-t * 3.4) * 0.8
    }

    fun rise() = play(rise)
    fun boom() = play(boom)

    fun release() {
        rise.release()
        boom.release()
    }

    private fun play(track: AudioTrack) {
        if (track.state != AudioTrack.STATE_INITIALIZED) return
        // The phone can take a sound away at any time; the music matters more.
        runCatching {
            track.stop()
            track.reloadStaticData()
            track.play()
        }
    }

    private fun track(seconds: Double, wave: (Double, Double) -> Double): AudioTrack {
        val random = Random(7)
        var soft = 0.0
        val pcm = ShortArray((RATE * seconds).toInt()) { i ->
            soft += (random.nextDouble(-1.0, 1.0) - soft) * 0.35
            (wave(i / RATE.toDouble(), soft) * 32767).toInt().coerceIn(-32768, 32767).toShort()
        }
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build().apply { write(pcm, 0, pcm.size) }
    }

    private companion object {
        const val RATE = 44100
    }
}
