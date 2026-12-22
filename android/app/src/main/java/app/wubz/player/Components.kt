package app.wubz.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/** What a song row can do, wherever it is shown. */
class SongActions(
    val play: (List<Song>, Song) -> Unit,
    val menu: (Song) -> Unit,
    val open: (Collection) -> Unit,
    val currentId: String?,
)

val LocalSongs = staticCompositionLocalOf<SongActions> { error("No SongActions") }

@Composable
fun Cover(song: Song, modifier: Modifier = Modifier, large: Boolean = false) {
    Box(modifier.aspectRatio(1f).clip(Wubz.Corner).background(Wubz.Surface).clipToBounds()) {
        AsyncImage(
            model = if (large) song.largeCover else song.cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            // Large video thumbnails have black bars above and below: crop them off.
            modifier = Modifier.fillMaxSize().scale(if (large && song.art == null) 1.35f else 1f),
        )
    }
}

@Composable
fun OneLine(text: String, color: Color = Wubz.Text, size: Int = 15, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) {
    Text(text, modifier, color, fontSize = size.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp), Wubz.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun IconAction(icon: ImageVector, label: String, tint: Color = Wubz.Text, size: Int = 24, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, label, Modifier.size(size.dp), tint) }
}

@Composable
fun SongRow(song: Song, onClick: () -> Unit, modifier: Modifier = Modifier, playing: Boolean = LocalSongs.current.currentId == song.id, note: String? = null) {
    val songs = LocalSongs.current
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = if (note != null) 6.dp else 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp)) {
            Cover(song)
            if (playing) NowPlaying()
        }
        Column(Modifier.weight(1f)) {
            OneLine(song.title, if (playing) Wubz.AccentText else Wubz.Text, weight = if (playing) FontWeight.Black else FontWeight.Medium)
            OneLine(song.artist, Wubz.Dim, 13)
        }
        if (note != null) OneLine(note, Wubz.Dim, 12)
        IconAction(Icons.More, "More options for ${song.title}", Wubz.Dim) { songs.menu(song) }
    }
}

@Composable
fun SongCard(song: Song, onClick: () -> Unit) {
    val playing = LocalSongs.current.currentId == song.id
    Column(Modifier.width(148.dp).clip(Wubz.Corner).clickable(onClick = onClick)) {
        Box {
            Cover(song, large = true)
            if (playing) NowPlaying()
        }
        OneLine(song.title, if (playing) Wubz.AccentText else Wubz.Text, weight = if (playing) FontWeight.Black else FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        OneLine(song.artist, Wubz.Dim, 13)
    }
}

@Composable
fun Pill(text: String, selected: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val back = if (selected) Wubz.Highlight else Wubz.Raised
    val ink = if (selected) Wubz.OnAccent else Wubz.Text
    Row(
        Modifier.height(if (icon != null) 48.dp else 40.dp).clip(RoundedCornerShape(50)).background(back)
            .clickable(onClick = onClick).padding(horizontal = 18.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), ink)
        Text(text, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Marks the cover of the song that is on. */
@Composable
private fun NowPlaying() {
    Row(
        Modifier.fillMaxSize().clip(Wubz.Corner).background(Color.Black.copy(alpha = 0.5f)),
        Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        for (h in listOf(12, 20, 15)) Box(Modifier.size(4.dp, h.dp).background(Color.White, RoundedCornerShape(2.dp)))
    }
}

/** A glass sheet that slides up over the screen. Tap outside or press back to close it. */
@Composable
fun GlassSheet(open: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        BackHandler(onBack = onClose)
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose),
            Alignment.BottomCenter,
        ) {
            Column(
                Modifier.animateEnterExit(enter = slideInVertically { it }, exit = slideOutVertically { it })
                    .padding(10.dp).navigationBarsPadding().widthIn(max = 560.dp).fillMaxWidth().glass()
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
                content = content,
            )
        }
    }
}

@Composable
fun SongMenu(song: Song, liked: Boolean, onClose: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(song, Modifier.size(50.dp))
        Column(Modifier.weight(1f)) {
            OneLine(song.title, weight = FontWeight.Bold)
            OneLine(song.artist, Wubz.Dim, 13)
        }
        if (liked) Icon(Icons.Heart, "Liked", tint = Wubz.AccentText)
    }
    Column(Modifier.padding(top = 10.dp)) {
        for ((label, run) in actions) {
            Box(
                Modifier.fillMaxWidth().height(52.dp).clickable { onClose(); run() }.padding(horizontal = 20.dp),
                Alignment.CenterStart,
            ) { Text(label, color = Wubz.Text, fontSize = 16.sp) }
        }
    }
}
