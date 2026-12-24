package nl.moonhome

import android.app.Application
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeModel(app: Application) : AndroidViewModel(app) {
    /** The home screen is showing, perhaps behind a panel. */
    var homeVisible = false

    val prefs = Prefs(app)
    val jellyfin = Jellyfin(prefs.deviceId)

    var session by mutableStateOf(prefs.session); private set
    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var hidden by mutableStateOf(prefs.hiddenApps); private set
    var featured by mutableStateOf<List<Media>>(emptyList()); private set
    var libraries by mutableStateOf<List<Library>>(emptyList()); private set
    var layout by mutableStateOf(prefs.layout); private set
    var showHero by mutableStateOf(prefs.showHero); private set
    var otherApps by mutableStateOf(prefs.otherApps); private set
    var remember by mutableStateOf(prefs.remember); private set
    var saverPictures by mutableStateOf(prefs.saverPictures); private set
    var saverDim by mutableStateOf(prefs.saverDim); private set
    var player by mutableStateOf(prefs.player); private set
    /** Why Jellyfin's rows are missing or old, or null when all is well. */
    var problem by mutableStateOf<String?>(null); private set

    /** The For You tab. Null until it has been looked up. */
    var picks by mutableStateOf<List<MediaRow>?>(null); private set
    private var picking: Job? = null

    private var resume by mutableStateOf<List<Media>>(emptyList())
    private var elsewhere by mutableStateOf<List<Media>>(emptyList())
    private var others by mutableStateOf<List<MediaRow>>(emptyList())

    val homeApps by derivedStateOf { apps.filter { it.packageName !in hidden } }

    val rows by derivedStateOf {
        buildList {
            // An app's own list opens the exact title, so it beats what we remembered.
            val sharing = elsewhere.mapNotNull { it.packageName }.toSet()
            val seen = if (remember) PlaybackTracker.media(getApplication(), WatchLog.items, sharing) else emptyList()
            val watching = (resume + elsewhere + seen).sortedByDescending { it.lastPlayed }
            if (watching.isNotEmpty()) add(MediaRow("continue", "Continue Watching", watching))
            if (layout != HomeLayout.Simple) addAll(others)
        }
    }

    private var loop: Job? = null

    init {
        WatchLog.load(app)
        reloadApps()
    }

    fun reloadApps() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { Apps.load(getApplication()) }
            val order = prefs.appOrder.withIndex().associate { (i, p) -> p to i }
            // New apps go to the end, alphabetically.
            apps = loaded.sortedBy { order[it.packageName] ?: Int.MAX_VALUE }
            withContext(Dispatchers.IO) { Picks.ask(getApplication(), prefs, loaded.map { it.packageName }) }
        }
    }

    /** Runs while the home screen is on: fresh on return, then every few minutes. */
    fun start() {
        loop?.cancel()
        loop = viewModelScope.launch {
            var first = true
            while (isActive) {
                val ok = refresh()
                // The player may still be reporting its stop position when we
                // come back, so look again shortly after.
                delay(if (!ok) 8_000 else if (first) 4_000 else 300_000)
                if (ok) first = false
            }
        }
    }

    fun stop() { loop?.cancel() }

    private suspend fun refresh(): Boolean {
        val s = session
        elsewhere = if (otherApps && WatchNext.allowed(getApplication())) {
            // These publish what Jellyfin already gave us.
            val skip = if (s != null) Apps.JELLYFIN_CLIENTS else emptySet()
            withContext(Dispatchers.IO) { WatchNext.read(getApplication(), skip) }
        } else emptyList()
        if (s == null) return true

        return try {
            resume = jellyfin.resume(s)
            coroutineScope {
                val next = async { jellyfin.nextUp(s) }
                if (libraries.isEmpty()) {
                    libraries = jellyfin.libraries(s).filter { it.type in setOf("movies", "tvshows", "homevideos", "") }
                }
                val latest = libraries.map { lib ->
                    async { MediaRow("latest:${lib.id}", "Latest ${lib.name}", jellyfin.latest(s, lib)) }
                }
                if (featured.isEmpty()) featured = jellyfin.featured(s)
                others = (listOf(MediaRow("next", "Next Up", next.await())) + latest.map { it.await() })
                    .filter { it.items.isNotEmpty() }
            }
            problem = null
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            problem = if (e.code == 401) "Jellyfin signed you out. Connect again in Settings."
            else "Jellyfin answered with error ${e.code}"
            e.code == 401
        } catch (_: Exception) {
            problem = "Can't reach ${s.serverName}. Trying again…"
            false
        }
    }

    fun loadPicks() {
        if (picking?.isActive == true) return
        picking = viewModelScope.launch {
            val s = session
            // One that fails shouldn't take the rest along.
            suspend fun <T> part(none: T, block: suspend () -> T): T =
                try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { none }

            coroutineScope {
                val fromApps = async(Dispatchers.IO) {
                    if (!otherApps || !WatchNext.allowed(getApplication())) emptyList()
                    else Picks.read(getApplication(), if (s != null) Apps.JELLYFIN_CLIENTS else emptySet())
                }
                val mine = if (s == null) null else async { part(emptyList()) { jellyfin.suggestions(s) } }
                val films = if (s == null) null else async { part(emptyList()) { jellyfin.recommendations(s) } }
                val series = if (s == null) emptyList() else
                    (resume + others.firstOrNull { it.key == "next" }?.items.orEmpty()).filter { it.seriesId != null }
                        .distinctBy { it.seriesId }.take(3)
                        .map { m -> async { MediaRow("like:${m.seriesId}", "Because you watch ${m.title}", part(emptyList()) { jellyfin.similar(s, m.seriesId!!) }) } }
                val rows = listOf(MediaRow("mine", "From your Jellyfin", mine?.await().orEmpty())) +
                    fromApps.await() + series.map { it.await() } + films?.await().orEmpty()
                picks = rows.map { r -> r.copy(items = r.items.distinctBy { it.key }) }.filter { it.items.isNotEmpty() }.distinctBy { it.key }
            }
        }
    }

    fun connect(s: Session?) {
        val old = session
        if (s == null && old != null) viewModelScope.launch { jellyfin.signOut(old) }
        prefs.session = s
        session = s
        picking?.cancel(); picks = null
        resume = emptyList(); others = emptyList(); featured = emptyList(); libraries = emptyList()
        problem = null
        start()
    }

    fun markWatched(m: Media) = change(m) { s, id -> jellyfin.markWatched(s, id) }
    fun clearProgress(m: Media) = change(m) { s, id -> jellyfin.clearProgress(s, id) }

    private fun change(m: Media, block: suspend (Session, String) -> Unit) {
        val s = session ?: return
        val id = m.jellyfinId ?: return
        viewModelScope.launch {
            try { block(s, id) } catch (e: CancellationException) { throw e } catch (_: Exception) {
                problem = "Jellyfin didn't save that change"
                return@launch
            }
            start()
        }
    }

    /** Swaps an app with its neighbour on the home row. Returns its new place. */
    fun moveApp(pkg: String, by: Int): Int {
        val visible = homeApps
        val from = visible.indexOfFirst { it.packageName == pkg }
        val to = from + by
        if (from < 0 || to !in visible.indices) return from
        val list = apps.toMutableList()
        val a = list.indexOf(visible[from])
        val b = list.indexOf(visible[to])
        list[a] = visible[to]
        list[b] = visible[from]
        apps = list
        prefs.appOrder = list.map { it.packageName }
        return to
    }

    fun setHidden(pkg: String, hide: Boolean) {
        hidden = if (hide) hidden + pkg else hidden - pkg
        prefs.hiddenApps = hidden
    }

    fun toggleSaverPictures() { saverPictures = !saverPictures; prefs.saverPictures = saverPictures }
    fun changeSaverDim(to: Int) { saverDim = to; prefs.saverDim = to }
    fun chooseLayout(to: HomeLayout) { layout = to; prefs.layout = to }
    fun toggleHero() { showHero = !showHero; prefs.showHero = showHero }
    fun toggleOtherApps() { otherApps = !otherApps; prefs.otherApps = otherApps; start() }
    /** Turning it off also forgets what was remembered. */
    fun toggleRemember() {
        remember = !remember
        prefs.remember = remember
        if (!remember) WatchLog.clear()
    }
    fun choosePlayer(pkg: String?) { player = pkg; prefs.player = pkg }

    companion object {
        private var shared: HomeModel? = null

        /** One for the whole app, so settings changed over another app show on Home too. */
        fun of(app: Application) = shared ?: HomeModel(app).also { shared = it }
    }
}
