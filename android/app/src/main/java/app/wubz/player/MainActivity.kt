package app.wubz.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val opening = !opened
        opened = true
        setContent { WubzApp(viewModel(), opening) }
    }

    private companion object {
        /** The opening plays when the app starts, not each time its window is made again. */
        var opened = false
    }
}
