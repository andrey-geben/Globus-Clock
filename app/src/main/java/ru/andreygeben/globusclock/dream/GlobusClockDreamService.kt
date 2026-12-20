package ru.andreygeben.globusclock.dream

import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ru.andreygeben.globusclock.audio.ClockAudioSilencer
import ru.andreygeben.globusclock.ui.GlobusClockDreamContent
import ru.andreygeben.globusclock.ui.VhsTvTheme

/**
 * Android TV system screensaver ("daydream") hosting the very same live Globus Clock.
 *
 * It is deliberately non-interactive: the dream system shows it while the TV is idle,
 * any remote-control key dismisses it, and Android returns to what was on before.
 * The service is bound by the platform with BIND_DREAM_SERVICE — no overlay, no
 * background-activity launch, no special or dangerous user permission required.
 *
 * DreamService is a Service rather than an Activity, so it provides the small set of
 * ViewTree owners ComposeView expects. Our clocks are pure Compose Canvas + Text, so
 * that is all that is needed to reuse them unchanged.
 */
class GlobusClockDreamService : DreamService(),
    LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private var composeView: ComposeView? = null
    private var audioHeld = false

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        // Restore before dispatching ON_CREATE: Recreator observers consume restored
        // state as soon as the owner reaches CREATED.
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        // True screensaver behaviour: full screen, bright enough to read, no focus games.
        // The system's dream controller owns wakefulness while we are dreaming.
        setInteractive(false)
        setFullscreen(true)
        setScreenBright(true)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (composeView == null) {
            val view = ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@GlobusClockDreamService)
                setViewTreeViewModelStoreOwner(this@GlobusClockDreamService)
                setViewTreeSavedStateRegistryOwner(this@GlobusClockDreamService)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    VhsTvTheme {
                        GlobusClockDreamContent()
                    }
                }
            }
            composeView = view
            setContentView(view)
        }
    }

    override fun onDreamingStarted() {
        // Never let a TV channel or music continue under the idle screensaver.
        if (!audioHeld) {
            ClockAudioSilencer.acquire(this)
            audioHeld = true
        }
        super.onDreamingStarted()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onDreamingStopped() {
        if (audioHeld) {
            ClockAudioSilencer.release()
            audioHeld = false
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        if (audioHeld) {
            ClockAudioSilencer.release()
            audioHeld = false
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        store.clear()
        composeView = null
        super.onDestroy()
    }
}
