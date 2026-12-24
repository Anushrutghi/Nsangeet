package app.wubz.player

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Remembers why WUBZ closed by itself. It stays on the phone unless the user shares it from Settings. */
object Problems {
    private var watching = false

    @Synchronized
    fun watch(context: Context) {
        if (watching) return
        watching = true
        val file = file(context)
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText("Crash in ${thread.name}\n${error.stackTraceToString().take(8_000)}") }
            before?.uncaughtException(thread, error)
        }
    }

    private fun file(context: Context) = File(context.applicationContext.filesDir, "problem.txt")

    /** The last crash or freeze of the past two weeks as text, or null. Blocks. */
    fun last(context: Context): String? {
        val file = file(context)
        val crash = if (file.exists()) file.lastModified() to file.readText() else null
        val freeze = if (Build.VERSION.SDK_INT < 30) null else runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
                .find { it.reason == ApplicationExitInfo.REASON_ANR || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
                ?.let { info ->
                    val trace = info.traceInputStream?.bufferedReader()?.use { r ->
                        // Of all threads, the one that draws the app tells why it froze.
                        r.lineSequence().dropWhile { !it.startsWith("\"main\"") }.take(60).joinToString("\n")
                    }
                    info.timestamp to "${if (info.reason == ApplicationExitInfo.REASON_ANR) "Freeze" else "Native crash"}\n${info.description.orEmpty()}\n${trace.orEmpty()}"
                }
        }.getOrNull()
        val (at, text) = listOfNotNull(crash, freeze).filter { System.currentTimeMillis() - it.first < 14 * 86_400_000L }.maxByOrNull { it.first } ?: return null
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(at))
        return "WUBZ $version, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n$time\n$text"
    }
}
