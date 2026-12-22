package app.wubz.player

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okhttp3.OkHttpClient

enum class Quality(val label: String) { Low("Low"), Normal("Normal"), Best("Best") }

/** No upload of this song can be played, so trying again won't help. */
class SongUnavailableException(message: String, cause: Throwable?) : IOException(message, cause)

/** True when the phone's connection is the problem, not the song. */
fun Throwable.isOffline() = generateSequence(this) { it.cause }.take(10).any {
    it is UnknownHostException || it is ConnectException || it is SocketTimeoutException || it is SocketException
}

/** Remembers which upload a song was loaded from, so saved parts are only ever joined with the same file. */
interface Pins {
    fun get(key: String): Pin?
    fun set(key: String, pin: Pin?)

    data class Pin(val videoId: String, val total: Long)

    class InMemory : Pins {
        private val map = java.util.concurrent.ConcurrentHashMap<String, Pin>()
        override fun get(key: String) = map[key]
        override fun set(key: String, pin: Pin?) {
            if (pin == null) map.remove(key) else map[key] = pin
        }
    }
}

/**
 * Opens the audio for a song that has one main video and maybe some backups.
 * [resolve] turns a video id into a direct audio URL.
 */
class SongSource(
    private val client: OkHttpClient,
    private val pins: Pins = Pins.InMemory(),
    private val chunk: Long = 512 * 1024,
    private val now: () -> Long = System::currentTimeMillis,
    private val resolve: (String, Quality) -> String,
) {
    private class Link(val url: String, val at: Long)

    private val links = object : LinkedHashMap<String, Link>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, Link>) = size > 50
    }

    /** [videoIds] is comma separated, best first. */
    fun open(videoIds: String, position: Long, quality: Quality = Quality.Normal): SongStream {
        val first = connect(videoIds, position, quality)
        return SongStream(first, position) { at -> connect(videoIds, at, quality) }
    }

    private fun connect(videoIds: String, position: Long, quality: Quality): RangedStream {
        val key = key(videoIds, quality)
        // Past the start, only the same file lines up with what was already loaded.
        val pin = if (position > 0) pins.get(key) else null
        val known = synchronized(links) { links[key] }
        if (known != null && now() - known.at < LINK_LIFE_MS) {
            try {
                return RangedStream(client, known.url, position, chunk).checked(pin)
            } catch (e: HttpStatusException) {
                // Expired, cut off, or the network changed: get a new link below.
            }
        }
        val candidates = if (pin != null) listOf(pin.videoId) else videoIds.split(",")
        var failure: Exception? = null
        for (id in candidates) {
            for (attempt in 1..LINK_ATTEMPTS) {
                try {
                    val url = resolve(id, quality)
                    val stream = RangedStream(client, url, position, chunk).checked(pin)
                    synchronized(links) { links[key] = Link(url, now()) }
                    if (pin == null) pins.set(key, Pins.Pin(id, stream.total))
                    return stream
                } catch (e: HttpStatusException) {
                    failure = e // This link is bad; the next one for the same video often works.
                } catch (e: Exception) {
                    if (e.isOffline() || e is InterruptedIOException) throw e
                    failure = e
                    break // The video itself is unavailable.
                }
            }
        }
        throw SongUnavailableException("No playable audio for $videoIds: ${failure?.message}", failure)
    }

    private fun RangedStream.checked(pin: Pins.Pin?): RangedStream {
        if (pin == null || pin.total == total) return this
        close()
        throw IOException("The audio file changed")
    }

    companion object {
        private const val LINK_LIFE_MS = 4 * 60 * 60 * 1000L
        private const val LINK_ATTEMPTS = 5

        /** Names one file: the same song in another quality is another file. */
        fun key(videoIds: String, quality: Quality) = "$videoIds|${quality.name}"
    }
}

/**
 * One song's bytes. Some YouTube links stop (403) after the first megabyte;
 * when that happens this carries on from the same byte with a new link.
 */
class SongStream(
    private var stream: RangedStream,
    private var position: Long,
    private val reconnect: (Long) -> RangedStream,
) {
    val total = stream.total

    fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = try {
            stream.read(buffer, offset, length)
        } catch (e: HttpStatusException) {
            stream.close()
            stream = reconnect(position)
            if (stream.total != total) throw IOException("The audio file changed while playing")
            stream.read(buffer, offset, length)
        }
        if (n > 0) position += n
        return n
    }

    fun close() = stream.close()
}
