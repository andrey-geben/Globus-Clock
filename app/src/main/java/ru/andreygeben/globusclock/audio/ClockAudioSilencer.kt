package ru.andreygeben.globusclock.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Globus Clock is a silent, full-screen takeover: when its Activity or system
 * screensaver appears, any TV channel or music left playing behind it must stop.
 *
 * We request transient media audio focus (players such as ExoPlayer with audio-focus
 * handling pause themselves) and also ask the current media session to pause.
 * The same process-wide counter is shared by MainActivity and DreamService, so the
 * handoff from clock Activity to system screensaver never drops focus in between.
 * A short release delay covers the other ordering (Home pressed by the user).
 */
internal object ClockAudioSilencer {
    private const val HANDOFF_GRACE_MS = 900L
    private val handler = Handler(Looper.getMainLooper())
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }
    private var audioManager: AudioManager? = null
    private var focusRequest: Any? = null
    private var holds = 0
    private var holdingFocus = false

    private val abandonRunnable = Runnable {
        if (holds > 0) return@Runnable
        holdingFocus = false
        val manager = audioManager
        if (manager != null) {
            runCatching {
                val request = focusRequest
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request is AudioFocusRequest) {
                    manager.abandonAudioFocusRequest(request)
                } else {
                    @Suppress("DEPRECATION")
                    manager.abandonAudioFocus(focusListener)
                }
            }
            focusRequest = null
        }
    }

    @Synchronized
    fun acquire(context: Context) {
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = manager
        holds += 1
        handler.removeCallbacks(abandonRunnable)
        if (holdingFocus) return
        holdingFocus = true
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes)
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener(focusListener)
                    .build()
                focusRequest = request
                manager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        }
        // Extra safety for session-aware players that do not listen to focus loss.
        runCatching {
            val now = SystemClock.uptimeMillis()
            manager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            manager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        }
    }

    @Synchronized
    fun release() {
        holds = (holds - 1).coerceAtLeast(0)
        if (holds == 0) {
            handler.removeCallbacks(abandonRunnable)
            handler.postDelayed(abandonRunnable, HANDOFF_GRACE_MS)
        }
    }
}
