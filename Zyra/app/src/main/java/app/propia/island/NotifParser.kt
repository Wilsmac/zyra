package app.propia.island

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification

/** Convierte una notificación de Android en un evento de la isla (o null si no debe mostrarse). */
object NotifParser {

    fun parse(ctx: Context, sbn: StatusBarNotification, importance: Int): IslandEvent? {
        val n = sbn.notification ?: return null
        val ex = n.extras ?: return null
        val pkg = sbn.packageName
        if (pkg == ctx.packageName) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null

        // La música se maneja por MediaSession (MediaWatcher), no por la notificación.
        val template = ex.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.endsWith("MediaStyle") || ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()

        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val prog = ex.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val isCall = n.category == Notification.CATEGORY_CALL
        val hasProgress = (max > 0 && !(prog >= max && !ongoing)) || indeterminate

        val kind = when {
            isCall -> Kind.CALL
            chrono -> Kind.TIMER
            hasProgress -> Kind.PROGRESS
            ongoing -> return null
            importance in 0..NotificationManager.IMPORTANCE_MIN -> return null
            else -> Kind.MESSAGE
        }

        if (kind == Kind.MESSAGE && title.isEmpty() && text.isEmpty()) return null

        val appIcon = Util.appIcon(ctx, pkg)
        val big: Bitmap? = if (kind == Kind.MESSAGE || kind == Kind.CALL) largeIcon(ctx, n) else null

        val shownTitle = when {
            title.isNotEmpty() -> title
            else -> Util.appLabel(ctx, pkg)
        }

        val percent = when {
            kind != Kind.PROGRESS -> -1
            indeterminate || max <= 0 -> -2
            else -> (prog * 100 / max).coerceIn(0, 100)
        }

        return IslandEvent(
            id = sbn.key,
            kind = kind,
            pkg = pkg,
            title = shownTitle,
            text = text,
            icon = big,
            appIcon = appIcon,
            progress = percent,
            chronoWhen = if (chrono) n.`when` else 0L,
            countDown = ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false),
            onClick = n.contentIntent
        )
    }

    private fun largeIcon(ctx: Context, n: Notification): Bitmap? = try {
        n.getLargeIcon()?.loadDrawable(ctx)?.let { Util.toBitmap(it, 160) }
    } catch (e: Exception) {
        null
    }
}
