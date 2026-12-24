package nl.moonhome

import android.Manifest
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The device's own settings, as far as an ordinary app may touch them. What
 * needs WRITE_SECURE_SETTINGS works after `tv.sh install` has granted it.
 */
class Tv(private val context: Context) {
    private val resolver = context.contentResolver
    private val audio = context.getSystemService(AudioManager::class.java)

    /** Read by everything below, so changing a setting redraws the menu. */
    private var changes by mutableIntStateOf(0)
    fun refresh() { changes++ }

    val canSecure get() =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    val canWrite get() = Settings.System.canWrite(context)

    private fun <T> read(block: () -> T): T? { changes; return runCatching(block).getOrNull() }
    private fun write(block: () -> Unit): Boolean = runCatching(block).isSuccess.also { refresh() }

    // ---- Screensaver ----

    private val dream = ComponentName(context, MoonDream::class.java).flattenToString()

    val screensaverOn get() = read {
        Settings.Secure.getInt(resolver, "screensaver_enabled", 0) == 1 &&
            ComponentName.unflattenFromString(Settings.Secure.getString(resolver, "screensaver_components").orEmpty())
                ?.packageName == context.packageName
    } ?: false

    /** Turning it off puts back the screensaver that was there before. */
    fun setScreensaver(on: Boolean, prefs: Prefs): Boolean = write {
        if (on) {
            val before = runCatching { Settings.Secure.getString(resolver, "screensaver_components") }.getOrNull()
            if (before != dream) prefs.oldScreensaver = before
            Settings.Secure.putString(resolver, "screensaver_components", dream)
            Settings.Secure.putInt(resolver, "screensaver_enabled", 1)
            Settings.Secure.putInt(resolver, "screensaver_activate_on_sleep", 1)
        } else Settings.Secure.putString(resolver, "screensaver_components", prefs.oldScreensaver)
    }

    /** Minutes without a key press before the screensaver starts. */
    var idleMinutes: Int?
        get() = read { Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT) / 60_000 }
        set(v) { write { Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, v!! * 60_000) } }

    // ---- Holding Home ----

    private val holdHomeName = ComponentName(context, HoldHome::class.java)
    private fun services() = Settings.Secure.getString(resolver, "enabled_accessibility_services").orEmpty()
        .split(':').filter { it.isNotEmpty() && it != "null" }

    /** Other accessibility services in the list, like TalkBack, stay as they are. */
    var holdHome: Boolean
        get() = read { services().any { ComponentName.unflattenFromString(it) == holdHomeName } } ?: false
        set(v) {
            write {
                val others = services().filter { ComponentName.unflattenFromString(it) != holdHomeName }
                val now = if (v) others + holdHomeName.flattenToString() else others
                Settings.Secure.putString(resolver, "enabled_accessibility_services", now.joinToString(":"))
                if (v) Settings.Secure.putInt(resolver, "accessibility_enabled", 1)
                else if (others.isEmpty()) Settings.Secure.putInt(resolver, "accessibility_enabled", 0)
            }
        }

    // ---- Accessibility and display ----

    var captions: Boolean
        get() = read { Settings.Secure.getInt(resolver, "accessibility_captioning_enabled", 0) == 1 } ?: false
        set(v) { write { Settings.Secure.putInt(resolver, "accessibility_captioning_enabled", if (v) 1 else 0) } }

    var contrastText: Boolean
        get() = read { Settings.Secure.getInt(resolver, "high_text_contrast_enabled", 0) == 1 } ?: false
        set(v) { write { Settings.Secure.putInt(resolver, "high_text_contrast_enabled", if (v) 1 else 0) } }

    /** For other apps; Moonhome keeps Moonfin's sizes. */
    var textSize: Float
        get() = read { Settings.System.getFloat(resolver, Settings.System.FONT_SCALE, 1f) } ?: 1f
        set(v) { write { Settings.System.putFloat(resolver, Settings.System.FONT_SCALE, v) } }

    var clock24: Boolean
        get() = read { DateFormat.is24HourFormat(context) } ?: true
        set(v) { write { Settings.System.putString(resolver, Settings.System.TIME_12_24, if (v) "24" else "12") } }

    // ---- Sound ----

    /** Null when the television or receiver sets the volume. */
    val volume: String? get() = read {
        if (audio.isVolumeFixed) null
        else "${100 * audio.getStreamVolume(AudioManager.STREAM_MUSIC) / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}%"
    }

    fun changeVolume(up: Boolean) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        refresh()
    }

    var clicks: Boolean
        get() = read { Settings.System.getInt(resolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1 } ?: true
        set(v) { write { Settings.System.putInt(resolver, Settings.System.SOUND_EFFECTS_ENABLED, if (v) 1 else 0) } }

    // ---- Facts ----

    val network: Pair<String, String> get() = read {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val active = manager.activeNetwork ?: return@read "Not connected" to ""
        val can = manager.getNetworkCapabilities(active)
        val kind = when {
            can == null -> "Connected"
            can.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            else -> "Connected"
        }
        val online = can?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val ip = manager.getLinkProperties(active)?.linkAddresses?.map { it.address }
            ?.firstOrNull { it.address.size == 4 }?.hostAddress.orEmpty()
        (if (online) kind else "$kind, no internet") to ip
    } ?: ("Unknown" to "")

    val storage: Triple<String, String, Float> get() {
        val stat = StatFs(Environment.getDataDirectory().path)
        val used = 1f - stat.availableBytes.toFloat() / stat.totalBytes
        return Triple(Formatter.formatShortFileSize(context, stat.availableBytes), Formatter.formatShortFileSize(context, stat.totalBytes), used)
    }

    val memory: String get() {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return "${Formatter.formatShortFileSize(context, info.availMem)} free of ${Formatter.formatShortFileSize(context, info.totalMem)}"
    }

    val about: List<Pair<String, String>> get() {
        val up = SystemClock.elapsedRealtime() / 60_000
        return listOf(
            "Device" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "Android version" to Build.VERSION.RELEASE,
            "Security update" to Build.VERSION.SECURITY_PATCH,
            "Build" to Build.DISPLAY,
            "On for" to if (up >= 60) "${up / 60} h ${up % 60} min" else "$up min",
            "Moonhome" to context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        )
    }

    fun allowWriting(): Intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
}
