package app.propia.island

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.sin

/** Barras de ecualizador. Solo anima mientras suena algo y la vista está en pantalla. */
class EqualizerView(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private var phase = 0f
    private var anim: ValueAnimator? = null
    private val rect = RectF()

    var playing: Boolean = false
        set(v) {
            if (field != v) {
                field = v
                update()
            }
        }

    private fun update() {
        if (playing && isAttachedToWindow) {
            if (anim == null) {
                anim = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
                    duration = 1100
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        phase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            anim?.cancel()
            anim = null
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        update()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val n = 5
        val barW = width / (n + (n - 1) * 0.7f)
        val gap = barW * 0.7f
        val cy = height / 2f
        paint.alpha = if (playing) 235 else 120
        for (i in 0 until n) {
            val f = if (playing) 0.3f + 0.7f * abs(sin(phase + i * 0.9f)) else 0.22f
            val h = height * f
            val x = i * (barW + gap)
            rect.set(x, cy - h / 2, x + barW, cy + h / 2)
            canvas.drawRoundRect(rect, barW / 2, barW / 2, paint)
        }
    }
}

/** Anillo de progreso (determinado o girando). */
class RingView(c: Context) : View(c) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x33FFFFFF
        strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF0A84FF.toInt()
        strokeCap = Paint.Cap.ROUND
    }
    private val oval = RectF()
    private var spin = 0f
    private var anim: ValueAnimator? = null

    var fraction: Float = 0f
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }

    var indeterminate: Boolean = false
        set(v) {
            if (field != v) {
                field = v
                updateSpin()
            }
        }

    private fun updateSpin() {
        if (indeterminate && isAttachedToWindow) {
            if (anim == null) {
                anim = ValueAnimator.ofFloat(0f, 360f).apply {
                    duration = 900
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        spin = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            anim?.cancel()
            anim = null
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateSpin()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val sw = width * 0.14f
        track.strokeWidth = sw
        arc.strokeWidth = sw
        oval.set(sw / 2, sw / 2, width - sw / 2, height - sw / 2)
        canvas.drawArc(oval, 0f, 360f, false, track)
        if (indeterminate) {
            canvas.drawArc(oval, spin, 100f, false, arc)
        } else {
            canvas.drawArc(oval, -90f, 360f * fraction, false, arc)
        }
    }
}
