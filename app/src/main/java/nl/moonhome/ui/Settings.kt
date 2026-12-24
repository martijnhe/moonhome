package nl.moonhome.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Recommend
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nl.moonhome.AppEntry
import nl.moonhome.Apps
import nl.moonhome.HomeLayout
import nl.moonhome.HomeModel
import nl.moonhome.Tv

private sealed class Page(val title: String) {
    data object Root : Page("Settings")
    data object Network : Page("Network & internet")
    data object Display : Page("Display & sound")
    data object Saver : Page("Screensaver")
    data object AppList : Page("Apps")
    class App(val app: AppEntry) : Page(app.label)
    data object Access : Page("Accessibility")
    data object System : Page("System")
    data object About : Page("About")
    data object Home : Page("Home screen")
    data object ForYou : Page("For You")
    data object Jellyfin : Page("Jellyfin")
    data object Connect : Page("Connect Jellyfin")
}

/** What settings needs from the activity. */
class SettingsHost(
    val tv: Tv,
    /** Opens a system page; false when this device doesn't have it. */
    val open: (Intent) -> Boolean,
    val installed: (String) -> Boolean,
    val listingsAllowed: () -> Boolean,
    val askListings: () -> Unit,
    val trackingAllowed: () -> Boolean,
    val previewSaver: () -> Unit,
    val runSetup: () -> Unit,
    val say: (String) -> Unit,
)

/** Which item each page was on, so going back lands where you came from. */
private class PageFocus {
    val last = mutableMapOf<String, String>()
    var claimed = false
    var first: FocusRequester? = null
}

private val LocalPage = androidx.compose.runtime.staticCompositionLocalOf<Pair<String, PageFocus>> { error("Not in settings") }

@Composable
fun SettingsPanel(model: HomeModel, host: SettingsHost, onBack: () -> Unit) {
    val pages = remember { mutableStateListOf<Page>(Page.Root) }
    val focus = remember { PageFocus() }
    val page = pages.last()
    fun go(p: Page) { pages.add(p) }
    fun back() { if (pages.size > 1) pages.removeAt(pages.size - 1) else onBack() }

    if (page is Page.Connect) {
        Connect(model, onCancel = ::back, onDone = onBack)
        return
    }
    BackHandler(onBack = ::back)
    LaunchedEffect(Unit) { model.findSuggesters() }
    // Signing in or out, or uninstalling, changes which items there are.
    key(page.title, model.session == null) {
        remember { focus.claimed = false; focus.first = null }
        LaunchedEffect(Unit) {
            delay(150)
            if (!focus.claimed) runCatching { focus.first?.requestFocus() }
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalPage provides (page.title to focus)) {
            SidePanel(page.title) {
                when (page) {
                    Page.Root -> Root(model, host, ::go)
                    Page.Network -> Network(host)
                    Page.Display -> Display(host, ::go)
                    Page.Saver -> Saver(model, host)
                    Page.AppList -> model.apps.sortedBy { it.label.lowercase() }.forEach { app ->
                        Tile(app.label, picture = app.icon, value = if (app.packageName in model.hidden) "Not on home" else null) { go(Page.App(app)) }
                    }
                    is Page.App -> OneApp(page.app, model, host, ::back)
                    Page.Access -> Access(host)
                    Page.System -> SystemPage(host, ::go)
                    Page.About -> host.tv.about.forEach { (name, value) -> Tile(name, detail = value) {} }
                    Page.Home -> HomeScreen(model, host, ::go)
                    Page.ForYou -> ForYouPage(model)
                    Page.Jellyfin -> JellyfinPage(model, host, ::go)
                    Page.Connect -> {}
                }
            }
        }
    }
}

// ---- Pages, in Google TV's order ----

@Composable
private fun Root(model: HomeModel, host: SettingsHost, go: (Page) -> Unit) {
    val net = host.tv.network
    Tile("Jellyfin", Icons.Rounded.PlayCircle, model.session?.let { "${it.userName} on ${it.serverName}" } ?: "Not connected") { go(Page.Jellyfin) }
    Tile("Home screen", Icons.Rounded.Home, "Layout, Continue Watching, For You") { go(Page.Home) }
    Tile("Display & sound", Icons.Rounded.Tv, "Picture, volume, text size") { go(Page.Display) }
    Tile("Network & internet", Icons.Rounded.Wifi, net.first) { go(Page.Network) }
    Tile("Screensaver", Icons.Rounded.Wallpaper, if (host.tv.screensaverOn) "Moonhome" else "Off, or another one") { go(Page.Saver) }
    SystemTile("Accounts & sign-in", Icons.Rounded.AccountCircle, host, Settings.ACTION_SYNC_SETTINGS)
    // Android TV answers the privacy action with an empty stub, so go one level up.
    SystemTile("Privacy", Icons.Rounded.Lock, host, Settings.ACTION_SETTINGS)
    Tile("Apps", Icons.Rounded.Apps, "${model.apps.size} installed") { go(Page.AppList) }
    SystemTile("Remotes & accessories", Icons.Rounded.SettingsRemote, host, "com.google.android.intent.action.CONNECT_INPUT")
    Tile("Accessibility", Icons.Rounded.Accessibility, "Captions, contrast") { go(Page.Access) }
    Tile("System", Icons.Rounded.Info, "About, storage, updates, language") { go(Page.System) }
}

@Composable
private fun JellyfinPage(model: HomeModel, host: SettingsHost, go: (Page) -> Unit) {
    val s = model.session
    if (s == null) {
        Tile("Connect Jellyfin", Icons.Rounded.PlayCircle, "Adds Continue Watching, Next Up and your libraries") { go(Page.Connect) }
        return
    }
    val now = listOfNotNull(model.player, Apps.MOONFIN, Apps.JELLYFIN).firstOrNull(host.installed)
    Tile(
        "Play with", Icons.Rounded.PlayArrow,
        if (now == null) "Install Moonfin or Jellyfin from the Play Store" else "${s.userName} on ${s.serverName}",
        when (now) { Apps.MOONFIN -> "Moonfin"; Apps.JELLYFIN -> "Jellyfin"; else -> "Not installed" },
    ) {
        if (host.installed(Apps.MOONFIN) && host.installed(Apps.JELLYFIN)) {
            model.choosePlayer(if (now == Apps.MOONFIN) Apps.JELLYFIN else Apps.MOONFIN)
        }
    }
    model.problem?.let { Tile("Connect again", Icons.Rounded.PlayCircle, it) { go(Page.Connect) } }
    Tile("Sign out", Icons.AutoMirrored.Rounded.Logout, s.serverName) { model.connect(null) }
}

@Composable
private fun HomeScreen(model: HomeModel, host: SettingsHost, go: (Page) -> Unit) {
    Tile("Layout", Icons.Rounded.Dashboard, model.layout.detail, model.layout.label) {
        model.chooseLayout(HomeLayout.entries[(model.layout.ordinal + 1) % HomeLayout.entries.size])
    }
    if (model.layout == HomeLayout.Moonfin) {
        Tile("Featured banner", Icons.Rounded.ViewCarousel, "Random picks from your own Jellyfin", onOff(model.showHero)) { model.toggleHero() }
    }
    if (model.suggesters.isNotEmpty()) Tile(
        "For You", Icons.Rounded.Recommend, "Choose which apps are in it",
        "${model.suggesters.count { it.first !in model.notForYou }} of ${model.suggesters.size}",
    ) { go(Page.ForYou) }
    Tile(
        "Lists other apps share", Icons.Rounded.History, "Their Continue Watching, and suggestions in For You",
        if (model.otherApps && !host.listingsAllowed()) "Allow" else onOff(model.otherApps),
    ) { if (model.otherApps && !host.listingsAllowed()) host.askListings() else model.toggleOtherApps() }
    Tile(
        "Remember what I watch", Icons.Rounded.PlayCircle, "For apps that don't share a list. Stays on this device",
        host.rememberValue(model),
    ) { host.toggleRemember(model) }
    Tile("Hold Home for settings", Icons.Rounded.TouchApp, "In every app", onOff(host.tv.holdHome)) {
        host.needsSecure { host.tv.holdHome = !host.tv.holdHome }
    }
    Tile("Run setup again", Icons.Rounded.RestartAlt, "Changes nothing until you do") { host.runSetup() }
    SystemTile("Default home app", Icons.Rounded.Home, host, Settings.ACTION_HOME_SETTINGS)
}

@Composable
private fun ForYouPage(model: HomeModel) {
    model.suggesters.forEach { (id, name) ->
        val icon = model.apps.firstOrNull { it.packageName == id }?.icon
        Tile(name, if (icon == null) Icons.Rounded.PlayCircle else null, value = onOff(id !in model.notForYou), picture = icon) { model.toggleForYou(id) }
    }
}

@Composable
private fun Network(host: SettingsHost) {
    val (name, ip) = host.tv.network
    Tile(name, Icons.Rounded.Wifi, if (ip.isEmpty()) "" else "This device's address: $ip") { host.tv.refresh() }
    SystemTile("Choose a Wi-Fi network", Icons.Rounded.Wifi, host, Settings.ACTION_WIFI_SETTINGS)
}

@Composable
private fun Display(host: SettingsHost, go: (Page) -> Unit) {
    val tv = host.tv
    val volume = tv.volume
    if (volume == null) Tile("Volume", Icons.AutoMirrored.Rounded.VolumeUp, "Your television or receiver sets it") {}
    else {
        Tile("Volume up", Icons.AutoMirrored.Rounded.VolumeUp, value = volume) { tv.changeVolume(true) }
        Tile("Volume down", Icons.AutoMirrored.Rounded.VolumeDown, value = volume) { tv.changeVolume(false) }
    }
    Tile("Click sounds", Icons.Rounded.TouchApp, value = onOff(tv.clicks)) { host.needsWrite { tv.clicks = !tv.clicks } }
    Tile("Text size in other apps", Icons.Rounded.FormatSize, value = "${(tv.textSize * 100).toInt()}%") {
        host.needsWrite { tv.textSize = next(listOf(0.85f, 1f, 1.15f, 1.3f), tv.textSize) }
    }
    Tile("Screensaver", Icons.Rounded.Wallpaper) { go(Page.Saver) }
    // One page on Android TV, which only answers to the sound action.
    SystemTile("Resolution, HDR, surround sound", Icons.Rounded.Tv, host, Settings.ACTION_SOUND_SETTINGS)
}

@Composable
private fun Saver(model: HomeModel, host: SettingsHost) {
    val tv = host.tv
    Tile("Moonhome screensaver", Icons.Rounded.Wallpaper, "Pictures from your Jellyfin, with a clock", onOff(tv.screensaverOn)) {
        host.toggleSaver(model)
    }
    Tile("Show it now", Icons.Rounded.PlayArrow) { host.previewSaver() }
    val idle = tv.idleMinutes
    Tile("Start after", Icons.Rounded.Timer, value = if (idle == null || idle > 24 * 60) "Never" else "$idle min") {
        host.needsWrite { tv.idleMinutes = next(listOf(2, 5, 10, 15, 30), idle ?: 0) }
    }
    Tile("Pictures", Icons.Rounded.Image, "Off shows only the clock", onOff(model.saverPictures)) { model.toggleSaverPictures() }
    Tile("Dimming", Icons.Rounded.Brightness4, value = "${model.saverDim}%") { model.changeSaverDim(next(listOf(0, 15, 30, 45, 60), model.saverDim)) }
}

@Composable
private fun OneApp(app: AppEntry, model: HomeModel, host: SettingsHost, back: () -> Unit) {
    val hidden = app.packageName in model.hidden
    // Uninstalled from the page this opens.
    LaunchedEffect(model.apps) { if (model.apps.none { it.packageName == app.packageName }) back() }
    Tile("Open", Icons.Rounded.PlayArrow) { host.open(Apps.launchIntent(app)) }
    Tile("On home screen", Icons.Rounded.Home, value = if (hidden) "No" else "Yes") { model.setHidden(app.packageName, !hidden) }
    Tile("Storage, permissions, force stop", Icons.Rounded.Storage, value = OUT) { host.open(Apps.infoIntent(app.packageName)) }
    if (!app.system) Tile("Uninstall", Icons.Rounded.Delete) { host.open(Apps.uninstallIntent(app.packageName)) }
}

@Composable
private fun Access(host: SettingsHost) {
    val tv = host.tv
    Tile("Captions", Icons.Rounded.ClosedCaption, "In apps that follow Android's setting", onOff(tv.captions)) { host.needsSecure { tv.captions = !tv.captions } }
    Tile("High contrast text", Icons.Rounded.Contrast, value = onOff(tv.contrastText)) { host.needsSecure { tv.contrastText = !tv.contrastText } }
    SystemTile("TalkBack and more", Icons.Rounded.Accessibility, host, Settings.ACTION_ACCESSIBILITY_SETTINGS)
}

@Composable
private fun SystemPage(host: SettingsHost, go: (Page) -> Unit) {
    val tv = host.tv
    val (free, total, used) = tv.storage
    Tile("About", Icons.Rounded.Info) { go(Page.About) }
    Tile("Storage", Icons.Rounded.Storage, "$free free of $total", value = OUT, bar = used) { host.open(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
    Tile("Memory", Icons.Rounded.DeveloperMode, tv.memory) { tv.refresh() }
    Tile("24-hour clock", Icons.Rounded.Schedule, value = onOff(tv.clock24)) { host.toggleClock() }
    SystemTile("Date & time", Icons.Rounded.Schedule, host, Settings.ACTION_DATE_SETTINGS)
    SystemTile("Language", Icons.Rounded.Language, host, Settings.ACTION_LOCALE_SETTINGS)
    SystemTile("Software update", Icons.Rounded.SystemUpdate, host, "android.settings.SYSTEM_UPDATE_SETTINGS")
    SystemTile("Power & energy", Icons.Rounded.Bolt, host, "com.google.android.tv.settings.energymodes")
    SystemTile("Developer options", Icons.Rounded.DeveloperMode, host, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    SystemTile("All of Google's settings", Icons.Rounded.Tv, host, Settings.ACTION_SETTINGS)
}

// ---- Pieces ----

private const val OUT = "\u2197"
private const val FROM_COMPUTER = "This needs a one-time permission. Running ./tv.sh install on your computer gives it."

private fun onOff(on: Boolean) = if (on) "On" else "Off"
private fun <T : Comparable<T>> next(steps: List<T>, now: T) = steps.firstOrNull { it > now } ?: steps.first()

private fun SettingsHost.needsSecure(block: () -> Unit) = if (tv.canSecure) block() else say(FROM_COMPUTER)
private fun SettingsHost.needsWrite(block: () -> Unit) {
    if (tv.canWrite) block() else if (!open(tv.allowWriting())) say(FROM_COMPUTER)
}

// Shared with the first-run setup.
fun SettingsHost.rememberValue(model: HomeModel) = if (model.remember && !trackingAllowed()) "Allow" else onOff(model.remember)
fun SettingsHost.toggleRemember(model: HomeModel) {
    if (!model.remember || trackingAllowed()) model.toggleRemember()
    else if (!open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) say(FROM_COMPUTER)
}
fun SettingsHost.toggleSaver(model: HomeModel) {
    if (tv.canSecure) tv.setScreensaver(!tv.screensaverOn, model.prefs)
    // Choosing it by hand works without the grant, where the TV has the page.
    else if (!open(Intent(Settings.ACTION_DREAM_SETTINGS))) say(FROM_COMPUTER)
}
fun SettingsHost.toggleClock() = needsWrite { tv.clock24 = !tv.clock24 }

/** Something only Google's settings app may change, so this opens its page. */
@Composable
private fun SystemTile(title: String, icon: ImageVector, host: SettingsHost, action: String) =
    Tile(title, icon, "Opens Google's page", OUT) {
        if (!host.open(Intent(action)) && !host.open(Intent(Settings.ACTION_SETTINGS))) host.say("This device has no page for that")
    }

@Composable
private fun Tile(
    title: String,
    icon: ImageVector? = null,
    detail: String? = null,
    value: String? = null,
    picture: ImageBitmap? = null,
    bar: Float? = null,
    onClick: () -> Unit,
) {
    val (page, focus) = LocalPage.current
    val me = remember { FocusRequester() }
    remember { if (focus.first == null) focus.first = me }
    LaunchedEffect(Unit) {
        val last = focus.last[page]
        if (!focus.claimed && (last == null || last == title)) {
            focus.claimed = true
            delay(20)
            runCatching { me.requestFocus() }
        }
    }
    var focused by remember { mutableStateOf(false) }
    val fill by animateColorAsState(if (focused) Color.White else Color.Transparent, tween(120), label = "tile")
    val ink = if (focused) Color.Black.copy(alpha = 0.87f) else Color.White
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(fill).focusRequester(me)
            .press({ focused = it; if (it) focus.last[page] = title }, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = if (focused) Color.Black.copy(0.54f) else Color.White.copy(0.78f))
        if (picture != null) Image(picture, null, Modifier.size(32.dp).clip(CircleShape))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = ink, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrEmpty()) Text(detail, fontSize = 12.sp, lineHeight = 16.sp, color = ink.copy(alpha = if (focused) 0.54f else 0.7f))
            if (bar != null) Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Moon.inputBorder)) {
                Box(Modifier.fillMaxWidth(bar).height(4.dp).background(Moon.accent))
            }
        }
        if (value == OUT) Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp), tint = ink.copy(alpha = 0.5f))
        else if (value != null) Text(value, fontSize = 14.sp, color = if (focused) ink else Moon.accent, fontWeight = FontWeight.SemiBold)
    }
}
