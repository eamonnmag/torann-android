package app.torann.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R
import app.torann.ui.NoiseLevel

/**
 * Scrolling waveform of recent readings. Each bar is one reading: height = level,
 * colour = noise zone, older bars fade out. Dashed guides mark 60 and 85 dB.
 */
class LiveBarsView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var capacity = 120
    private val values = ArrayDeque<Float>()
    private val d = resources.displayMetrics.density
    private val minDb = 20f
    private val maxDb = 110f

    private val levelColors = NoiseLevel.entries.associateWith { ContextCompat.getColor(context, it.color) }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_highest)
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
        pathEffect = DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.RIGHT
    }
    private val rect = RectF()

    /** 0..1 fraction of one slot the bars are shifted left (smooth scrolling). */
    private var scroll = 0f
    private var scroller: ValueAnimator? = null

    fun push(db: Float) {
        values.addLast(db)
        while (values.size > capacity) values.removeFirst()
        scroller?.cancel()
        if (ValueAnimator.areAnimatorsEnabled()) {
            scroller = ValueAnimator.ofFloat(1f, 0f).apply {
                duration = 240
                interpolator = LinearInterpolator()
                addUpdateListener { scroll = it.animatedValue as Float; invalidate() }
                start()
            }
        } else invalidate()
    }

    fun clear() { values.clear(); invalidate() }

    private fun yFor(db: Float, h: Float) =
        h - (db.coerceIn(minDb, maxDb) - minDb) / (maxDb - minDb) * h

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val slot = w / capacity
        val barW = (slot * 0.62f).coerceAtLeast(1.5f * d)

        // guides
        listOf(60f to R.color.text_tertiary, 85f to R.color.level_extreme).forEach { (db, c) ->
            val y = yFor(db, h)
            guidePaint.color = ColorUtils.setAlphaComponent(ContextCompat.getColor(context, c), 110)
            canvas.drawLine(0f, y, w, y, guidePaint)
            labelPaint.color = guidePaint.color
            canvas.drawText(db.toInt().toString(), w - 4 * d, y - 3 * d, labelPaint)
        }

        if (values.isEmpty()) {
            // idle: low dotted baseline
            var x = slot / 2
            while (x < w) {
                rect.set(x - barW / 2, h - 3 * d, x + barW / 2, h)
                canvas.drawRoundRect(rect, barW / 2, barW / 2, idlePaint)
                x += slot * 2
            }
            return
        }

        val n = values.size
        values.forEachIndexed { i, db ->
            // newest bar sits at the right edge
            val slotIndex = capacity - n + i
            val cx = (slotIndex + 0.5f + scroll) * slot
            if (cx < -slot || cx > w + slot) return@forEachIndexed
            val top = yFor(db, h).coerceAtMost(h - 3 * d)
            rect.set(cx - barW / 2, top, cx + barW / 2, h)
            val age = (n - 1 - i) / capacity.toFloat()
            val c = levelColors.getValue(NoiseLevel.of(db))
            barPaint.color = ColorUtils.setAlphaComponent(c, (255 * (1f - 0.7f * age)).toInt())
            canvas.drawRoundRect(rect, barW / 2, barW / 2, barPaint)
        }
    }

    override fun onDetachedFromWindow() { scroller?.cancel(); super.onDetachedFromWindow() }
}
