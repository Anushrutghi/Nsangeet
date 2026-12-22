package app.wubz.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request

/** Where getting the new version stands. */
sealed interface Getting {
    data object No : Getting
    /** From 0 to 1. */
    data class Loading(val part: Float) : Getting
    data class Ready(val file: File) : Getting
    data object Failed : Getting
}

/** Downloads [url] to [file], and tells how far it is. Only a whole file gets the name. Blocks. */
fun download(client: OkHttpClient, url: String, file: File, progress: (Float) -> Unit) {
    val part = File(file.path + ".part")
    file.parentFile?.mkdirs()
    client.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        val size = r.body!!.contentLength()
        var done = 0L
        var told = 0f
        part.outputStream().use { out ->
            val input = r.body!!.byteStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                done += n
                val now = if (size > 0) done.toFloat() / size else 0f
                if (now - told >= 0.01f) progress(now.also { told = it })
            }
        }
        if (size > 0 && done != size) throw IOException("The download was cut off")
    }
    file.delete()
    if (!part.renameTo(file)) throw IOException("Can’t save the download")
}

/** The version code of WUBZ in this file, or 0 if it is something else. Android itself checks who signed it. */
fun versionIn(context: Context, file: File): Long =
    context.packageManager.getPackageArchiveInfo(file.path, 0)?.takeIf { it.packageName == context.packageName }?.let(PackageInfoCompat::getLongVersionCode) ?: 0

/** Opens Android's own installer, which asks before it installs. */
fun install(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val open = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(open) }.onFailure { inBrowser(context) }
}

private fun inBrowser(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$SITE/wubz.apk"))) }
}

/** Shown when WUBZ opens and the website has a newer version. */
@Composable
fun UpdateSheet(model: AppModel, version: String, onLater: () -> Unit) {
    val context = LocalContext.current
    val getting = model.getting
    SheetTitle("Update WUBZ")
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp)) {
        Text(
            when (getting) {
                Getting.No -> "WUBZ $version is ready. You have ${model.version}. Your likes and playlists stay."
                is Getting.Loading -> "Downloading: ${(getting.part * 100).toInt()}%"
                is Getting.Ready -> "Downloaded. Android asks once more before it installs. If it asks to allow WUBZ to install apps, turn that on and go back."
                Getting.Failed -> "The download didn’t work. Check your connection and try again."
            },
            color = Wubz.Dim, fontSize = 15.sp, lineHeight = 21.sp,
        )
        if (getting is Getting.Loading) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Wubz.Raised)) {
            Box(Modifier.fillMaxWidth(getting.part).height(6.dp).background(Wubz.Highlight))
        }
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
            when (getting) {
                Getting.No -> Pill("Update now", selected = true) { model.getUpdate() }
                is Getting.Loading -> {}
                is Getting.Ready -> Pill("Install", selected = true) { install(context, getting.file) }
                Getting.Failed -> {
                    Pill("Try again", selected = true) { model.getUpdate() }
                    Pill("Use the browser") { inBrowser(context) }
                }
            }
            Pill(if (getting is Getting.Loading) "Hide" else "Later", onClick = onLater)
        }
    }
}
