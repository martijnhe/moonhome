package nl.moonhome

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.util.Log
import android.media.tv.TvContract.WatchNextPrograms

const val READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"

/**
 * What other apps put in Android TV's own Continue Watching list. Any app with
 * READ_TV_LISTINGS may read it, unless the publishing app opted out. Not
 * every service fills it: [PlaybackTracker] is for the ones that don't.
 */
object WatchNext {
    fun allowed(context: Context) =
        context.checkSelfPermission(READ_TV_LISTINGS) == PackageManager.PERMISSION_GRANTED

    fun read(context: Context, skipPackages: Set<String>): List<Media> = runCatching {
        // The provider refuses a selection from ordinary apps, so filter here.
        context.contentResolver.query(WatchNextPrograms.CONTENT_URI, null, null, null, null)?.use { c ->
            buildList { while (c.moveToNext()) item(context, c, skipPackages, "wn")?.let(::add) }
                .also { Log.i("Moonhome", "watch next per app: ${it.groupingBy { m -> m.packageName }.eachCount()}") }
        }
    }.getOrNull().orEmpty()

    /** Also reads suggestions: both tables name these columns alike. */
    fun item(context: Context, c: Cursor, skip: Set<String>, prefix: String): Media? {
        fun text(name: String) = c.getColumnIndex(name).takeIf { it >= 0 }?.let(c::getString)?.ifEmpty { null }
        fun long(name: String) = c.getColumnIndex(name).takeIf { it >= 0 }?.let(c::getLong) ?: 0L

        val pkg = text(WatchNextPrograms.COLUMN_PACKAGE_NAME) ?: return null
        if (pkg in skip || pkg == context.packageName) return null
        if (long(WatchNextPrograms.COLUMN_BROWSABLE) == 0L) return null
        val intentUri = text(WatchNextPrograms.COLUMN_INTENT_URI) ?: return null
        val label = runCatching {
            context.packageManager.run { getApplicationLabel(getApplicationInfo(pkg, 0)).toString() }
        }.getOrNull() ?: return null // Uninstalled since.

        val duration = long(WatchNextPrograms.COLUMN_DURATION_MILLIS)
        val position = long(WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS)
        val season = text(WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER)
        val episode = text(WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER)
        val art = text(WatchNextPrograms.COLUMN_POSTER_ART_URI)
        return Media(
            key = "$prefix:${long(WatchNextPrograms._ID)}",
            packageName = pkg,
            intentUri = intentUri,
            sourceLabel = label,
            title = text(WatchNextPrograms.COLUMN_TITLE) ?: label,
            kind = when (text(WatchNextPrograms.COLUMN_TYPE)?.toIntOrNull()) {
                // Disney+ and Prime Video call their films and series clips.
                null, WatchNextPrograms.TYPE_CLIP, WatchNextPrograms.TYPE_EVENT -> null
                WatchNextPrograms.TYPE_MOVIE -> Kind.Movie
                WatchNextPrograms.TYPE_TV_SERIES, WatchNextPrograms.TYPE_TV_SEASON, WatchNextPrograms.TYPE_TV_EPISODE -> Kind.Series
                else -> Kind.Other
            },
            year = text(WatchNextPrograms.COLUMN_RELEASE_DATE)?.take(4)?.toIntOrNull()?.takeIf { it in 1880..2100 },
            lead = listOfNotNull(
                if (season != null && episode != null) "S$season E$episode" else null,
                text(WatchNextPrograms.COLUMN_EPISODE_TITLE),
            ).joinToString("  ·  "),
            overview = text(WatchNextPrograms.COLUMN_SHORT_DESCRIPTION) ?: "",
            runtimeMinutes = (duration / 60_000).toInt().takeIf { it > 0 },
            poster = art,
            wide = art,
            backdrop = art,
            progress = if (duration > 0 && position > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null,
            minutesLeft = if (position in 1..<duration) ((duration - position) / 60_000).toInt() else null,
            lastPlayed = long(WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS),
        )
    }

    /**
     * The intent an item opens, or null if it isn't safe to run. It was written
     * by another app but starts with our identity, so it may only lead back
     * into the app that published it.
     */
    fun intent(item: Media): Intent? {
        val pkg = item.packageName ?: return null
        val intent = runCatching { Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
        intent.selector = null
        intent.clipData = null
        val target = intent.component?.packageName ?: intent.`package`
        if (target != null && target != pkg) return null
        intent.setPackage(pkg)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        return intent
    }
}
