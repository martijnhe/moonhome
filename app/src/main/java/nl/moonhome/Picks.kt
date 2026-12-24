package nl.moonhome

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.media.tv.TvContract.PreviewPrograms

/**
 * The suggestions apps make for Android TV home screens. They choose what's in
 * them; [ForYou] mixes them into one row.
 */
object Picks {
    private const val INITIALIZE = "android.media.tv.action.INITIALIZE_PROGRAMS"

    /**
     * Apps make their rows when the home screen asks for it, once after they're
     * installed. Google's does that for its own purposes only, so ask again.
     */
    fun ask(context: Context, prefs: Prefs, installed: List<String>) {
        val asked = prefs.askedForRows.intersect(installed.toSet())
        for (pkg in installed - asked) {
            val receivers = context.packageManager.queryBroadcastReceivers(Intent(INITIALIZE).setPackage(pkg), 0)
            for (r in receivers) runCatching {
                context.sendBroadcast(
                    Intent(INITIALIZE).setComponent(ComponentName(pkg, r.activityInfo.name)).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES),
                )
            }
        }
        prefs.askedForRows = installed.toSet()
    }

    /** One list per app, in the order the app would show them. */
    fun read(context: Context, skip: Set<String>): List<List<Media>> {
        class Found(val channel: Long, val weight: Long, val item: Media)
        val found = mutableListOf<Found>()
        runCatching {
            context.contentResolver.query(PreviewPrograms.CONTENT_URI, null, null, null, null)?.use { c ->
                val channel = c.getColumnIndex(PreviewPrograms.COLUMN_CHANNEL_ID)
                val weight = c.getColumnIndex(PreviewPrograms.COLUMN_WEIGHT)
                while (c.moveToNext()) WatchNext.item(context, c, skip, "pick")?.let {
                    found += Found(if (channel >= 0) c.getLong(channel) else 0, if (weight >= 0) c.getLong(weight) else 0, it)
                }
            }
        }.onFailure { Log.w(TAG, "suggestions: $it") }
        // Counts only, to find out which services take part and what they tell.
        found.groupBy { it.item.packageName }.forEach { (pkg, l) ->
            Log.i(TAG, "suggestions from $pkg: ${l.size}, kinds ${l.groupingBy { it.item.kind }.eachCount()}, with year ${l.count { it.item.year != null }}")
        }
        return found.groupBy { it.item.packageName }.values.sortedBy { it.first().item.sourceLabel.lowercase() }.map { app ->
            app.sortedWith(compareBy<Found> { it.channel }.thenByDescending { it.weight }).map { it.item }
        }
    }

    private const val TAG = "Moonhome"
}
