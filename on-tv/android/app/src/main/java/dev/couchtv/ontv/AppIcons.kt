package dev.couchtv.ontv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * An app's own icon as a picture, for the home's dock (HomeActivity) and the phone remote (/api/app-icon).
 * Drawn at 256 px from the app's sharpest icon (xxxhdpi where it has one), not the TV's own density: a TV
 * runs at xhdpi, where most icons are 96 px, and those looked soft stretched over a dock tile on a big 4K
 * screen (issue #17).
 */
object AppIcons {
    private val kept = ConcurrentHashMap<String, ByteArray>()
    private val pm get() = App.instance.packageManager

    fun clear() = kept.clear()
    fun forget(pkg: String) { kept.remove(pkg) }

    fun png(pkg: String): ByteArray? {
        kept[pkg]?.let { return it }
        val ri = AppList.of(pkg)?.info
        val d = ri?.let { sharp(pkg, it.activityInfo.iconResource) }
            ?: try { sharp(pkg, pm.getApplicationInfo(pkg, 0).icon) ?: pm.getApplicationIcon(pkg) } catch (e: Exception) { return null }
        val n = 256
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        // A non-square icon (a wide wordmark) keeps its shape: fit it inside the square, centred (couch-tv #181). Android 7.1
        // and older have no AdaptiveIconDrawable class: an unguarded `is` there ends the app (couch-tv #315).
        val iw = d.intrinsicWidth; val ih = d.intrinsicHeight
        val adaptive = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && d is android.graphics.drawable.AdaptiveIconDrawable
        if (!adaptive && iw > 0 && ih > 0 && iw != ih) {
            val w = if (iw > ih) n else (n * iw / ih).coerceAtLeast(1)
            val h = if (ih > iw) n else (n * ih / iw).coerceAtLeast(1)
            d.setBounds((n - w) / 2, (n - h) / 2, (n + w) / 2, (n + h) / 2)
        } else d.setBounds(0, 0, n, n)
        d.draw(Canvas(bmp))
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it); bmp.recycle() }.toByteArray()
        kept[pkg] = bytes
        return bytes
    }

    /** An app's drawable at the highest density it ships (null if it has none we can read). */
    fun sharp(pkg: String, res: Int): Drawable? {
        if (res == 0) return null
        return try { pm.getResourcesForApplication(pkg).getDrawableForDensity(res, DisplayMetrics.DENSITY_XXXHIGH, null) } catch (e: Exception) { null }
    }
}
