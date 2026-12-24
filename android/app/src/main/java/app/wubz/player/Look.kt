package app.wubz.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

class Palette(
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val raised: Color,
    val line: Color,
    val text: Color,
    val dim: Color,
    /** The thin bright rim of a glass panel. */
    val edge: Color,
)

val MidnightPalette = Palette(
    true, Color(0xFF080B14), Color(0xFF101525), Color(0xFF1C2338), Color(0xFF2A3350),
    Color(0xFFF8FAFC), Color(0xFF9CA3AF), Color.White.copy(alpha = 0.1f),
)
val BlackPalette = Palette(
    true, Color(0xFF0A0A0B), Color(0xFF161617), Color(0xFF242426), Color(0xFF2E2E31),
    Color(0xFFF6F6F6), Color(0xFFA3A3A8), Color.White.copy(alpha = 0.16f),
)
val WhitePalette = Palette(
    false, Color(0xFFFFFFFF), Color(0xFFF3F3F4), Color(0xFFE8E8EA), Color(0xFFDBDBDE),
    Color(0xFF0A0A0B), Color(0xFF626268), Color.White.copy(alpha = 0.8f),
)

/** The website's typeface. Nepali and Hindi use the phone's own. */
@OptIn(ExperimentalTextApi::class)
val DmSans = FontFamily(
    listOf(400, 500, 700, 900).map { Font(R.font.dm_sans, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

/** The colors in use. The accent marks what is on or playing. */
object Wubz {
    var palette by mutableStateOf(MidnightPalette)
    var accent by mutableStateOf(Accent.Lime)
    val Background get() = palette.background
    val Surface get() = palette.surface
    val Raised get() = palette.raised
    val Line get() = palette.line
    val Text get() = palette.text
    val Highlight get() = accent.color?.let { Color(it) } ?: Text
    /** Text and icons on top of the accent. */
    val OnAccent get() = if (accent.color == null) Background else Color(0xFF080B14)
    /** The accent, dark enough to read as text on a white screen. */
    val AccentText get() = if (palette.dark || accent.color == null) Highlight else lerp(Highlight, Color.Black, 0.5f)
    val Dim get() = palette.dim
    val Corner = RoundedCornerShape(12.dp)
    val Panel = RoundedCornerShape(26.dp)
}

/** What is behind the glass, and how frosted it is. */
class Glass(val behind: HazeState, val level: GlassLevel)

val LocalGlass = staticCompositionLocalOf<Glass> { error("No Glass") }

/** A frosted, see-through panel. Phones older than Android 12 show it see-through without the frost. */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.glass(shape: Shape = Wubz.Panel, behind: HazeState = LocalGlass.current.behind): Modifier {
    val level = LocalGlass.current.level
    val edged = clip(shape).border(1.dp, if (Wubz.palette.dark || level == GlassLevel.Off) Wubz.palette.edge else Wubz.Line, shape)
    if (level == GlassLevel.Off) return edged.background(Wubz.Raised)
    val strong = level == GlassLevel.Strong
    return edged.hazeEffect(
        behind,
        HazeStyle(
            backgroundColor = Wubz.Background,
            tint = HazeTint(Wubz.Surface.copy(alpha = if (strong) 0.55f else 0.72f)),
            blurRadius = if (strong) 28.dp else 14.dp,
            noiseFactor = 0f,
            fallbackTint = HazeTint(Wubz.Surface.copy(alpha = 0.93f)),
        ),
    ) {
        // Blurs a third of the size: what is frosted anyway looks the same, for a fraction of the work.
        inputScale = HazeInputScale.Fixed(0.34f)
    }
}
