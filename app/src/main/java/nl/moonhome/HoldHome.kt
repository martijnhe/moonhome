package nl.moonhome

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import nl.moonhome.ui.Screensaver
import nl.moonhome.ui.SettingsPanel
import nl.moonhome.ui.TvCanvas

/**
 * Holding Home opens settings, as on Google's home screen. Android TV sends
 * that gesture to one fixed Google app, and only an accessibility service sees
 * the Home button itself. This one looks at no other key and no screen content.
 */
class HoldHome : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val held = Runnable {
        PanelActivity.open?.finish() ?: startActivity(
            Intent(this, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_HOME) {
            if (event.action == KeyEvent.ACTION_UP) handler.removeCallbacks(held)
            else if (event.repeatCount == 0) {
                handler.removeCallbacks(held)
                handler.postDelayed(held, ViewConfiguration.getLongPressTimeout().toLong())
            }
        }
        // Never kept back: a short press still goes home by itself.
        return false
    }

    override fun onDestroy() { handler.removeCallbacks(held); super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}

/** Settings over whatever is on screen. */
class PanelActivity : MoonActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        open = this
        setContent {
            TvCanvas {
                Box(Modifier.fillMaxSize()) {
                    SettingsPanel(model, settingsHost) { finish() }
                    if (saver) Screensaver(if (model.saverPictures) model.featured else emptyList(), model.saverDim)
                }
            }
        }
    }

    override fun runSetup() {
        go(Intent(this, MainActivity::class.java).putExtra(MainActivity.SETUP, true))
        finish()
    }

    /** Home, or a page of Google's, took over. */
    override fun onStop() { super.onStop(); finish() }

    override fun onDestroy() {
        if (open === this) open = null
        // Connecting Jellyfin from here starts refreshing, which is Home's to do.
        if (!model.homeVisible) model.stop()
        super.onDestroy()
    }

    override fun finish() { super.finish(); if (open === this) open = null }

    companion object { var open: PanelActivity? = null; private set }
}
