package nl.moonhome

import android.service.dreams.DreamService
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import nl.moonhome.ui.Screensaver
import nl.moonhome.ui.TvCanvas

/** The screensaver, as Android starts it when nobody has touched the remote. */
class MoonDream : DreamService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        window.decorView.setViewTreeLifecycleOwner(this)
        window.decorView.setViewTreeSavedStateRegistryOwner(this)
        val prefs = Prefs(this)
        setContentView(ComposeView(this).apply {
            setContent {
                var slides by remember { mutableStateOf<List<Media>>(emptyList()) }
                LaunchedEffect(Unit) {
                    val session = prefs.session
                    while (session != null && prefs.saverPictures && slides.isEmpty()) {
                        try {
                            slides = Jellyfin(prefs.deviceId).featured(session, 30)
                        } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                        if (slides.isEmpty()) delay(60_000)
                    }
                }
                TvCanvas { Screensaver(slides, prefs.saverDim) }
            }
        })
    }

    override fun onDreamingStarted() { super.onDreamingStarted(); registry.currentState = Lifecycle.State.RESUMED }
    override fun onDreamingStopped() { registry.currentState = Lifecycle.State.CREATED; super.onDreamingStopped() }
    override fun onDestroy() { registry.currentState = Lifecycle.State.DESTROYED; super.onDestroy() }
}
