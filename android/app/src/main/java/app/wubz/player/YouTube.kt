package app.wubz.player

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

object YouTube {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    init {
        NewPipe.init(HttpDownloader(client))
    }

    /** The best direct audio link for a video. Blocks: call it off the main thread. */
    fun audioUrl(videoId: String): String {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val streams = info.audioStreams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
        }
        // M4A plays on every phone, so take it before Opus.
        val best = streams.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
            ?: streams.maxByOrNull { it.averageBitrate }
            ?: throw IOException("No audio in $videoId")
        return best.content
    }

    /** Songs on YouTube Music. Blocks: call it off the main thread. */
    fun search(query: String): List<Song> {
        val search = ServiceList.YouTube.getSearchExtractor(query, listOf("music_songs"), "")
        search.fetchPage()
        return search.initialPage.items.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
            val id = VIDEO_ID.find(item.url)?.groupValues?.get(1) ?: return@mapNotNull null
            Song(
                id = "yt-$id",
                title = item.name,
                artist = item.uploaderName.orEmpty(),
                lang = "",
                videoIds = listOf(id),
                duration = item.duration.toInt().coerceAtLeast(0),
                // The address says which size to send.
                art = item.thumbnails.lastOrNull()?.url?.replace(COVER_SIZE, "=w544-h544"),
            )
        }.distinctBy { it.id }
    }

    private val VIDEO_ID = Regex("""[?&]v=([\w-]{11})""")
    private val COVER_SIZE = Regex("""=w\d+-h\d+""")
}

private class HttpDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .header("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { r ->
            return Response(r.code, r.message, r.headers.toMultimap(), r.body!!.string(), r.request.url.toString())
        }
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}
