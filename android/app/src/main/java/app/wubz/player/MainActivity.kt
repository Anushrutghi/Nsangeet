package app.wubz.player

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/** Playback test screen: three catalog songs, one per language. Replaced once playback is proven. */
class MainActivity : ComponentActivity() {
    private var pending: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var title by mutableStateOf("")
    private var status by mutableStateOf("")
    private var playing by mutableStateOf(false)

    private val songs = listOf(
        song("sS1GinUOebo,IvsbH6CsP4Y,avfasZGs0wg", "Komal Tyo Timro", "Sabin Rai"),
        song("81qmmlsIE3k", "Tum Hi Ho", "Arijit Singh"),
        song("fHI8X4OXluQ", "Blinding Lights", "The Weeknd"),
    )

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = show(player)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Column(
                Modifier.fillMaxSize().background(Color(0xFF0B0A0C)).padding(24.dp),
                Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                Text("WUBZ playback test", color = Color.White, fontSize = 22.sp)
                Text(title, color = Color.White)
                Text(status, color = Color(0xFFACA5B1))
                Button(onClick = ::toggle, enabled = controller != null) { Text(if (playing) "Pause" else "Play") }
                Button(onClick = { controller?.seekToNextMediaItem() }, enabled = controller != null) { Text("Next") }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val future = MediaController.Builder(
            this, SessionToken(this, ComponentName(this, PlaybackService::class.java)),
        ).buildAsync()
        pending = future
        future.addListener({
            if (pending !== future || future.isCancelled) return@addListener
            runCatching { future.get() }
                .onSuccess {
                    it.addListener(listener)
                    controller = it
                    show(it)
                }
                .onFailure { status = "Could not start the player: ${it.message}" }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controller = null
        pending?.let(MediaController::releaseFuture)
        pending = null
        super.onStop()
    }

    private fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) return c.pause()
        if (c.mediaItemCount == 0) c.setMediaItems(songs)
        c.prepare()
        c.play()
    }

    private fun show(player: Player) {
        playing = player.isPlaying
        title = player.mediaMetadata.title?.toString().orEmpty()
        val error = player.playerError
        status = when {
            error != null -> "Error: ${error.cause?.message ?: error.message}"
            player.playbackState == Player.STATE_BUFFERING -> "Loading"
            player.isPlaying -> "Playing. Lock the phone now."
            else -> "Ready"
        }
    }

    private fun song(ids: String, title: String, artist: String) = MediaItem.Builder()
        .setMediaId(ids)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).build())
        .build()
}
