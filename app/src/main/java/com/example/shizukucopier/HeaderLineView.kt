package com.example.shizukucopier

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Header line: a rainbow line that flows all the time.
 * Touch it (or drag on it): the line gets thicker, flows faster and a light pulse spreads from your finger.
 */
class HeaderLineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dp = resources.displayMetrics.density
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val shaderMatrix = Matrix()
    private var shader: LinearGradient? = null
    private val colors = intArrayOf(
        0xFF00E5FF.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF4081.toInt(), 0xFFFFC400.toInt(), 0xFF00E5FF.toInt()
    )

    private var shift = 0f
    private var speed = 0.18f
    private var grow = 0f
    private var touching = false
    private var touchX = 0f
    private var pulse = 1f
    private var lastNs = 0L
    private var attached = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            shader = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, null, Shader.TileMode.REPEAT)
            linePaint.shader = shader
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        lastNs = 0L
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        attached = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val sh = shader
        if (w <= 0f || sh == null) return

        val now = System.nanoTime()
        var dt = if (lastNs == 0L) 0f else (now - lastNs) / 1_000_000_000f
        lastNs = now
        if (dt > 0.1f) dt = 0.1f

        val targetSpeed = if (touching) 1.1f else 0.18f
        speed += (targetSpeed - speed) * minOf(1f, dt * 6f)
        shift = (shift + speed * dt) % 1f
        val targetGrow = if (touching) 1f else 0f
        grow += (targetGrow - grow) * minOf(1f, dt * 10f)
        if (pulse < 1f) pulse = minOf(1f, pulse + dt * 1.4f)

        val thick = (3f + 5f * grow) * dp
        val cy = h / 2f

        shaderMatrix.setTranslate(shift * w, 0f)
        sh.setLocalMatrix(shaderMatrix)
        linePaint.shader = sh
        canvas.drawRoundRect(0f, cy - thick / 2f, w, cy + thick / 2f, thick / 2f, thick / 2f, linePaint)

        if (pulse < 1f) {
            val r = pulse * w * 0.7f + 8f * dp
            sparkPaint.strokeWidth = thick + 2f * dp
            sparkPaint.color = Color.argb(((1f - pulse) * 230f).toInt(), 255, 255, 255)
            val x0 = maxOf(0f, touchX - r)
            val x1 = minOf(w, touchX + r)
            canvas.drawLine(x0, cy, x1, cy, sparkPaint)
        }

        if (attached) postInvalidateOnAnimation()
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                touchX = e.x
                pulse = 0f
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            MotionEvent.ACTION_MOVE -> {
                touchX = e.x
                if (pulse >= 1f) pulse = 0.55f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
        invalidate()
        return true
    }
}
