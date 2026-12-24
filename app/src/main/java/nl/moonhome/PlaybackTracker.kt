package nl.moonhome

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.scale
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Something watched in another app, as this launcher saw it play. */
data class Watched(
    val pkg: String,
    /** Empty when the app doesn't say what's playing. */
    val title: String,
    val subtitle: String,
    val position: Long,
    val duration: Long,
    val art: String?,
    val at: Long,
) {
    val key get() = "$pkg|$title|$subtitle"
    val fraction get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null
}

/** The remembered list. It stays in this app's private storage. */
object WatchLog {
    private const val PER_APP = 3
    private const val KEEP_MS = 60L * 24 * 60 * 60 * 1000

    var items by mutableStateOf<List<Watched>>(emptyList()); private set
    private var file: File? = null

    fun load(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "watched.json").also { file = it }
        items = runCatching {
            val a = JSONArray(f.readText())
            List(a.length()) { i ->
                a.getJSONObject(i).run {
                    Watched(
                        getString("pkg"), getString("title"), getString("subtitle"), getLong("position"),
                        getLong("duration"), if (isNull("art")) null else getString("art"), getLong("at"),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun put(w: Watched, write: Boolean) {
        val now = System.currentTimeMillis()
        val perApp = mutableMapOf<String, Int>()
        items = (listOf(w) + items.filter { it.key != w.key })
            .filter { now - it.at < KEEP_MS && perApp.merge(it.pkg, 1, Int::plus)!! <= PER_APP }
        if (write) save()
    }

    fun remove(key: String) {
        if (items.none { it.key == key }) return
        items = items.filter { it.key != key }
        save()
    }

    fun clear() { items = emptyList(); save() }

    fun save() {
        val f = file ?: return
        val json = JSONArray(items.map {
            JSONObject().put("pkg", it.pkg).put("title", it.title).put("subtitle", it.subtitle).put("position", it.position)
                .put("duration", it.duration).put("art", it.art ?: JSONObject.NULL).put("at", it.at)
        })
        // Written beside and renamed, so losing power halfway can't empty the list.
        runCatching {
            val part = File(f.path + ".part")
            part.writeText(json.toString())
            part.renameTo(f)
        }
        val used = items.mapNotNull { it.art }.toSet()
        artFolder(f.parentFile!!).listFiles()?.forEach { if (it.path !in used) it.delete() }
    }

    fun artFolder(files: File) = File(files, "art").apply { mkdirs() }
}

/**
 * Remembers what plays in streaming apps, for the many that only tell Google
 * what you were watching.
 *
 * Android shows playing media only to an app with notification access, which
 * is why this is a notification listener. It never reads a notification.
 */
class PlaybackTracker : NotificationListenerService(), MediaSessionManager.OnActiveSessionsChangedListener {
    private val handler = Handler(Looper.getMainLooper())
    private val tracked = mutableMapOf<MediaSession.Token, Session>()
    private lateinit var prefs: Prefs

    override fun onListenerConnected() {
        prefs = Prefs(this)
        WatchLog.load(this)
        val manager = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, PlaybackTracker::class.java)
        manager.removeOnActiveSessionsChangedListener(this)
        manager.addOnActiveSessionsChangedListener(this, me, handler)
        onActiveSessionsChanged(manager.getActiveSessions(me))
    }

    override fun onListenerDisconnected() {
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(this)
        tracked.values.forEach { it.stop() }
        tracked.clear()
    }

    override fun onActiveSessionsChanged(controllers: List<MediaController>?) {
        val now = controllers.orEmpty().filter { wanted(it.packageName) }.associateBy { it.sessionToken }
        (tracked.keys - now.keys).forEach { tracked.remove(it)?.stop() }
        now.forEach { (token, controller) -> tracked.getOrPut(token) { Session(controller).apply { start() } } }
    }

    /** TV apps that aren't Jellyfin players (the server tells us those) or music. */
    private fun wanted(pkg: String): Boolean {
        if (pkg == packageName || pkg in Apps.JELLYFIN_CLIENTS) return false
        if (packageManager.getLeanbackLaunchIntentForPackage(pkg) == null) return false
        val info = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return false
        return info.category != ApplicationInfo.CATEGORY_AUDIO && info.category != ApplicationInfo.CATEGORY_GAME && pkg !in MUSIC
    }

    private inner class Session(private val controller: MediaController) : MediaController.Callback() {
        private val pkg = controller.packageName
        private val label = packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
        private var last: Watched? = null
        private var played = 0L
        private var sampledAt = 0L
        private var savedAt = 0L

        private val tick = object : Runnable {
            override fun run() { sample(); handler.postDelayed(this, 10_000) }
        }

        fun start() { controller.registerCallback(this, handler); tick.run() }

        fun stop() {
            handler.removeCallbacks(tick)
            controller.unregisterCallback(this)
            WatchLog.save()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) = sample()
        override fun onMetadataChanged(metadata: MediaMetadata?) = sample()
        override fun onSessionDestroyed() { tracked.remove(controller.sessionToken)?.stop() }

        private fun sample() {
            val state = controller.playbackState ?: return
            val playing = state.state == PlaybackState.STATE_PLAYING
            // When it stops, many apps report position 0. The last good one stands.
            if (!playing && state.state != PlaybackState.STATE_PAUSED) { sampledAt = 0; return }
            if (!prefs.remember) return

            val now = SystemClock.elapsedRealtime()
            val drift = if (playing && state.lastPositionUpdateTime > 0) {
                ((now - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
            } else 0
            val position = (state.position + drift).coerceAtLeast(0)
            val meta = controller.metadata
            val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0
            val title = text(meta, MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE)
                .takeUnless { it.equals(label, ignoreCase = true) }.orEmpty()
            val subtitle = if (title.isEmpty()) "" else text(
                meta, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM, MediaMetadata.METADATA_KEY_ARTIST,
            ).takeUnless { it == title }.orEmpty()

            val before = last
            var next = Watched(pkg, title, subtitle, position, duration, before?.art, System.currentTimeMillis())
            if (before != null && before.key != next.key) {
                // Went on to the next episode: the one before is done with.
                if ((before.fraction ?: 0f) > 0.85f) WatchLog.remove(before.key)
                played = 0
                next = next.copy(art = null)
            } else if (playing && sampledAt > 0) played += now - sampledAt
            sampledAt = if (playing) now else 0

            last = next
            // Trailers, previews and short clips aren't something to continue.
            if (played < MIN_PLAYED_MS || duration in 1..<MIN_LENGTH_MS) return
            if ((next.fraction ?: 0f) > 0.95f) { WatchLog.remove(next.key); return }
            if (next.art == null) next = next.copy(art = art(meta, next.key)).also { last = it }

            val write = !playing || now - savedAt > 30_000
            if (write) savedAt = now
            WatchLog.put(next, write)
        }

        private fun text(meta: MediaMetadata?, vararg keys: String) =
            keys.firstNotNullOfOrNull { k -> meta?.getText(k)?.toString()?.trim()?.ifEmpty { null } }.orEmpty()

        private fun art(meta: MediaMetadata?, key: String): String? {
            if (meta == null) return null
            for (k in ART_URIS) {
                val uri = meta.getString(k)
                if (uri != null && uri.startsWith("http")) return uri
            }
            val bitmap = ART_BITMAPS.firstNotNullOfOrNull { meta.getBitmap(it) } ?: return null
            return runCatching {
                val file = File(WatchLog.artFolder(filesDir), "${Integer.toHexString(key.hashCode())}.jpg")
                val small = if (bitmap.width > 640) bitmap.scale(640, 640 * bitmap.height / bitmap.width) else bitmap
                file.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                file.path
            }.getOrNull()
        }
    }

    companion object {
        private const val MIN_PLAYED_MS = 60_000L
        private const val MIN_LENGTH_MS = 10 * 60_000L
        private val MUSIC = setOf("com.spotify.tv.android", "com.google.android.youtube.tvmusic", "com.amazon.music.tv", "deezer.android.tv")
        private val ART_URIS = listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
        private val ART_BITMAPS = listOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON, MediaMetadata.METADATA_KEY_ALBUM_ART)

        fun allowed(context: Context): Boolean = android.provider.Settings.Secure
            .getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }

        /** Cards for apps in [skip] are left out: those share a better list themselves. */
        fun media(context: Context, items: List<Watched>, skip: Set<String>): List<Media> = items.filter { it.pkg !in skip }.mapNotNull { w ->
            val label = runCatching {
                context.packageManager.run { getApplicationLabel(getApplicationInfo(w.pkg, 0)).toString() }
            }.getOrNull() ?: return@mapNotNull null
            Media(
                key = "seen:${w.key}",
                packageName = w.pkg,
                watchedKey = w.key,
                sourceLabel = label,
                title = w.title.ifEmpty { label },
                lead = if (w.title.isEmpty()) "Carry on where you left off" else w.subtitle,
                runtimeMinutes = (w.duration / 60_000).toInt().takeIf { it > 0 },
                poster = w.art, wide = w.art, backdrop = w.art,
                progress = w.fraction,
                minutesLeft = if (w.duration > 0) ((w.duration - w.position) / 60_000).toInt() else null,
                lastPlayed = w.at,
            )
        }

        fun launch(context: Context, pkg: String): Intent? = context.packageManager.run {
            getLeanbackLaunchIntentForPackage(pkg) ?: getLaunchIntentForPackage(pkg)
        }
    }
}
