package nl.moonhome

import android.content.ActivityNotFoundException
import android.content.Intent
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import nl.moonhome.ui.SettingsHost

/** What the home screen and the settings panel over other apps have in common. */
abstract class MoonActivity : ComponentActivity() {
    protected val model by lazy { HomeModel.of(application) }
    /** The screensaver preview. Lies over Settings, which keeps its place meanwhile. */
    protected var saver by mutableStateOf(false)
    /** Bumped when a permission may have changed, so settings redraws. */
    private var permissionTick by mutableIntStateOf(0)
    private val tv by lazy { Tv(applicationContext) }

    protected abstract fun runSetup()

    protected val settingsHost by lazy {
        SettingsHost(
            tv,
            open = { go(it, quiet = true) },
            installed = { Apps.installed(this, it) },
            listingsAllowed = { permissionTick; WatchNext.allowed(this) },
            askListings = { askListings.launch(READ_TV_LISTINGS) },
            trackingAllowed = { permissionTick; PlaybackTracker.allowed(this) },
            previewSaver = { saver = true },
            runSetup = ::runSetup,
            say = ::toast,
        )
    }

    protected val askListings = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionTick++
        model.start()
    }

    override fun onStart() { super.onStart(); permissionTick++; tv.refresh() }

    /** Any key ends the screensaver, as it does the real one. */
    private var swallow = false

    private var backDown = false

    /**
     * Back, and Esc on a keyboard, skip Compose: it reads Back as "leave this
     * focus group", which menus don't allow, so the press would get lost.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (saver && event.action == KeyEvent.ACTION_DOWN) { swallow = true; saver = false; return true }
        if (swallow) { if (event.action == KeyEvent.ACTION_UP) swallow = false; return true }
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE && event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) backDown = true
        // A release without its press belongs to the app that was just closed.
        else if (backDown) { backDown = false; if (!event.isCanceled) onBackPressedDispatcher.onBackPressed() }
        return true
    }

    protected fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    protected fun go(intent: Intent, quiet: Boolean = false): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        if (!quiet) toast("That can't be opened"); false
    } catch (_: SecurityException) {
        if (!quiet) toast("That app doesn't allow being opened from here"); false
    }
}
