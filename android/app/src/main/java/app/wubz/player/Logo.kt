package app.wubz.player

import android.app.Activity
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp

/** The logo's ready colors, the same as on the website. Each has its own home screen icon and start screen. */
enum class LogoColor(val from: Int, val to: Int, val start: Int, val entry: String) {
    Silver(0xEBEBEB, 0x101010, R.style.Theme_Wubz_Silver, "MainActivity"),
    Sunset(0xFF8A3D, 0xE8284F, R.style.Theme_Wubz_Sunset, "IconSunset"),
    Lime(0xA3F536, 0x16A34A, R.style.Theme_Wubz_Lime, "IconLime"),
    Violet(0xA78BFA, 0x6D28D9, R.style.Theme_Wubz_Violet, "IconViolet"),
    Sky(0x38BDF8, 0x1D4ED8, R.style.Theme_Wubz_Sky, "IconSky"),
    Pink(0xF472B6, 0xBE185D, R.style.Theme_Wubz_Pink, "IconPink"),
    Gold(0xFDE047, 0xF59E0B, R.style.Theme_Wubz_Gold, "IconGold"),
    Black(0x3F3F46, 0x09090B, R.style.Theme_Wubz_Black, "IconBlack"),
}

/** The two colors the logo has now. */
class LogoLook(from: Int, to: Int) {
    val from = Color(from or (0xFF shl 24))
    val to = Color(to or (0xFF shl 24))
    /** White bars, or dark ones when the logo's colors are light. The website counts the same way. */
    val ink = if (light(from) + light(to) > 340) Color(0xFF080B14) else Color.White
    /** Between the two, so it shows on white and on black. */
    val ring get() = lerp(from, to, 0.5f)

    private fun light(c: Int) = (c shr 16 and 255) * 0.3f + (c shr 8 and 255) * 0.59f + (c and 255) * 0.11f
}

/** A bar of the logo in the units of public/brand/wubz-mark.svg, and how far each beat of the opening moves it. */
class LogoBar(val x: Float, val length: Float, val beats: List<Float>)

val LOGO_BARS = listOf(
    LogoBar(104f, 90f, listOf(100f, 40f)),
    LogoBar(150f, 210f, listOf(-90f, 70f)),
    LogoBar(196f, 300f, listOf(-130f, -110f)),
    LogoBar(242f, 160f, listOf(140f, 90f)),
    LogoBar(288f, 300f, listOf(-130f, -110f)),
    LogoBar(334f, 210f, listOf(-90f, 70f)),
    LogoBar(380f, 90f, listOf(100f, 40f)),
)

fun DrawScope.drawLogo(side: Float, look: LogoLook, length: (Int, LogoBar) -> Float = { _, bar -> bar.length }) {
    val unit = side / 512f
    drawRoundRect(
        Brush.linearGradient(listOf(look.from, look.to), Offset.Zero, Offset(side, side)),
        size = Size(side, side), cornerRadius = CornerRadius(112f * unit),
    )
    LOGO_BARS.forEachIndexed { i, bar ->
        val h = length(i, bar)
        if (h > 0f) drawRoundRect(look.ink, Offset(bar.x * unit, 115f * unit), Size(28f * unit, h * unit), CornerRadius(14f * unit))
    }
    drawRoundRect(look.ink, Offset(78f * unit, 97f * unit), Size(356f * unit, 36f * unit), CornerRadius(18f * unit))
}

@Composable
fun Logo(look: LogoLook, modifier: Modifier) = Canvas(modifier) { drawLogo(size.minDimension, look) }

/** Puts the icon in this color on the home screen, and takes the others away. */
fun showIcon(context: Context, color: LogoColor) {
    val packages = context.packageManager
    fun name(c: LogoColor) = ComponentName(context, "app.wubz.player.${c.entry}")
    fun isOn(c: LogoColor) = when (packages.getComponentEnabledSetting(name(c))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> c == LogoColor.Silver
        else -> packages.getComponentEnabledSetting(name(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }
    // The new one first, so there is always a way in.
    for (c in listOf(color) + (LogoColor.entries - color)) {
        val on = c == color
        if (isOn(c) == on) continue
        val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        packages.setComponentEnabledSetting(name(c), state, PackageManager.DONT_KILL_APP)
    }
}

/** The start screen that Android draws before the app runs gets the logo's colors too. */
fun paintStart(activity: Activity, settings: Settings) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    activity.splashScreen.setSplashScreenTheme(if (settings.ownLogo) R.style.Theme_Wubz_Own else settings.icon.start)
}

/** Tells Android which look WUBZ has, so that its start screen isn't white before a dark app. */
fun followTheme(context: Context, theme: Theme) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
        when (theme) {
            Theme.Phone -> UiModeManager.MODE_NIGHT_AUTO
            Theme.White -> UiModeManager.MODE_NIGHT_NO
            Theme.Midnight, Theme.Black -> UiModeManager.MODE_NIGHT_YES
        },
    )
}
