package app.propia.island

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max

/** Medidas calculadas por el controlador según la pantalla, el notch y la orientación. */
class Metrics(
    val land: Boolean,
    val y: Int,
    val compactW: Int,
    val compactH: Int,
    val expW: Int,
    val expH: Int,
    val padTop: Int
)

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * Vista de la isla: [espaciador] [píldora principal] [burbuja secundaria].
 * La píldora principal queda centrada sobre la cámara; la burbuja aparece a su derecha
 * (como en iOS cuando hay dos actividades a la vez).
 */
class IslandRoot(ctx: Context, private val cb: Callbacks) : LinearLayout(ctx) {

    interface Callbacks {
        fun onPrimaryTap()
        fun onBubbleTap()
        fun onSwipeUp()
        fun onConfig()
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).toInt()

    private val bg = GradientDrawable().apply { setColor(Color.BLACK) }
    private val bBg = GradientDrawable().apply {
        setColor(Color.BLACK)
        cornerRadius = 1000f
    }

    private val leftSpacer = View(ctx)
    private val pill = FrameLayout(ctx)
    private val bubble = FrameLayout(ctx)
    private val compact = FrameLayout(ctx)
    private val expanded = FrameLayout(ctx)

    private val cIcon = ImageView(ctx)
    private val cEq = EqualizerView(ctx)
    private val cRing = RingView(ctx)
    private val cText = TextView(ctx)

    private val eAvatar = ImageView(ctx)
    private val eBadge = ImageView(ctx)
    private val eCol = LinearLayout(ctx)
    private val eTitle = TextView(ctx)
    private val eBody = TextView(ctx)

    private val bIcon = ImageView(ctx)
    private val bRing = RingView(ctx)

    private var curW = 0
    private var curH = 0
    private var curR = 0f
    private var slot = 0f
    private var bubbleSize = 0
    private var mode = 0 // 0 nada, 1 compacta, 2 expandida
    private var idP: String? = null
    private var idS: String? = null
    private var idE: String? = null
    private var iconRounded: Boolean? = null
    private var morph: ValueAnimator? = null
    private var slotAnim: ValueAnimator? = null
    private var chronoEv: IslandEvent? = null

    /** true mientras la isla está visible (o apareciendo). */
    var active = false
        private set

    private val gd = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            cb.onPrimaryTap()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (vy < -600f) {
                cb.onSwipeUp()
                return true
            }
            return false
        }
    })

    private val tick = object : Runnable {
        override fun run() {
            updateChrono()
            if (chronoEv != null && isAttachedToWindow) postDelayed(this, 1000L)
        }
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.TOP
        clipChildren = false

        addView(leftSpacer, LayoutParams(0, 1))
        addView(pill, LayoutParams(dp(10f), dp(10f)))
        addView(bubble, LayoutParams(0, dp(10f)))

        // Píldora
        pill.background = bg
        pill.clipToOutline = true
        pill.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, curR)
            }
        }
        pill.setOnTouchListener { _, ev -> gd.onTouchEvent(ev) }
        pill.addView(compact, FrameLayout.LayoutParams(MATCH, MATCH))
        pill.addView(expanded, FrameLayout.LayoutParams(MATCH, MATCH))

        // Contenido compacto
        cIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        compact.addView(
            cIcon,
            FrameLayout.LayoutParams(dp(22f), dp(22f), Gravity.START or Gravity.CENTER_VERTICAL)
                .apply { marginStart = dp(10f) }
        )
        val endG = Gravity.END or Gravity.CENTER_VERTICAL
        compact.addView(
            cEq,
            FrameLayout.LayoutParams(dp(20f), dp(16f), endG).apply { marginEnd = dp(12f) }
        )
        compact.addView(
            cRing,
            FrameLayout.LayoutParams(dp(18f), dp(18f), endG).apply { marginEnd = dp(12f) }
        )
        cText.setTextColor(Color.WHITE)
        cText.textSize = 13f
        cText.typeface = Typeface.DEFAULT_BOLD
        cText.fontFeatureSettings = "tnum"
        compact.addView(
            cText,
            FrameLayout.LayoutParams(WRAP, WRAP, endG).apply { marginEnd = dp(12f) }
        )

        // Contenido expandido (mensajes)
        eAvatar.scaleType = ImageView.ScaleType.CENTER_CROP
        expanded.addView(
            eAvatar,
            FrameLayout.LayoutParams(dp(44f), dp(44f), Gravity.START or Gravity.TOP)
                .apply { marginStart = dp(14f) }
        )
        eBadge.scaleType = ImageView.ScaleType.CENTER_CROP
        expanded.addView(
            eBadge,
            FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.START or Gravity.TOP)
                .apply { marginStart = dp(14f + 30f) }
        )
        eCol.orientation = VERTICAL
        eTitle.setTextColor(Color.WHITE)
        eTitle.textSize = 15f
        eTitle.typeface = Typeface.DEFAULT_BOLD
        eTitle.maxLines = 1
        eTitle.ellipsize = TextUtils.TruncateAt.END
        eBody.setTextColor(Color.parseColor("#C7C7CC"))
        eBody.textSize = 14f
        eBody.maxLines = 2
        eBody.ellipsize = TextUtils.TruncateAt.END
        eCol.addView(eTitle, LayoutParams(MATCH, WRAP))
        eCol.addView(eBody, LayoutParams(MATCH, WRAP))
        expanded.addView(
            eCol,
            FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP).apply {
                marginStart = dp(70f)
                marginEnd = dp(16f)
            }
        )

        // Burbuja secundaria
        bubble.background = bBg
        bubble.clipToOutline = true
        circle(bubble)
        bIcon.scaleType = ImageView.ScaleType.CENTER_CROP
        bubble.addView(bIcon, FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER))
        bubble.addView(bRing, FrameLayout.LayoutParams(dp(30f), dp(30f), Gravity.CENTER))
        bubble.setOnClickListener { cb.onBubbleTap() }
        bubble.alpha = 0f

        compact.alpha = 0f
        expanded.alpha = 0f
    }

    // ---------------------------------------------------------------- API

    fun render(p: IslandEvent?, s: IslandEvent?, e: IslandEvent?, m: Metrics) {
        bubbleSize = m.compactH
        val newMode = if (e != null) 2 else 1
        val tw = if (newMode == 2) m.expW else m.compactW
        val th = if (newMode == 2) m.expH else m.compactH
        val tr = if (newMode == 2) minOf(th / 2f, dp(34f).toFloat()) else th / 2f
        val wantSlot = if (newMode == 1 && s != null) 1f else 0f

        bind(p, s, e, m)

        val first = !active
        val structural = first || newMode != mode || p?.id != idP || s?.id != idS || e?.id != idE
        val modeChanged = newMode != mode
        mode = newMode
        idP = p?.id
        idS = s?.id
        idE = e?.id

        if (first) {
            active = true
            pill.animate().cancel()
            bubble.animate().cancel()
            setPill(m.compactH, m.compactH, m.compactH / 2f)
            setSlot(0f)
            pill.alpha = 0f
            pill.scaleX = 0.5f
            pill.scaleY = 0.5f
            compact.animate().cancel()
            expanded.animate().cancel()
            compact.alpha = if (newMode == 1) 1f else 0f
            expanded.alpha = if (newMode == 2) 1f else 0f
            pill.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(OvershootInterpolator(1.2f)).start()
            morphTo(tw, th, tr, OvershootInterpolator(0.9f), 380)
            animateSlot(wantSlot)
        } else if (structural) {
            if (modeChanged) {
                val toExp = newMode == 2
                compact.animate().cancel()
                expanded.animate().cancel()
                compact.animate().alpha(if (toExp) 0f else 1f)
                    .setDuration(if (toExp) 120L else 200L)
                    .setStartDelay(if (toExp) 0L else 120L).start()
                expanded.animate().alpha(if (toExp) 1f else 0f)
                    .setDuration(if (toExp) 220L else 120L)
                    .setStartDelay(if (toExp) 140L else 0L).start()
            } else {
                pulse()
            }
            val growing = tw * th > curW * curH
            morphTo(
                tw, th, tr,
                if (growing) OvershootInterpolator(0.8f) else DecelerateInterpolator(),
                if (growing) 380L else 260L
            )
            animateSlot(wantSlot)
        } else if (tw != curW || th != curH) {
            morphTo(tw, th, tr, DecelerateInterpolator(), 180)
            animateSlot(wantSlot)
        }
    }

    fun hide(done: () -> Unit) {
        if (!active) {
            done()
            return
        }
        active = false
        mode = 0
        idP = null
        idS = null
        idE = null
        chronoEv = null
        removeCallbacks(tick)
        morph?.cancel()
        slotAnim?.cancel()
        bubble.animate().alpha(0f).setDuration(150).start()
        pill.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(200)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { done() }.start()
    }

    // ---------------------------------------------------------------- binding

    private fun bind(p: IslandEvent?, s: IslandEvent?, e: IslandEvent?, m: Metrics) {
        if (e != null) bindExpanded(e, m) else if (p != null) bindCompact(p)
        bindBubble(s)
    }

    private fun bindCompact(p: IslandEvent) {
        val media = p.kind == Kind.MEDIA
        setImg(cIcon, if (media) (p.icon ?: p.appIcon) else (p.appIcon ?: p.icon))
        if (iconRounded != media) {
            iconRounded = media
            if (media) rounded(cIcon, dp(6f).toFloat()) else circle(cIcon)
        }
        cEq.visibility = if (media) View.VISIBLE else View.GONE
        cEq.playing = media && p.playing

        val prog = p.kind == Kind.PROGRESS
        cRing.visibility = if (prog) View.VISIBLE else View.GONE
        if (prog) {
            cRing.indeterminate = p.progress == -2
            cRing.fraction = max(0, p.progress) / 100f
        } else {
            cRing.indeterminate = false
        }

        val timerLike = p.kind == Kind.TIMER || p.kind == Kind.CALL
        cText.visibility = if (timerLike) View.VISIBLE else View.GONE
        if (timerLike) {
            cText.setTextColor(
                if (p.kind == Kind.CALL) Color.parseColor("#30D158") else Color.parseColor("#FF9F0A")
            )
            if (p.chronoWhen > 0L) {
                if (chronoEv?.id != p.id || chronoEv?.chronoWhen != p.chronoWhen) {
                    chronoEv = p
                    removeCallbacks(tick)
                    post(tick)
                } else {
                    chronoEv = p
                }
            } else {
                chronoEv = null
                removeCallbacks(tick)
                cText.text = if (p.kind == Kind.CALL) "Llamada" else p.title
            }
        } else {
            chronoEv = null
            removeCallbacks(tick)
        }
    }

    private fun bindExpanded(e: IslandEvent, m: Metrics) {
        chronoEv = null
        removeCallbacks(tick)
        setImg(eAvatar, e.icon ?: e.appIcon)
        circle(eAvatar)
        val showBadge = e.icon != null && e.appIcon != null
        setImg(eBadge, if (showBadge) e.appIcon else null)
        eBadge.visibility = if (showBadge) View.VISIBLE else View.GONE
        circle(eBadge)
        eTitle.text = e.title
        eBody.text = e.text
        eBody.visibility = if (e.text.isEmpty()) View.GONE else View.VISIBLE
        setTopMargin(eAvatar, m.padTop)
        setTopMargin(eBadge, m.padTop + dp(28f))
        setTopMargin(eCol, m.padTop)
    }

    private fun bindBubble(s: IslandEvent?) {
        if (s == null) return
        val media = s.kind == Kind.MEDIA
        setImg(bIcon, if (media) (s.icon ?: s.appIcon) else (s.appIcon ?: s.icon))
        if (media) rounded(bIcon, dp(5f).toFloat()) else circle(bIcon)
        val size = max(dp(16f), bubbleSize - dp(14f))
        (bIcon.layoutParams as FrameLayout.LayoutParams).apply {
            if (width != size) {
                width = size
                height = size
                bIcon.layoutParams = this
            }
        }
        val ringSize = max(dp(20f), bubbleSize - dp(4f))
        (bRing.layoutParams as FrameLayout.LayoutParams).apply {
            if (width != ringSize) {
                width = ringSize
                height = ringSize
                bRing.layoutParams = this
            }
        }
        val prog = s.kind == Kind.PROGRESS
        bRing.visibility = if (prog) View.VISIBLE else View.GONE
        if (prog) {
            bRing.indeterminate = s.progress == -2
            bRing.fraction = max(0, s.progress) / 100f
        } else {
            bRing.indeterminate = false
        }
    }

    private fun updateChrono() {
        val e = chronoEv ?: return
        val now = System.currentTimeMillis()
        val sec = if (e.countDown) (e.chronoWhen - now + 999) / 1000 else (now - e.chronoWhen) / 1000
        cText.text = Util.fmt(sec)
    }

    // ---------------------------------------------------------------- animación

    private fun setPill(w: Int, h: Int, r: Float) {
        curW = w
        curH = h
        curR = r
        val lp = pill.layoutParams as LayoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w
            lp.height = h
            pill.layoutParams = lp
        }
        bg.cornerRadius = r
        pill.invalidateOutline()
    }

    private fun morphTo(w: Int, h: Int, r: Float, interp: TimeInterpolator, dur: Long) {
        morph?.cancel()
        val w0 = curW
        val h0 = curH
        val r0 = curR
        morph = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dur
            interpolator = interp
            addUpdateListener {
                val t = it.animatedValue as Float
                setPill(
                    (w0 + (w - w0) * t).toInt().coerceAtLeast(1),
                    (h0 + (h - h0) * t).toInt().coerceAtLeast(1),
                    r0 + (r - r0) * t
                )
            }
            start()
        }
    }

    private fun setSlot(s: Float) {
        slot = s
        val gap = dp(8f)
        val sp = leftSpacer.layoutParams as LayoutParams
        sp.width = ((bubbleSize + gap) * s).toInt()
        leftSpacer.layoutParams = sp
        val bl = bubble.layoutParams as LayoutParams
        bl.width = (bubbleSize * s).toInt()
        bl.height = bubbleSize
        bl.marginStart = (gap * s).toInt()
        bubble.layoutParams = bl
        bubble.alpha = s
    }

    private fun animateSlot(target: Float) {
        slotAnim?.cancel()
        if (abs(slot - target) < 0.01f) {
            setSlot(target)
            return
        }
        slotAnim = ValueAnimator.ofFloat(slot, target).apply {
            duration = 280
            interpolator = DecelerateInterpolator()
            addUpdateListener { setSlot(it.animatedValue as Float) }
            start()
        }
    }

    private fun pulse() {
        pill.animate().cancel()
        pill.animate().scaleX(1.06f).scaleY(1.06f).setDuration(90).withEndAction {
            pill.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(OvershootInterpolator(2f)).start()
        }.start()
    }

    // ---------------------------------------------------------------- helpers

    private fun setImg(iv: ImageView, bmp: Bitmap?) {
        if (iv.tag !== bmp) {
            iv.setImageBitmap(bmp)
            iv.tag = bmp
        }
    }

    private fun setTopMargin(v: View, top: Int) {
        val lp = v.layoutParams as FrameLayout.LayoutParams
        if (lp.topMargin != top) {
            lp.topMargin = top
            v.layoutParams = lp
        }
    }

    private fun circle(v: View) {
        v.clipToOutline = true
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) {
                o.setOval(0, 0, view.width, view.height)
            }
        }
    }

    private fun rounded(v: View, r: Float) {
        v.clipToOutline = true
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) {
                o.setRoundRect(0, 0, view.width, view.height, r)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        cb.onConfig()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        morph?.cancel()
        slotAnim?.cancel()
        super.onDetachedFromWindow()
    }
}
