package app.wubz.player

import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val pictures by lazy { SongSource(YouTube.client) { id, _ -> YouTube.videoUrl(id) } }

/** Finds a video's address before it is needed, which is the slow part of starting it. */
private fun lookUp(id: String) { runCatching { pictures.open(id, 0).close() } }

/**
 * The song's video. Only the picture: the sound stays with [PlaybackService], so it
 * carries on when the screen goes off, and this follows its place in the song.
 * [onReady] and [onFail] tell for which song, by its id.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPane(model: AppModel, song: Song, next: Song?, onReady: (String?) -> Unit, onFail: (String?) -> Unit) {
    val context = LocalContext.current
    var shape by remember { mutableFloatStateOf(16f / 9f) }
    val player = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { SongDataSource(pictures, Quality.Normal) }))
            .build().apply { trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build() }
    }
    val ready by rememberUpdatedState(onReady)
    val fail by rememberUpdatedState(onFail)
    DisposableEffect(player) {
        val events = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { if (size.height > 0) shape = size.width * size.pixelWidthHeightRatio / size.height }
            override fun onRenderedFirstFrame() { ready(player.currentMediaItem?.mediaId) }
            override fun onPlayerError(error: PlaybackException) { fail(player.currentMediaItem?.mediaId) }
        }
        player.addListener(events)
        onDispose {
            ready(null)
            player.release()
        }
    }
    LaunchedEffect(player, song.id) {
        ready(null)
        fail(null)
        player.stop()
        // Skipping through songs needs no video of each.
        delay(250)
        val item = MediaItem.Builder().setMediaId(song.id).setUri(Uri.parse("wubz://song/${song.videoIds[0]}")).build()
        player.setMediaItem(item, ((model.partStart() + model.position()) * 1000).toLong())
        player.prepare()
        while (true) {
            val at = ((model.partStart() + model.position()) * 1000).toLong()
            player.playWhenReady = model.playing && !model.loading
            val speed = model.settings.speed
            if (player.playbackParameters.speed != speed) player.playbackParameters = PlaybackParameters(speed)
            if (player.playbackState == Player.STATE_READY && abs(player.currentPosition - at) > 400) player.seekTo(at + 100)
            delay(500)
        }
    }
    LaunchedEffect(next?.id) {
        delay(3_000)
        next?.let { withContext(Dispatchers.IO) { lookUp(it.videoIds[0]) } }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(shape.coerceIn(0.6f, 2.4f)).clip(Wubz.Corner).background(Color.Black)) {
        AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize())
    }
}
