package app.torann.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import app.torann.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 270° arc gauge. The value arc uses a sweep gradient through the noise-level
 * colours, with tick marks every 10 dB and an accent tick at 85 dB.
 */
class DecibelGaugeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    var minDb = 20f
    var maxDb = 120f

    private var displayed = minDb
    private var animator: ValueAnimator? = null

    /** When false the value arc is dimmed (monitoring stopped). */
    var active: Boolean = false
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val strokeW = 16 * density
    private val startAngle = 135f
    private val sweepTotal = 270f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeW
        color = ContextCompat.getColor(context, R.color.surface_high)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeW
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = strokeW * 2.2f
        alpha = 40
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.5f * density
        color = ContextCompat.getColor(context, R.color.outline)
    }
    private val accentTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.5f * density
        color = ContextCompat.getColor(context, R.color.level_extreme)
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_tertiary)
        textSize = 11 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }

    private val arcRect = RectF()
    private val gradientColors = intArrayOf(
        ContextCompat.getColor(context, R.color.level_quiet),
        ContextCompat.getColor(context, R.color.level_quiet),
        ContextCompat.getColor(context, R.color.level_moderate),
        ContextCompat.getColor(context, R.color.level_busy),
        ContextCompat.getColor(context, R.color.level_loud),
        ContextCompat.getColor(context, R.color.level_extreme),
        ContextCompat.getColor(context, R.color.level_extreme),
    )

    fun setValue(db: Float, animate: Boolean = true) {
        val target = db.coerceIn(minDb, maxDb)
        animator?.cancel()
        if (!animate) {
            displayed = target; invalidate(); return
        }
        animator = ValueAnimator.ofFloat(displayed, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { displayed = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val size = min(w, h).toFloat()
        val pad = strokeW * 1.4f
        val r = size / 2f - pad
        val cx = w / 2f
        val cy = h / 2f + size * 0.04f // visually centre the 270° arc
        arcRect.set(cx - r, cy - r, cx + r, cy + r)

        // Rotate the sweep gradient so position 0 lines up just before the arc start
        // (covers the round cap), then map dB-scale stops onto the 270° arc.
        val capDeg = 8f
        fun pos(t: Float) = (capDeg + t * sweepTotal) / 360f
        val positions = floatArrayOf(
            0f, pos(0f), pos(0.3f), pos(0.48f), pos(0.63f), pos(0.75f), 1f
        )
        valuePaint.shader = SweepGradient(cx, cy, gradientColors, positions).apply {
            setLocalMatrix(Matrix().apply { setRotate(startAngle - capDeg, cx, cy) })
        }
        glowPaint.shader = valuePaint.shader
    }

    override fun onDraw(canvas: Canvas) {
        val cx = arcRect.centerX()
        val cy = arcRect.centerY()
        val r = arcRect.width() / 2f

        canvas.drawArc(arcRect, startAngle, sweepTotal, false, trackPaint)

        // ticks every 10 dB inside the arc
        val inner = r - strokeW * 1.1f
        var db = minDb
        while (db <= maxDb + 0.01f) {
            val a = Math.toRadians((startAngle + (db - minDb) / (maxDb - minDb) * sweepTotal).toDouble())
            val major = (db.toInt() % 20 == 0)
            val len = if (major) 8 * density else 4 * density
            canvas.drawLine(
                cx + (inner * cos(a)).toFloat(), cy + (inner * sin(a)).toFloat(),
                cx + ((inner - len) * cos(a)).toFloat(), cy + ((inner - len) * sin(a)).toFloat(),
                tickPaint
            )
            db += 10f
        }
        // 85 dB marker
        run {
            val a = Math.toRadians((startAngle + (85f - minDb) / (maxDb - minDb) * sweepTotal).toDouble())
            val outer = r + strokeW * 0.9f
            canvas.drawLine(
                cx + (outer * cos(a)).toFloat(), cy + (outer * sin(a)).toFloat(),
                cx + ((outer - 5 * density) * cos(a)).toFloat(), cy + ((outer - 5 * density) * sin(a)).toFloat(),
                accentTickPaint
            )
        }
        // end labels
        val labelR = r - strokeW * 0.1f
        listOf(minDb, maxDb).forEach { v ->
            val a = Math.toRadians((startAngle + (v - minDb) / (maxDb - minDb) * sweepTotal).toDouble())
            canvas.drawText(
                v.toInt().toString(),
                cx + (labelR * cos(a)).toFloat(),
                cy + (labelR * sin(a)).toFloat() + strokeW * 1.6f,
                labelPaint
            )
        }

        val sweep = (displayed - minDb) / (maxDb - minDb) * sweepTotal
        if (sweep > 0.5f) {
            valuePaint.alpha = if (active) 255 else 90
            if (active) canvas.drawArc(arcRect, startAngle, sweep, false, glowPaint)
            canvas.drawArc(arcRect, startAngle, sweep, false, valuePaint)
            if (active) {
                val a = Math.toRadians((startAngle + sweep).toDouble())
                canvas.drawCircle(
                    cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat(),
                    strokeW * 0.28f, knobPaint
                )
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
