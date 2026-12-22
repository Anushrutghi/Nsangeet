package app.wubz.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

object Wubz {
    val Background = Color(0xFF0B0A0C)
    val Surface = Color(0xFF17151A)
    val Raised = Color(0xFF242127)
    val Line = Color(0xFF2A2730)
    val Text = Color(0xFFF5F2EE)
    val Dim = Color(0xFFA39DA8)
    val Accent = Color(0xFFFF5430)
    val OnAccent = Color(0xFF190500)
    val Corner = RoundedCornerShape(8.dp)
}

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
    Text(text, modifier, color, size.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp), Wubz.Text, 19.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun IconAction(icon: ImageVector, label: String, tint: Color = Wubz.Text, size: Int = 24, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, label, Modifier.size(size.dp), tint) }
}

@Composable
fun SongRow(song: Song, onClick: () -> Unit, modifier: Modifier = Modifier, playing: Boolean = LocalSongs.current.currentId == song.id) {
    val songs = LocalSongs.current
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Cover(song, Modifier.size(50.dp))
        Column(Modifier.weight(1f)) {
            OneLine(song.title, if (playing) Wubz.Accent else Wubz.Text, weight = FontWeight.Medium)
            OneLine(song.artist, Wubz.Dim, 13)
        }
        IconAction(Icons.More, "More options for ${song.title}", Wubz.Dim) { songs.menu(song) }
    }
}

@Composable
fun SongCard(song: Song, onClick: () -> Unit) {
    val playing = LocalSongs.current.currentId == song.id
    Column(Modifier.width(148.dp).clip(Wubz.Corner).clickable(onClick = onClick)) {
        Cover(song, large = true)
        OneLine(song.title, if (playing) Wubz.Accent else Wubz.Text, weight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        OneLine(song.artist, Wubz.Dim, 13)
    }
}

@Composable
fun Pill(text: String, selected: Boolean = false, accent: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val back = if (accent) Wubz.Accent else if (selected) Wubz.Text else Wubz.Raised
    val ink = if (accent) Wubz.OnAccent else if (selected) Wubz.Background else Wubz.Text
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(song: Song, liked: Boolean, onClose: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    ModalBottomSheet(onClose, containerColor = Wubz.Raised, contentColor = Wubz.Text) {
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(song, Modifier.size(50.dp))
            Column(Modifier.weight(1f)) {
                OneLine(song.title, weight = FontWeight.Bold)
                OneLine(song.artist, Wubz.Dim, 13)
            }
            if (liked) Icon(Icons.Heart, "Liked", tint = Wubz.Accent)
        }
        Column(Modifier.padding(top = 12.dp, bottom = 16.dp)) {
            for ((label, run) in actions) {
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clickable { run(); onClose() }.padding(horizontal = 20.dp),
                    Alignment.CenterStart,
                ) { Text(label, fontSize = 16.sp) }
            }
        }
    }
}
