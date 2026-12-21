package app.propia.island

import android.app.Notification
import android.content.res.Configuration
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Servicio que el sistema mantiene vivo mientras tenga acceso a notificaciones.
 * Aloja la isla, así no hace falta un servicio en primer plano ni una notificación propia.
 */
class IslandListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var instance: IslandListenerService? = null
    }

    var controller: IslandController? = null
        private set
    private var media: MediaWatcher? = null

    // key -> [inicioVentana, intentos, silenciadoHasta]
    private val cancelLog = HashMap<String, LongArray>()
    private val selfCancelled = HashSet<String>()

    override fun onListenerConnected() {
        instance = this
        val c = IslandController(this)
        c.start()
        controller = c
        media = MediaWatcher(this, c).also { it.start() }
        try {
            activeNotifications?.forEach { handle(it, initial = true) }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() = teardown()

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        media?.stop()
        media = null
        controller?.stop()
        controller = null
        instance = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfig()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn, initial = false)

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        val key = sbn.key
        // Si la retiramos nosotros, el evento sigue vivo en la isla.
        if (reason == REASON_LISTENER_CANCEL && selfCancelled.remove(key)) return
        controller?.remove(key)
    }

    private fun handle(sbn: StatusBarNotification, initial: Boolean) {
        val c = controller ?: return
        if (!Prefs.enabled(this)) return
        if (sbn.packageName in Prefs.excluded(this)) return

        val importance = try {
            val r = Ranking()
            if (currentRanking.getRanking(sbn.key, r)) r.importance else -1000
        } catch (_: Exception) {
            -1000
        }

        val e = NotifParser.parse(this, sbn, importance) ?: return
        if (initial && e.kind == Kind.MESSAGE) return // no mostrar mensajes viejos al conectar

        c.post(e)

        if (initial || !Prefs.hideOriginals(this)) return
        val hideable = when (e.kind) {
            Kind.MESSAGE -> !Prefs.keepMessages(this)
            Kind.PROGRESS -> true
            else -> false // llamadas, cronómetros y música: nunca se retiran
        }
        if (hideable && c.canHideOriginals()) hideOriginal(sbn, e)
    }

    private fun hideOriginal(sbn: StatusBarNotification, e: IslandEvent) {
        // Android no deja que una app quite notificaciones "en curso" de otras apps
        // (p. ej. la descarga de Chrome): ahí la isla lo muestra pero la original se queda.
        val f = sbn.notification.flags
        if (f and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_NO_CLEAR) != 0) return

        val key = sbn.key
        val now = SystemClock.elapsedRealtime()
        val log = cancelLog.getOrPut(key) { longArrayOf(now, 0L, 0L) }
        if (now < log[2]) return
        if (now - log[0] > 2000L) {
            log[0] = now
            log[1] = 0L
        }
        log[1]++
        // Si una app vuelve a publicar la misma notificación en bucle, dejamos de pelear con ella.
        if (log[1] > 4L) {
            log[2] = now + 30_000L
            return
        }
        if (selfCancelled.size > 200) selfCancelled.clear()
        if (cancelLog.size > 200) cancelLog.clear()
        selfCancelled.add(key)
        e.hidden = true
        try {
            cancelNotification(key)
        } catch (_: Exception) {
            selfCancelled.remove(key)
            e.hidden = false
        }
    }
}
