package app.torann.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * Background art echoing the app icon: four waves that meet at both ends
 * (a lens), drifting slowly while idle and swelling with the live level.
 * A soft glow in the current level colour sits behind the gauge.
 */
class AmbientWavesView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Wave(val color: Int, val cycles: Float, val speed: Float, val amp: Float, val phase: Float)

    private val waves = listOf(
        Wave(ContextCompat.getColor(context, R.color.logo_green), 1.0f, 0.23f, 1.00f, 0.0f),
        Wave(ContextCompat.getColor(context, R.color.logo_silver), 1.5f, -0.31f, 0.70f, 1.3f),
        Wave(ContextCompat.getColor(context, R.color.logo_orange), 1.0f, 0.17f, -0.95f, 2.1f),
        Wave(ContextCompat.getColor(context, R.color.logo_white), 1.6f, 0.37f, 0.55f, 0.6f),
    )
    private val d = resources.displayMetrics.density
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3f * d
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private var time = 0f
    private var lastFrame = 0L
    private var running = false

    /** 0 (idle) … 1 (very loud). Smoothed toward [targetEnergy]. */
    private var energy = 0f
    private var targetEnergy = 0f
    private var glowColor = ContextCompat.getColor(context, R.color.brand_blue)
    private var targetGlow = glowColor

    /** Feed the current level; null = idle. */
    fun setLevel(db: Float?, color: Int?) {
        targetEnergy = if (db == null) 0f else ((db - 30f) / 60f).coerceIn(0.05f, 1f)
        targetGlow = color ?: ContextCompat.getColor(context, R.color.brand_blue)
    }

    fun start() {
        if (running) return
        running = true
        lastFrame = 0L
        postInvalidateOnAnimation()
    }

    fun stop() { running = false }

    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f) return

        val animate = running && ValueAnimator.areAnimatorsEnabled()
        val now = System.nanoTime()
        if (animate) {
            val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.05f)
            lastFrame = now
            time += dt * (1f + energy * 2.5f)
            energy += (targetEnergy - energy) * (dt * 4f).coerceAtMost(1f)
            glowColor = ColorUtils.blendARGB(glowColor, targetGlow, (dt * 3f).coerceAtMost(1f))
        }

        val cx = w / 2
        val cy = h / 2
        // level glow
        val glowR = h * (0.42f + 0.12f * energy)
        glowPaint.shader = RadialGradient(
            cx, cy, glowR,
            intArrayOf(ColorUtils.setAlphaComponent(glowColor, (40 + 50 * energy).toInt()), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowR, glowPaint)

        // waves (lens envelope: zero at both edges, like the icon)
        val baseAmp = h * (0.10f + 0.12f * energy)
        val alpha = (60 + 45 * energy).toInt()
        val steps = 64
        waves.forEach { wv ->
            path.reset()
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val env = sin(PI * t).toFloat()
                val y = cy + wv.amp * baseAmp * env *
                    sin(2 * PI * (wv.cycles * t) + wv.phase + time * wv.speed * 2 * PI).toFloat()
                val x = t * w
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            wavePaint.color = ColorUtils.setAlphaComponent(wv.color, alpha)
            canvas.drawPath(path, wavePaint)
        }

        if (animate) postInvalidateOnAnimation()
    }
}
