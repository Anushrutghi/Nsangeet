package app.wubz.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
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
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request

/** Where getting the new version stands. */
sealed interface Getting {
    data object No : Getting
    /** From 0 to 1. */
    data class Loading(val part: Float) : Getting
    /** Android wants the user to allow installs by WUBZ, once. */
    data object Allow : Getting
    /** Android is putting the new version in place. WUBZ closes when it is done. */
    data object Installing : Getting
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

/** The fingerprint (SHA-256) of this file, or null if there is none. Blocks. */
fun fingerprint(file: File): String? {
    if (!file.exists()) return null
    val sha = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            sha.update(buffer, 0, n)
        }
    }
    return sha.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Gets the file with exactly this fingerprint, from [url] only and not from an address it points to.
 * One that is still there from an earlier try is used again; any other file is thrown away. Blocks.
 */
fun downloadExact(client: OkHttpClient, url: String, sha256: String, file: File, progress: (Float) -> Unit) {
    if (sha256.length != 64) throw IOException("The website gave no fingerprint")
    if (fingerprint(file).equals(sha256, ignoreCase = true)) return
    download(client.newBuilder().followRedirects(false).build(), url, file, progress)
    if (!fingerprint(file).equals(sha256, ignoreCase = true)) {
        file.delete()
        throw IOException("This is not the file the website promised")
    }
}

/** The version code of WUBZ in this file, or 0 if it is something else. Android itself checks who signed it. */
fun versionIn(context: Context, file: File): Long =
    context.packageManager.getPackageArchiveInfo(file.path, 0)?.takeIf { it.packageName == context.packageName }?.let(PackageInfoCompat::getLongVersionCode) ?: 0

/** What Android said about an install that didn't go through; null while there is nothing to say. */
val installAnswer = MutableStateFlow<Int?>(null)

/**
 * Puts the new version in place from inside the app. From Android 12 on, an app may update itself
 * without a question; before that, Android asks in a small window. Blocks.
 */
fun install(context: Context, file: File) {
    val installer = context.packageManager.packageInstaller
    installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } } // left over from an earlier try
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(context.packageName)
    params.setSize(file.length())
    if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    val id = installer.createSession(params)
    installer.openSession(id).use { session ->
        session.openWrite("wubz", 0, file.length()).use { out ->
            file.inputStream().use { it.copyTo(out) }
            session.fsync(out)
        }
        // Android adds its answer to this intent, so it has to be mutable. It can only reach the class named here.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        session.commit(PendingIntent.getBroadcast(context, id, Intent(context, InstallAnswer::class.java), flags).intentSender)
    }
}

/** Hears from Android how the install goes. */
class InstallAnswer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (ask != null && runCatching { context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
            installAnswer.value = PackageInstaller.STATUS_FAILURE
        } else if (status != PackageInstaller.STATUS_SUCCESS) installAnswer.value = status
    }
}

/** The page where the user allows WUBZ to install its updates. */
private fun allowInstalls(context: Context) {
    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) }
        .onFailure { inBrowser(context) }
}

private fun inBrowser(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${BuildConfig.UPDATES}/wubz.apk"))) }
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
                Getting.Allow -> "Android needs your OK once: turn on “Allow from this source”, then come back. Later updates won’t ask."
                Getting.Installing -> "Installing. WUBZ closes for a moment when it is done: just open it again."
                is Getting.Loading -> "Downloading: ${(getting.part * 100).toInt()}%"
                is Getting.Ready -> "Downloaded and ready to install."
                Getting.Failed -> "The update didn’t work. Check your connection and try again."
            },
            color = Wubz.Dim, fontSize = 15.sp, lineHeight = 21.sp,
        )
        if (getting is Getting.Loading) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Wubz.Raised)) {
            Box(Modifier.fillMaxWidth(getting.part).height(6.dp).background(Wubz.Highlight))
        }
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
            when (getting) {
                Getting.No -> Pill("Update now", selected = true) { model.getUpdate() }
                Getting.Allow -> Pill("Allow", selected = true) { allowInstalls(context) }
                is Getting.Loading, Getting.Installing -> {}
                is Getting.Ready -> Pill("Install", selected = true) { model.getUpdate() }
                Getting.Failed -> {
                    Pill("Try again", selected = true) { model.getUpdate() }
                    Pill("Use the browser") { inBrowser(context) }
                }
            }
            if (getting != Getting.Installing) Pill(if (getting is Getting.Loading) "Hide" else "Later", onClick = onLater)
        }
    }
}
