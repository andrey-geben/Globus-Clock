package ru.andreygeben.globusclock

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ru.andreygeben.globusclock.audio.ClockAudioSilencer
import ru.andreygeben.globusclock.ui.GlobusClockScreen
import ru.andreygeben.globusclock.ui.VhsTvTheme

/** Globus Clock 0.1.0: a dedicated, self-contained TV clock. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepAwake()
        setContent {
            VhsTvTheme {
                GlobusClockScreen(onExit = { finish() })
            }
        }
    }

    /** A clock must remain visible for the whole time its window is on screen. */
    private fun keepAwake() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onResume() {
        super.onResume()
        keepAwake()
        // The clock takes over the TV screen: pause a channel/music left behind it.
        ClockAudioSilencer.acquire(this)
    }

    override fun onStop() {
        ClockAudioSilencer.release()
        super.onStop()
    }
}
