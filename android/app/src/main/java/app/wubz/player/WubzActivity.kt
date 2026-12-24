package app.wubz.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect

/** The app's one window. The home screen opens it through the names in the manifest, one for each logo color. */
class WubzActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Problems.watch(this)
        fastestScreen(this)
        val opening = !opened
        opened = true
        setContent {
            LaunchedEffect(model.settings.theme) { followTheme(this@WubzActivity, model.settings.theme) }
            WubzApp(model, opening)
        }
        // The start picture has done its work; don't draw it under every screen.
        window.setBackgroundDrawableResource(R.color.start)
    }

    override fun onStop() {
        super.onStop()
        paintStart(this, model.settings)
        // Android may close a window whose icon is changed, so that waits until nobody listens or looks.
        if (!isChangingConfigurations && !model.playing) showIcon(this, model.settings.icon)
    }

    private companion object {
        /** The opening plays when the app starts, not each time its window is made again. */
        var opened = false
    }
}
