package app.torann.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R

/**
 * A horizontal dB scale (default 30–100) with a capsule spanning min→max and a
 * dot at the average. Rows using the same scale line up for comparison.
 */
class RangeStripView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var scaleMin = 30f
    var scaleMax = 100f
    private var min = 0f
    private var avg = 0f
    private var max = 0f
    private var color = ContextCompat.getColor(context, R.color.brand_sky)

    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.surface_highest) }
    private val range = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.5f * d; color = ContextCompat.getColor(context, R.color.surface)
    }
    private val rect = RectF()

    fun set(min: Float, avg: Float, max: Float, color: Int) {
        this.min = min; this.avg = avg; this.max = max; this.color = color
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (18 * d).toInt())
    }

    private fun x(db: Float): Float {
        val r = 7 * d
        return r + (db.coerceIn(scaleMin, scaleMax) - scaleMin) / (scaleMax - scaleMin) * (width - 2 * r)
    }

    override fun onDraw(canvas: Canvas) {
        val cy = height / 2f
        val th = 6 * d
        rect.set(0f, cy - th / 2, width.toFloat(), cy + th / 2)
        canvas.drawRoundRect(rect, th / 2, th / 2, track)
        val rh = 10 * d
        rect.set(x(min) - rh / 2, cy - rh / 2, x(max) + rh / 2, cy + rh / 2)
        range.color = ColorUtils.setAlphaComponent(color, 110)
        canvas.drawRoundRect(rect, rh / 2, rh / 2, range)
        dot.color = color
        canvas.drawCircle(x(avg), cy, 7 * d, dot)
        canvas.drawCircle(x(avg), cy, 7 * d, ring)
    }
}
