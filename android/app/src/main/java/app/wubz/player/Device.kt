package app.wubz.player

import android.app.Activity
import android.app.ActivityManager
import android.content.Context

/** A phone with little memory (up to about 4 GB) or few processor cores. Live glass blur costs it most of its frames. */
fun isWeak(context: Context): Boolean {
    val manager = context.getSystemService(ActivityManager::class.java) ?: return false
    val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem
    return manager.isLowRamDevice || memory in 1..4_100_000_000 || Runtime.getRuntime().availableProcessors() <= 4
}

/** Asks for the fastest the screen can do at its size: many phones give apps 60 pictures a second unless they ask. */
fun fastestScreen(activity: Activity) {
    @Suppress("DEPRECATION")
    val display = activity.windowManager.defaultDisplay ?: return
    val now = display.mode
    val best = display.supportedModes
        .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: return
    if (best.refreshRate <= now.refreshRate + 1) return
    activity.window.attributes = activity.window.attributes.apply { preferredDisplayModeId = best.modeId }
}
