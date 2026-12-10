package com.example.shizukucopier

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.abs

/**
 * Live animated progress bar:
 * - fill moves smoothly to the new value (no jumps)
 * - rainbow gradient flows inside the fill
 * - a light shimmer sweeps across the fill
 * - glowing head at the end of the fill
 * - while scanning it shows a sweeping block
 */
class FancyProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dp = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.bar_track)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private val colors = intArrayOf(
        0xFF00E5FF.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF4081.toInt(), 0xFFFFC400.toInt(), 0xFF00E5FF.toInt()
    )
    private var fillShader: LinearGradient? = null
    private val fillMatrix = Matrix()

    private val bandW = 80f * dp
    private val shimmerShader = LinearGradient(
        0f, 0f, bandW, 0f,
        intArrayOf(0x00FFFFFF, 0x88FFFFFF.toInt(), 0x00FFFFFF),
        null, Shader.TileMode.CLAMP
    )
    private val shimmerMatrix = Matrix()

    private val clipPath = Path()
    private val rect = RectF()

    private var target = 0f
    private var shown = 0f
    private var isIndet = true
    private var label = ""
    private var flow = 0f
    private var shimmerT = 0f
    private var lastNs = 0L
    private var attached = false

    fun setIndeterminateMode(v: Boolean) {
        isIndet = v
    }

    fun setFraction(p: Float) {
        target = p.coerceIn(0f, 1f)
    }

    fun setLabel(s: String) {
        label = s
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            fillShader = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, null, Shader.TileMode.REPEAT)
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
        val fs = fillShader
        if (w <= 0f || h <= 0f || fs == null) return

        val now = System.nanoTime()
        var dt = if (lastNs == 0L) 0f else (now - lastNs) / 1_000_000_000f
        lastNs = now
        if (dt > 0.1f) dt = 0.1f

        flow = (flow + dt * 0.35f) % 1f
        shimmerT = (shimmerT + dt * 0.7f) % 1.5f
        shown += (target - shown) * minOf(1f, dt * 7f)
        if (abs(target - shown) < 0.0005f) shown = target

        val r = h / 2f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)

        val save = canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.clipPath(clipPath)

        val left: Float
        val right: Float
        if (isIndet) {
            val segW = w * 0.35f
            val t = (flow * 2.5f) % 1f
            left = -segW + (w + segW) * t
            right = left + segW
        } else {
            left = 0f
            right = w * shown
        }

        if (right - left > 1f) {
            fillMatrix.setTranslate(flow * w, 0f)
            fs.setLocalMatrix(fillMatrix)
            fillPaint.shader = fs
            canvas.drawRoundRect(left, 0f, right, h, r, r, fillPaint)

            if (right - left > 8f * dp) {
                val t = (shimmerT / 1.5f)
                val x0 = left - bandW + ((right - left) + 2f * bandW) * t
                shimmerMatrix.setTranslate(x0, 0f)
                shimmerShader.setLocalMatrix(shimmerMatrix)
                shimmerPaint.shader = shimmerShader
                canvas.drawRoundRect(left, 0f, right, h, r, r, shimmerPaint)
            }

            if (!isIndet && shown > 0.01f && shown < 0.995f) {
                canvas.drawCircle(right - r, h / 2f, r * 0.55f, glowPaint)
            }
        }
        canvas.restoreToCount(save)

        val text = if (isIndet) label else "${(shown * 100f).toInt()}%"
        if (text.isNotEmpty()) {
            textPaint.textSize = h * 0.52f
            val y = h / 2f - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(text, w / 2f, y, textPaint)
        }

        if (attached) postInvalidateOnAnimation()
    }
}
