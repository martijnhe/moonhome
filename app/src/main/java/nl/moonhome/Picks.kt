package nl.moonhome

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.media.tv.TvContract.Channels
import android.media.tv.TvContract.PreviewPrograms

/**
 * The rows of suggestions apps make for Android TV home screens. They choose
 * what's in them; this only shows them.
 */
object Picks {
    private const val INITIALIZE = "android.media.tv.action.INITIALIZE_PROGRAMS"
    private const val PER_APP = 4
    private const val PER_ROW = 20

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

    fun read(context: Context, skip: Set<String>): List<MediaRow> {
        val names = mutableMapOf<Long, String>()
        runCatching {
            context.contentResolver.query(Channels.CONTENT_URI, null, null, null, null)?.use { c ->
                val id = c.getColumnIndex(Channels._ID)
                val name = c.getColumnIndex(Channels.COLUMN_DISPLAY_NAME)
                if (id >= 0 && name >= 0) while (c.moveToNext()) c.getString(name)?.let { names[c.getLong(id)] = it }
            }
        }.onFailure { Log.w(TAG, "channels: $it") }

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
        // Counts only, to find out which services take part.
        Log.i(TAG, "suggestions per app: ${found.groupingBy { it.item.packageName }.eachCount()}, ${names.size} channels")

        return found.groupBy { it.item.packageName }.values.sortedBy { it.first().item.sourceLabel.lowercase() }.flatMap { app ->
            app.groupBy { it.channel }.entries.take(PER_APP).map { (channel, items) ->
                val label = items.first().item.sourceLabel
                val name = names[channel]?.takeUnless { it.isBlank() || it.equals(label, ignoreCase = true) }
                MediaRow(
                    "pick:$channel", if (name == null) label else "$label  ·  $name",
                    items.sortedByDescending { it.weight }.map { it.item }.take(PER_ROW),
                )
            }
        }
    }

    private const val TAG = "Moonhome"
}
