package nl.moonhome

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import nl.moonhome.ui.AllApps
import nl.moonhome.ui.Connect
import nl.moonhome.ui.ContextMenu
import nl.moonhome.ui.Home
import nl.moonhome.ui.HomeActions
import nl.moonhome.ui.HomeState
import nl.moonhome.ui.MenuChoice
import nl.moonhome.ui.Search
import nl.moonhome.ui.Screensaver
import nl.moonhome.ui.SettingsPanel
import nl.moonhome.ui.Setup
import nl.moonhome.ui.TvCanvas

private enum class Screen { Home, Apps, Search, Settings, Connect, Setup }

private class Menu(val title: String, val choices: List<MenuChoice>)

class MainActivity : MoonActivity(), HomeActions {
    private val home = HomeState()
    private var screen by mutableStateOf(Screen.Home)
    private var menu by mutableStateOf<Menu?>(null)
    override fun runSetup() { screen = Screen.Setup }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.reloadApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        if (!model.prefs.askedListings && !WatchNext.allowed(this)) {
            model.prefs.askedListings = true
            askListings.launch(READ_TV_LISTINGS)
        }

        if (!model.prefs.setupDone || intent.getBooleanExtra(SETUP, false)) screen = Screen.Setup
        // On from the start, where tv.sh has allowed it. Settings can turn it off.
        if (!model.prefs.holdHomeSet && settingsHost.tv.canSecure) {
            settingsHost.tv.holdHome = true
            model.prefs.holdHomeSet = true
        }

        setContent {
            home.covered = screen != Screen.Home || menu != null
            TvCanvas {
                Box(Modifier.fillMaxSize()) {
                    if (screen == Screen.Home || screen == Screen.Settings || screen == Screen.Connect) Home(model, home, this@MainActivity)
                    when (screen) {
                        Screen.Home -> {}
                        Screen.Apps -> AllApps(model, ::open, ::menu) { screen = Screen.Home }
                        Screen.Search -> Search(model, ::open, ::open, ::menu) { screen = Screen.Home }
                        Screen.Settings -> SettingsPanel(model, settingsHost) { screen = Screen.Home }
                        Screen.Setup -> Setup(model, settingsHost) {
                            model.prefs.setupDone = true
                            home.reset()
                            screen = Screen.Home
                        }
                        Screen.Connect -> Connect(model, onCancel = { screen = Screen.Home }) { screen = Screen.Home }
                    }
                    if (saver) Screensaver(if (model.saverPictures) model.featured else emptyList(), model.saverDim)
                    menu?.let { ContextMenu(it.title, it.choices) { menu = null } }
                }
                // Whatever just closed held the focus, so hand it back to Home.
                LaunchedEffect(screen, menu == null) {
                    if (screen == Screen.Home && menu == null) {
                        delay(30)
                        home.focus(home.current)
                    }
                }
            }
        }
    }

    /** The Home button, pressed while already home. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        menu = null
        saver = false
        screen = if (model.prefs.setupDone && !intent.getBooleanExtra(SETUP, false)) Screen.Home else Screen.Setup
        home.reset()
    }

    override fun onStart() { super.onStart(); model.homeVisible = true; model.start() }
    override fun onStop() { model.homeVisible = false; model.stop(); super.onStop() }
    override fun onDestroy() { unregisterReceiver(packages); super.onDestroy() }

    // ---- HomeActions ----

    override fun open(app: AppEntry) { go(Apps.launchIntent(app)) }

    override fun open(item: Media) {
        if (item.places.isEmpty()) open(item, play = item.key in continueKeys())
        else menu = Menu("Where do you want to watch ${item.title}?", item.places.map { p -> MenuChoice(p.sourceLabel) { open(p, play = false) } })
    }

    /** Continue Watching and Next Up play at once; elsewhere you get the details page. */
    private fun continueKeys() =
        model.rows.filter { it.key == "continue" || it.key == "next" }.flatMap { it.items }.map { it.key }.toSet()

    private fun open(item: Media, play: Boolean) {
        val id = item.jellyfinId
        if (item.watchedKey != null) {
            // Nobody outside the app knows a link to the title, so open the app.
            PlaybackTracker.launch(this, item.packageName!!)?.let { go(it) }
            return
        }
        if (id == null) {
            WatchNext.intent(item)?.let { go(it) } ?: toast("${item.sourceLabel} gave no way to open this")
            return
        }
        withPlayer { go(Apps.openJellyfin(it, id, play)) }
    }

    override fun open(library: Library) = withPlayer { go(Apps.openJellyfin(it, library.id, play = false, library = true)) }

    private fun withPlayer(block: (String) -> Unit) {
        val player = Apps.player(this, model.prefs)
        if (player == null) toast("Install Moonfin or Jellyfin from the Play Store to play this") else block(player)
    }

    override fun menu(app: AppEntry) {
        val hidden = app.packageName in model.hidden
        menu = Menu(app.label, buildList {
            add(MenuChoice("Open") { open(app) })
            if (!hidden) add(MenuChoice("Move") {
                screen = Screen.Home
                home.row(HomeState.APPS).index = model.homeApps.indexOfFirst { it.packageName == app.packageName }.coerceAtLeast(0)
                home.current = HomeState.APPS
                home.moving = app.packageName
            })
            add(MenuChoice(if (hidden) "Add to home screen" else "Remove from home screen") { model.setHidden(app.packageName, !hidden) })
            add(MenuChoice("App info") { go(Apps.infoIntent(app.packageName)) })
            if (!app.system) add(MenuChoice("Uninstall") { go(Apps.uninstallIntent(app.packageName)) })
        })
    }

    override fun menu(item: Media) {
        menu = Menu(item.title, buildList {
            if (item.places.isNotEmpty()) {
                item.places.forEach { p -> add(MenuChoice("Open in ${p.sourceLabel}") { open(p, play = false) }) }
                if (item.jellyfinId != null) add(MenuChoice("Mark as watched") { model.markWatched(item) })
            } else if (item.jellyfinId == null) {
                add(MenuChoice("Open in ${item.sourceLabel}") { open(item) })
                item.watchedKey?.let { key -> add(MenuChoice("Remove from Continue Watching") { WatchLog.remove(key) }) }
            }
            else {
                add(MenuChoice("Play") { open(item, play = true) })
                add(MenuChoice("Details") { open(item, play = false) })
                add(MenuChoice("Mark as watched") { model.markWatched(item) })
                if (item.progress != null) add(MenuChoice("Remove from Continue Watching") { model.clearProgress(item) })
            }
        })
    }

    override fun showApps() { screen = Screen.Apps }
    override fun showSearch() { screen = Screen.Search }
    override fun showSettings() { screen = Screen.Settings }
    override fun showConnect() { screen = Screen.Connect }

    companion object { const val SETUP = "setup" }
}
