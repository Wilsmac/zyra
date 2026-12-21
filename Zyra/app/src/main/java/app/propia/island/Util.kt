package app.propia.island

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache

object Util {
    fun toBitmap(d: Drawable, max: Int = 128): Bitmap {
        val w = if (d.intrinsicWidth > 0) d.intrinsicWidth else max
        val h = if (d.intrinsicHeight > 0) d.intrinsicHeight else max
        val scale = minOf(1f, max.toFloat() / maxOf(w, h))
        val bw = (w * scale).toInt().coerceAtLeast(1)
        val bh = (h * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, bw, bh)
        d.draw(c)
        return bmp
    }

    private val appIcons = LruCache<String, Bitmap>(48)

    fun appIcon(ctx: Context, pkg: String): Bitmap? {
        appIcons.get(pkg)?.let { return it }
        return try {
            toBitmap(ctx.packageManager.getApplicationIcon(pkg), 96).also { appIcons.put(pkg, it) }
        } catch (e: Exception) {
            null
        }
    }

    fun appLabel(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    fun fmt(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%02d:%02d".format(m, r)
    }
}
