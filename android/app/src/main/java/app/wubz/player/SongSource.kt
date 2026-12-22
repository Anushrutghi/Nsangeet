package app.wubz.player

import java.io.IOException
import java.io.InterruptedIOException
import okhttp3.OkHttpClient

/**
 * Opens the audio for a song that has one main video and maybe some backups.
 * [resolve] turns a video id into a direct audio URL.
 */
class SongSource(
    private val client: OkHttpClient,
    private val chunk: Long = 512 * 1024,
    private val now: () -> Long = System::currentTimeMillis,
    private val resolve: (String) -> String,
) {
    private class Link(val videoId: String, val url: String, val at: Long)

    private val links = object : LinkedHashMap<String, Link>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, Link>) = size > 50
    }

    /** [videoIds] is comma separated, best first. */
    fun open(videoIds: String, position: Long): SongStream {
        val first = connect(videoIds, position)
        return SongStream(first, position) { at -> connect(videoIds, at) }
    }

    private fun connect(videoIds: String, position: Long): RangedStream {
        val known = synchronized(links) { links[videoIds] }
        if (known != null && now() - known.at < LINK_LIFE_MS) {
            try {
                return RangedStream(client, known.url, position, chunk)
            } catch (e: HttpStatusException) {
                // Expired, cut off, or the network changed: get a new link below.
            }
        }
        // Past the start, another upload would not line up with what was already heard.
        val candidates = if (position > 0 && known != null) listOf(known.videoId) else videoIds.split(",")
        var failure: Exception? = null
        for (id in candidates) {
            for (attempt in 1..LINK_ATTEMPTS) {
                try {
                    val url = resolve(id)
                    val stream = RangedStream(client, url, position, chunk)
                    synchronized(links) { links[videoIds] = Link(id, url, now()) }
                    return stream
                } catch (e: InterruptedIOException) {
                    throw e
                } catch (e: HttpStatusException) {
                    failure = e // This link is bad; the next one for the same video often works.
                } catch (e: Exception) {
                    failure = e
                    break // The video itself is unavailable.
                }
            }
        }
        throw IOException("No playable audio for $videoIds: ${failure?.message}", failure)
    }

    private companion object {
        const val LINK_LIFE_MS = 4 * 60 * 60 * 1000L
        const val LINK_ATTEMPTS = 5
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
