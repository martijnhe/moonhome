package nl.moonhome

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import java.util.UUID

enum class HomeLayout(val label: String, val detail: String) {
    Moonfin("Moonfin", "A big banner from your library, and details under every row."),
    Compact("Compact", "Continue Watching on top, then apps. More rows on screen at once."),
    Simple("Simple", "Big app icons, Continue Watching and For You. Nothing else."),
}

/** Everything the launcher remembers. Kept in private app storage and out of backups. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("moonhome", Context.MODE_PRIVATE)

    val deviceId: String
        get() = sp.getString("deviceId", null)
            ?: UUID.randomUUID().toString().also { id -> sp.edit { putString("deviceId", id) } }

    var session: Session?
        get() {
            val url = sp.getString("url", null) ?: return null
            val token = sp.getString("token", null) ?: return null
            val userId = sp.getString("userId", null) ?: return null
            return Session(url, token, userId, sp.getString("userName", "")!!, sp.getString("serverName", "")!!)
        }
        set(s) = sp.edit {
            putString("url", s?.url)
            putString("token", s?.token)
            putString("userId", s?.userId)
            putString("userName", s?.userName)
            putString("serverName", s?.serverName)
        }

    /** Package names in the order the user put them. */
    var appOrder: List<String>
        get() = JSONArray(sp.getString("appOrder", "[]")).let { a -> List(a.length()) { a.getString(it) } }
        set(v) = sp.edit { putString("appOrder", JSONArray(v).toString()) }

    var hiddenApps: Set<String>
        get() = sp.getStringSet("hiddenApps", emptySet())!!.toSet()
        set(v) = sp.edit { putStringSet("hiddenApps", v) }

    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) = sp.edit { putBoolean("setupDone", v) }

    /** Whether [HoldHome] has been turned on once. After that it's the user's choice. */
    var holdHomeSet: Boolean
        get() = sp.getBoolean("holdHomeSet", false)
        set(v) = sp.edit { putBoolean("holdHomeSet", v) }

    /** Apps that were asked to make their rows of suggestions. */
    var askedForRows: Set<String>
        get() = sp.getStringSet("askedForRows", emptySet())!!.toSet()
        set(v) = sp.edit { putStringSet("askedForRows", v) }

    /** What the user keeps out of For You: package names, or [HomeModel.JELLYFIN]. */
    var notForYou: Set<String>
        get() = sp.getStringSet("notForYou", emptySet())!!.toSet()
        set(v) = sp.edit { putStringSet("notForYou", v) }

    var layout: HomeLayout
        get() = HomeLayout.entries.firstOrNull { it.name == sp.getString("layout", null) } ?: HomeLayout.Moonfin
        set(v) = sp.edit { putString("layout", v.name) }

    var showHero: Boolean
        get() = sp.getBoolean("showHero", true)
        set(v) = sp.edit { putBoolean("showHero", v) }

    var otherApps: Boolean
        get() = sp.getBoolean("otherApps", true)
        set(v) = sp.edit { putBoolean("otherApps", v) }

    /** Whether to remember what plays in other apps. */
    var remember: Boolean
        get() = sp.getBoolean("remember", true)
        set(v) = sp.edit { putBoolean("remember", v) }

    var saverPictures: Boolean
        get() = sp.getBoolean("saverPictures", true)
        set(v) = sp.edit { putBoolean("saverPictures", v) }

    /** Percent. Moonfin's default. */
    var saverDim: Int
        get() = sp.getInt("saverDim", 30)
        set(v) = sp.edit { putInt("saverDim", v) }

    /** The screensaver that was set before Moonhome's. */
    var oldScreensaver: String?
        get() = sp.getString("oldScreensaver", null)
        set(v) = sp.edit { putString("oldScreensaver", v) }

    /** Package that plays Jellyfin items, or null to pick whichever is installed. */
    var player: String?
        get() = sp.getString("player", null)
        set(v) = sp.edit { putString("player", v) }

    var askedListings: Boolean
        get() = sp.getBoolean("askedListings", false)
        set(v) = sp.edit { putBoolean("askedListings", v) }
}

data class Session(
    val url: String,
    val token: String,
    val userId: String,
    val userName: String,
    val serverName: String,
)
