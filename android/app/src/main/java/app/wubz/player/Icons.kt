package app.wubz.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The website's icons. */
object Icons {
    val Play = icon("M8 5v14l11-7z")
    val Pause = icon("M6 19h4V5H6v14zm8-14v14h4V5h-4z")
    val Previous = icon("M6 6h2v12H6zm3.5 6l8.5 6V6z")
    val Next = icon("M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z")
    val Close = icon("M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z")
    val Shuffle = icon("M10.59 9.17 5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z")
    val Repeat = icon("M7 22l-4-4 4-4 1.4 1.45L6.85 17H17v-4h2v6H6.85l1.55 1.55zM5 11V5h12.15L15.6 3.45 17 2l4 4-4 4-1.4-1.45L17.15 7H7v4z")
    val RepeatOne = icon("M7 22l-4-4 4-4 1.4 1.45L6.85 17H17v-4h2v6H6.85l1.55 1.55zM5 11V5h12.15L15.6 3.45 17 2l4 4-4 4-1.4-1.45L17.15 7H7v4zm6.5 4V10.5H10V9h3v6z")
    val Home = icon("M6 19h3v-6h6v6h3v-9l-6-4.5L6 10zm-2 2V9l8-6 8 6v12h-7v-6h-2v6z")
    val HomeOn = icon("M4 21V9l8-6 8 6v12h-6v-7h-4v7z")
    val Search = icon("M19.6 21l-6.3-6.3A6.1 6.1 0 0 1 9.5 16q-2.73 0-4.61-1.89T3 9.5t1.89-4.61T9.5 3t4.61 1.89T16 9.5a6.1 6.1 0 0 1-1.3 3.8l6.3 6.3zM9.5 14q1.88 0 3.19-1.31T14 9.5t-1.31-3.19T9.5 5 6.31 6.31 5 9.5t1.31 3.19T9.5 14")
    val Library = icon("M12.5 12.5q.63 0 1.06-.44T14 11V6h3V4h-4v5.4a1.5 1.5 0 0 0-.5-.08q-.82 0-1.41.58T10.5 11.4t.59 1.5 1.41.6M8 18q-.82 0-1.41-.59T6 16V4q0-.82.59-1.41T8 2h12q.82 0 1.41.59T22 4v12q0 .82-.59 1.41T20 18zm0-2h12V4H8zm-4 6q-.82 0-1.41-.59T2 20V6h2v14h14v2z")
    val LibraryOn = icon("M8 16h12V4H8zm-4 4V6h2v12h12v2zm8-7.5q.6 0 1.05-.42T13.5 11V7h2V5.5h-3v4.05a1.5 1.5 0 1 0-.5 2.95")
    val Heart = icon("m12 21-1.45-1.3C5.4 15.03 2 11.95 2 8.5 2 5.67 4.22 3.5 7 3.5c1.54 0 3.04.72 4 1.86A5.3 5.3 0 0 1 15 3.5c2.78 0 5 2.17 5 5 0 3.45-3.4 6.53-8.55 11.2z")
    val More = icon("M12 20q-.82 0-1.41-.59T10 18t.59-1.41T12 16t1.41.59T14 18t-.59 1.41T12 20m0-6q-.82 0-1.41-.59T10 12t.59-1.41T12 10t1.41.59T14 12t-.59 1.41T12 14m0-6q-.82 0-1.41-.59T10 6t.59-1.41T12 4t1.41.59T14 6t-.59 1.41T12 8")
    val Remix = icon("M7 18V6h2v12zm4 4V2h2v20zm-8-8v-4h2v4zm12 4V6h2v12zm4-4v-4h2v4z")
    val Down = icon("M12 15.4 6 9.4 7.4 8l4.6 4.6L16.6 8 18 9.4z")
    val Back = icon("m7.83 13 5.6 5.6L12 20l-8-8 8-8 1.43 1.4-5.6 5.6H20v2z")
    val Settings = icon("M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61zM12 15.6a3.6 3.6 0 1 1 0-7.2 3.6 3.6 0 0 1 0 7.2z")
    val Discover = icon("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20m0 18a8 8 0 1 1 0-16 8 8 0 0 1 0 16m-5.5-2.5 7.51-3.49L17.5 6.5 9.99 9.99zm5.5-6.6a1.1 1.1 0 1 1 0 2.2 1.1 1.1 0 0 1 0-2.2")
    val HeartLine = icon("m12 21-1.45-1.3C5.4 15.03 2 11.95 2 8.5 2 5.67 4.22 3.5 7 3.5c1.54 0 3.04.72 4 1.86A5.3 5.3 0 0 1 15 3.5c2.78 0 5 2.17 5 5 0 3.45-3.4 6.53-8.55 11.2zm0-2.7c4.76-4.31 7-6.6 7-8.8 0-1.72-1.28-3-3-3-1.33 0-2.62.86-3.07 2.04h-1.87C10.62 7.36 9.33 6.5 8 6.5c-1.72 0-3 1.28-3 3 0 2.2 2.24 4.49 7 8.8")
    val Plus = icon("M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val PlayNext = icon("M3 10h11v2H3zm0-4h11v2H3zm0 8h7v2H3zm13-1v8l6-4z")
    val Moon = icon("M12 3a9 9 0 1 0 9 9c0-.46-.04-.92-.1-1.36A5.4 5.4 0 1 1 13.36 3.1 9 9 0 0 0 12 3")
    val Video = icon("M17 10.5V7a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-3.5l4 4v-11z")
    val Full = icon("M7 14H5v5h5v-2H7zm-2-4h2V7h3V5H5zm12 7h-3v2h5v-5h-2zM14 5v2h3v3h2V5z")
    val Fill = icon("M3 5h18v14H3zm2 2v10h14V7zm2 5 3-3v2h4V9l3 3-3 3v-2h-4v2z")
    val Fit = icon("M3 5h18v14H3zm2 2v10h14V7zm6 5-3 3v-2H6v-2h2V9zm2 0 3-3v2h2v2h-2v2z")
    val Grip = icon("M4 15h16v-2H4zm0-4h16V9H4z")
    val Trash = icon("M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6zM19 4h-3.5l-1-1h-5l-1 1H5v2h14z")
    val Share = icon("M18 16.1c-.8 0-1.4.3-2 .8l-7.1-4.2c.1-.2.1-.5.1-.7s0-.5-.1-.7L16 7.2A3 3 0 1 0 15 5c0 .2 0 .5.1.7L8 9.8a3 3 0 1 0 0 4.4l7.1 4.2c-.1.2-.1.4-.1.6a2.9 2.9 0 1 0 3-2.9")
    val Clock = icon("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20m0 18a8 8 0 1 1 0-16 8 8 0 0 1 0 16m.5-13H11v6l5.2 3.2.8-1.3-4.5-2.7z")
    val Import = icon("M19 9h-4V3H9v6H5l7 7zM5 18v2h14v-2z")
    val Radio = icon("M12 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4m6 2a6 6 0 0 0-1.76-4.24l-1.41 1.41a4 4 0 0 1 0 5.66l1.41 1.41A6 6 0 0 0 18 12M9.17 9.17 7.76 7.76a6 6 0 0 0 0 8.48l1.41-1.41a4 4 0 0 1 0-5.66m9.9-4.24-1.41 1.41a8 8 0 0 1 0 11.32l1.41 1.41a10 10 0 0 0 0-14.14M6.34 6.34 4.93 4.93a10 10 0 0 0 0 14.14l1.41-1.41a8 8 0 0 1 0-11.32")
    val Queue = icon("M3 6h12v2H3zm0 4h12v2H3zm0 4h8v2H3zm14-8v8.2a3 3 0 1 0 2 2.8V8h3V6z")

    private fun icon(path: String): ImageVector = ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()
}
