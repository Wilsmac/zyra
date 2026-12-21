package app.propia.island

import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.SystemClock

enum class Kind(val priority: Int) {
    CALL(5), TIMER(4), MEDIA(3), PROGRESS(2), MESSAGE(1)
}

/**
 * Lo que la isla sabe mostrar. [progress]: 0..100, -1 = no aplica, -2 = indeterminado.
 * [chronoWhen]: marca de tiempo (ms, reloj de pared) del cronómetro de la notificación.
 */
class IslandEvent(
    val id: String,
    val kind: Kind,
    val pkg: String,
    val title: String,
    val text: String,
    val icon: Bitmap? = null,
    val appIcon: Bitmap? = null,
    val progress: Int = -1,
    val chronoWhen: Long = 0L,
    val countDown: Boolean = false,
    val playing: Boolean = false,
    val onClick: PendingIntent? = null
) {
    val ts: Long = SystemClock.elapsedRealtime()

    /** true si la notificación original fue retirada por la isla. */
    var hidden: Boolean = false
}
