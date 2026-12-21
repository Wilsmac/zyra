package app.propia.island

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager

/**
 * Decide qué se ve en la isla y gestiona la ventana superpuesta.
 *
 * Optimización: la ventana solo existe mientras hay algo que mostrar. Cuando no hay nada,
 * se elimina por completo y la app no dibuja ni consume CPU.
 */
class IslandController(private val svc: IslandListenerService) : IslandRoot.Callbacks {

    private val handler = Handler(Looper.getMainLooper())
    private val sticky = LinkedHashMap<String, IslandEvent>()
    private var flash: IslandEvent? = null
    private var root: IslandRoot? = null
    private var wm: WindowManager? = null
    private var wctx: Context? = null
    private var lp: WindowManager.LayoutParams? = null
    private var started = false
    private val density = svc.resources.displayMetrics.density

    private fun dp(v: Int) = (v * density).toInt()

    private val dismissFlash = Runnable {
        flash = null
        refresh()
    }

    private val watchdog = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val it = sticky.values.iterator()
            var changed = false
            while (it.hasNext()) {
                val e = it.next()
                // Si retiramos la notificación original, ya no habrá aviso de "terminada":
                // soltamos el progreso si lleva 90 s sin actualizarse.
                if (e.kind == Kind.PROGRESS && e.hidden && now - e.ts > 90_000L) {
                    it.remove()
                    changed = true
                }
            }
            if (changed) refresh()
            scheduleWatchdog()
        }
    }

    // ------------------------------------------------------------ ciclo de vida

    fun start() {
        started = true
    }

    fun stop() {
        started = false
        handler.removeCallbacksAndMessages(null)
        removeWindow()
        sticky.clear()
        flash = null
    }

    override fun onConfig() = refresh()

    // ------------------------------------------------------------ eventos

    fun post(e: IslandEvent) {
        if (e.kind == Kind.MESSAGE) {
            sticky.remove(e.id)
            flash = e
            handler.removeCallbacks(dismissFlash)
            handler.postDelayed(dismissFlash, 5000L)
        } else {
            sticky[e.id] = e
            if (flash?.id == e.id) flash = null
        }
        scheduleWatchdog()
        refresh()
    }

    fun remove(id: String) {
        val had = sticky.remove(id) != null
        if (had) refresh()
    }

    private fun scheduleWatchdog() {
        handler.removeCallbacks(watchdog)
        if (sticky.values.any { it.kind == Kind.PROGRESS && it.hidden }) {
            handler.postDelayed(watchdog, 5000L)
        }
    }

    private fun ordered(): List<IslandEvent> =
        sticky.values.sortedWith(compareByDescending<IslandEvent> { it.kind.priority }.thenByDescending { it.ts })

    // ------------------------------------------------------------ reglas

    private fun isLandscape() =
        svc.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun landscapeHidden() = isLandscape() && Prefs.hideInLandscape(svc)

    /**
     * Solo se retiran las notificaciones originales cuando la isla de verdad se está viendo.
     * Así nunca se pierde un aviso por pantalla apagada, bloqueada, sin permiso o modo horizontal oculto.
     */
    fun canHideOriginals(): Boolean {
        if (!Prefs.enabled(svc) || !Settings.canDrawOverlays(svc)) return false
        if (landscapeHidden()) return false
        val pm = svc.getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isInteractive) return false
        val km = svc.getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) return false
        return true
    }

    // ------------------------------------------------------------ ventana

    fun refresh() {
        if (!started) return
        val list = ordered()
        val e = flash
        if (!Prefs.enabled(svc) || (e == null && list.isEmpty()) || landscapeHidden()) {
            hide()
            return
        }
        val w = ensureWm() ?: return
        val c = wctx ?: return
        val m = metrics(w, c)
        val r = ensureAdded(w, c, m) ?: return
        val p = lp
        if (p != null && p.y != m.y) {
            p.y = m.y
            try {
                w.updateViewLayout(r, p)
            } catch (_: Exception) {
            }
        }
        r.render(
            if (e == null) list.getOrNull(0) else null,
            if (e == null) list.getOrNull(1) else null,
            e,
            m
        )
    }

    private fun ensureWm(): WindowManager? {
        wm?.let { return it }
        if (!Settings.canDrawOverlays(svc)) return null
        return try {
            val dm = svc.getSystemService(DisplayManager::class.java)
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val c = svc.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            wctx = c
            wm = c.getSystemService(WindowManager::class.java)
            wm
        } catch (t: Throwable) {
            null
        }
    }

    private fun ensureAdded(w: WindowManager, c: Context, m: Metrics): IslandRoot? {
        root?.let { return it }
        return try {
            val r = IslandRoot(c, this)
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = m.y
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                title = "Zyra"
            }
            w.addView(r, p)
            lp = p
            root = r
            r
        } catch (t: Throwable) {
            null
        }
    }

    private fun hide() {
        val r = root ?: return
        r.hide { if (!r.active) removeWindow() }
    }

    private fun removeWindow() {
        root?.let {
            try {
                wm?.removeViewImmediate(it)
            } catch (_: Exception) {
            }
        }
        root = null
        lp = null
    }

    private fun metrics(w: WindowManager, c: Context): Metrics {
        val wmx = w.currentWindowMetrics
        val b = wmx.bounds
        val land = b.width() > b.height()

        var cut: Rect? = try {
            wmx.windowInsets.displayCutout?.boundingRectTop
        } catch (_: Exception) {
            null
        }
        if (cut == null || cut.isEmpty) {
            cut = try {
                c.display?.cutout?.boundingRectTop
            } catch (_: Exception) {
                null
            }
        }
        val cr = cut
        val has = !land && cr != null && !cr.isEmpty

        val y: Int
        val ch: Int
        val cw: Int
        val pad: Int
        if (has && cr != null) {
            y = maxOf(0, cr.top - dp(3))
            ch = maxOf(dp(30), cr.bottom + dp(3) - y)
            cw = cr.width() + dp(104)
            pad = cr.bottom - y + dp(4)
        } else {
            y = dp(if (land) 4 else 10)
            ch = dp(if (land) 28 else 34)
            cw = dp(if (land) 120 else 150)
            pad = dp(10)
        }
        val ew = if (land) minOf(b.width() / 2, dp(340)) else minOf(b.width() - dp(24), dp(370))
        return Metrics(land, y, cw, ch, ew, pad + dp(58) + dp(14), pad)
    }

    // ------------------------------------------------------------ toques

    override fun onPrimaryTap() {
        val e = flash ?: ordered().firstOrNull() ?: return
        open(e)
        if (flash != null) {
            handler.removeCallbacks(dismissFlash)
            flash = null
            refresh()
        }
    }

    override fun onBubbleTap() {
        ordered().getOrNull(1)?.let { open(it) }
    }

    override fun onSwipeUp() {
        if (flash != null) {
            handler.removeCallbacks(dismissFlash)
            flash = null
            refresh()
        }
    }

    private fun open(e: IslandEvent) {
        val pi = e.onClick ?: return
        try {
            val opts = if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                }.toBundle()
            } else {
                null
            }
            pi.send(svc, 0, null, null, null, null, opts)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------ prueba

    fun demo() {
        val icon = Util.appIcon(svc, svc.packageName)
        val pkg = svc.packageName
        post(IslandEvent("demo-media", Kind.MEDIA, pkg, "Canción de prueba", "Artista", appIcon = icon, playing = true))
        handler.postDelayed({
            post(IslandEvent("demo-timer", Kind.TIMER, pkg, "Temporizador", "", appIcon = icon, chronoWhen = System.currentTimeMillis()))
        }, 1500L)
        handler.postDelayed({
            post(IslandEvent("demo-msg", Kind.MESSAGE, pkg, "Contacto de prueba", "Hola, así se verá un mensaje nuevo en la isla.", appIcon = icon))
        }, 4000L)
        handler.postDelayed({
            post(IslandEvent("demo-prog", Kind.PROGRESS, pkg, "Descarga", "", appIcon = icon, progress = 25))
        }, 10000L)
        handler.postDelayed({
            post(IslandEvent("demo-prog", Kind.PROGRESS, pkg, "Descarga", "", appIcon = icon, progress = 70))
        }, 13000L)
        handler.postDelayed({
            remove("demo-prog")
            remove("demo-timer")
            remove("demo-media")
        }, 17000L)
    }
}