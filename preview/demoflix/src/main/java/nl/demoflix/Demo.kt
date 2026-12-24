package nl.demoflix

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.widget.TextView

/**
 * "Plays" a film. Extras: title, subtitle, minutes (length), at (start minute),
 * and mute to say nothing about what's playing, as some services do.
 */
class Player : Activity() {
    private var session: MediaSession? = null
    private var playing = true
    private var position = 0L
    private var since = 0L

    override fun onCreate(state: Bundle?) { super.onCreate(state); play(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); play(intent) }

    private fun play(i: Intent) {
        val title = i.getStringExtra("title") ?: "The Glass Coast"
        val subtitle = i.getStringExtra("subtitle") ?: "S1 E4 · Landfall"
        val mute = i.getBooleanExtra("mute", false)
        position = i.getIntExtra("at", 20) * 60_000L
        val s = session ?: MediaSession(this, "demoflix").also { session = it }
        s.setMetadata(MediaMetadata.Builder().apply {
            if (!mute) {
                putString(MediaMetadata.METADATA_KEY_TITLE, title)
                putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                putLong(MediaMetadata.METADATA_KEY_DURATION, i.getIntExtra("minutes", 52) * 60_000L)
                putBitmap(MediaMetadata.METADATA_KEY_ART, picture(title.hashCode()))
            }
        }.build())
        s.isActive = true
        playing = true
        report()
        setContentView(TextView(this).apply {
            text = "DemoFlix\n\nPlaying: ${if (mute) "(not telling)" else "$title\n$subtitle"}\n\nOK pauses, Back stops"
            textSize = 28f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(59, 18, 97))
        })
    }

    private fun report(state: Int = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED) {
        since = System.currentTimeMillis()
        session?.setPlaybackState(PlaybackState.Builder().setState(state, position, if (playing) 1f else 0f).build())
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return super.onKeyDown(code, event)
        if (playing) position += System.currentTimeMillis() - since
        playing = !playing
        report()
        return true
    }

    override fun onDestroy() {
        // What real apps do on the way out: position back to 0, session gone.
        position = 0; playing = false
        report(PlaybackState.STATE_STOPPED)
        session?.release()
        super.onDestroy()
    }

    private fun picture(seed: Int): Bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888).also {
        val hue = Math.floorMod(seed, 360).toFloat()
        Canvas(it).drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 960f, 540f, Color.HSVToColor(floatArrayOf(hue, .7f, .8f)), Color.HSVToColor(floatArrayOf((hue + 60) % 360, .8f, .15f)), Shader.TileMode.CLAMP)
        })
    }
}

/** Android's Watch Next table, with rows from a second pretend service. */
class Listings : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
        // The real one refuses this from ordinary apps.
        if (!selection.isNullOrEmpty()) throw SecurityException("Selection not allowed for $uri")
        val on = context!!.getSharedPreferences("x", 0).getBoolean("share", false)
        if (uri.lastPathSegment == "channel") return MatrixCursor(arrayOf("_id", "package_name", "display_name")).apply {
            if (on) addRow(arrayOf<Any?>(7, context!!.packageName, "Popular now"))
        }
        if (uri.lastPathSegment == "preview_program") return MatrixCursor(arrayOf(
            "_id", "package_name", "channel_id", "weight", "title", "short_description", "intent_uri", "browsable", "type", "release_date",
        )).apply {
            if (on) listOf(
                Triple("Night Ferry", 0, "2024"),
                // Two that the pretend Jellyfin has as well, and a remake that it doesn't.
                Triple("PAPER TIGERS CLUB (2021)", 0, "2021-05-01"), Triple("Low Tide", 1, "2025"), Triple("Nightjar", 0, "1987"),
            ).forEachIndexed { i, (t, type, date) ->
                val go = Intent(context, Player::class.java).putExtra("title", t).putExtra("at", 0)
                addRow(arrayOf<Any?>(50 + i, context!!.packageName, 7, 10 - i, t, "Suggested by a pretend streaming service.", go.toUri(Intent.URI_INTENT_SCHEME), 1, type, date))
            }
        }
        val c = MatrixCursor(arrayOf(
            "_id", "package_name", "title", "episode_title", "season_display_number", "episode_display_number", "short_description",
            "poster_art_uri", "intent_uri", "last_playback_position_millis", "duration_millis", "last_engagement_time_utc_millis", "browsable",
        ))
        val now = System.currentTimeMillis()
        if (context!!.getSharedPreferences("x", 0).getBoolean("share", false)) {
            fun row(id: Int, pkg: String, title: String, intent: Intent, browsable: Int) = c.addRow(arrayOf<Any?>(
                id, pkg, title, "Second Wind", "2", "6", "Shared through Android's own Watch Next list.", null,
                intent.toUri(Intent.URI_INTENT_SCHEME), 900_000L, 3_000_000L, now - 60_000L * id, browsable,
            ))
            val ok = Intent(context, Player::class.java).putExtra("title", "Shared Show").putExtra("at", 15)
            row(1, context!!.packageName, "Shared Show", ok, 1)
            row(2, context!!.packageName, "Removed Show", ok, 0)
            // One app pointing at another app's screen, which must not open.
            row(3, context!!.packageName, "Sneaky Show", Intent().setClassName("com.android.settings", "com.android.settings.Settings"), 1)
        }
        return c
    }

    /** `content call --uri content://android.media.tv --method share --arg on` */
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        context!!.getSharedPreferences("x", 0).edit().putBoolean("share", arg == "on").commit()
        return Bundle()
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
