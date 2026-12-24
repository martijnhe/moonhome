package nl.moonhome

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

class AppEntry(
    val packageName: String,
    val activity: String,
    val label: String,
    /** The 16:9 TV banner, for Continue Watching cards without a picture. */
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
    val system: Boolean,
)

object Apps {
    const val MOONFIN = "org.moonfin.androidtv"

    /** What plays in these comes back from the server, so it needn't be found twice. */
    val JELLYFIN_CLIENTS get() = setOf(MOONFIN, JELLYFIN, "com.github.damontecres.wholphin")
    const val JELLYFIN = "org.jellyfin.androidtv"

    /** Every app that can be opened: TV apps, then sideloaded phone apps. */
    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        fun query(category: String) =
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)

        val tv = query(Intent.CATEGORY_LEANBACK_LAUNCHER)
        // On a TV, built-in phone-style entries are clutter. Anywhere else (the
        // preview on a computer) they're all there is.
        val onTv = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val phone = query(Intent.CATEGORY_LAUNCHER).filterNot { onTv && isSystem(it) }
        return (tv + phone)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val a = info.activityInfo
                val banner = a.loadBanner(pm)
                AppEntry(
                    packageName = a.packageName,
                    activity = a.name,
                    label = info.loadLabel(pm).toString(),
                    banner = banner?.bitmap(480, 270),
                    icon = icon(info.loadIcon(pm)),
                    system = isSystem(info),
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun isSystem(info: ResolveInfo) =
        info.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0

    /**
     * A full square whose middle circle holds the whole logo; the screen cuts it
     * round. Adaptive icons are made for that, their layers reach a quarter past
     * every edge. Older icons are pictures with corners, so those shrink to fit.
     */
    private fun icon(drawable: Drawable?): ImageBitmap? = runCatching {
        if (drawable == null) return null
        val bitmap = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (drawable is AdaptiveIconDrawable) {
            listOfNotNull(drawable.background, drawable.foreground).forEach {
                it.setBounds(-ICON / 4, -ICON / 4, ICON * 5 / 4, ICON * 5 / 4)
                it.draw(canvas)
            }
            return bitmap.asImageBitmap()
        }
        val old = drawable.toBitmap(ICON, ICON)
        val corner = old.getPixel(3, 3)
        val round = Color.alpha(corner) < 128 && Color.alpha(old.getPixel(ICON / 2, 5)) > 200 && Color.alpha(old.getPixel(ICON / 8, ICON / 8)) < 128
        if (Color.alpha(corner) > 200) canvas.drawColor(corner)
        val edge = if (round) 0 else ICON * 13 / 100
        drawable.setBounds(edge, edge, ICON - edge, ICON - edge)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()

    private const val ICON = 224

    private fun Drawable.bitmap(w: Int, h: Int) = runCatching { toBitmap(w, h).asImageBitmap() }.getOrNull()

    fun installed(context: Context, pkg: String) =
        runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.isSuccess

    fun launchIntent(app: AppEntry): Intent = Intent(Intent.ACTION_MAIN)
        .setClassName(app.packageName, app.activity)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    fun infoIntent(pkg: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

    fun uninstallIntent(pkg: String): Intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))

    /** The app that will play Jellyfin items, or null if neither is there. */
    fun player(context: Context, prefs: Prefs): String? =
        listOfNotNull(prefs.player, MOONFIN, JELLYFIN).firstOrNull { installed(context, it) }

    /** Opens [id] in [player]. Only Moonfin can start playing straight away. */
    fun openJellyfin(player: String, id: String, play: Boolean, library: Boolean = false): Intent =
        if (player == MOONFIN) {
            val host = when { library -> "library"; play -> "play"; else -> "item" }
            Intent(Intent.ACTION_VIEW, Uri.parse("moonfin://$host?id=$id")).setPackage(MOONFIN)
        } else {
            Intent(Intent.ACTION_MAIN)
                .setClassName(JELLYFIN, "$JELLYFIN.ui.startup.StartupActivity")
                .putExtra("ItemId", id)
                .putExtra("ItemIsUserView", library)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
