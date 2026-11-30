package app.torann.ui.widget

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R
import app.torann.ui.NoiseLevel
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * 24-hour "clock" of average level by hour of day. Each spoke's length and
 * colour show the average for that hour; midnight at the top. The centre
 * shows the loudest hour, or the touched hour.
 */
class HourRadialView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val avg = arrayOfNulls<Float>(24)
    private var selected = -1
    private var reveal = 1f

    private val d = resources.displayMetrics.density
    private val sd = resources.displayMetrics.scaledDensity
    private val minDb = 20f
    private val maxDb = 85f

    private val levelColors = NoiseLevel.entries.associateWith { ContextCompat.getColor(context, it.color) }
    private val spoke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.surface_high)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1 * d
        color = ContextCompat.getColor(context, R.color.outline_variant)
    }
    private val hourLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_tertiary)
        textSize = 10 * sd
        textAlign = Paint.Align.CENTER
    }
    private val centerSmall = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = 11 * sd
        textAlign = Paint.Align.CENTER
    }
    private val centerBig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = 22 * sd
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun setData(values: Map<Int, Float>, animate: Boolean) {
        for (h in 0 until 24) avg[h] = values[h]
        selected = -1
        if (animate && animatorsEnabled()) {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 600
                interpolator = DecelerateInterpolator()
                addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { reveal = 1f; invalidate() }
    }

    private val loudestHour: Int
        get() = (0 until 24).filter { avg[it] != null }.maxByOrNull { avg[it]!! } ?: -1

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val size = min(w, (260 * d).toInt())
        setMeasuredDimension(w, size)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val outer = min(width, height) / 2f - 16 * d
        val inner = outer * 0.36f
        val stroke = (2 * Math.PI * inner / 24 * 0.55).toFloat()
        spoke.strokeWidth = stroke
        track.strokeWidth = stroke

        canvas.drawCircle(cx, cy, inner - stroke, ring)

        for (h in 0 until 24) {
            val a = Math.toRadians(h * 15.0 - 90.0)
            val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
            canvas.drawLine(cx + inner * ca, cy + inner * sa, cx + outer * ca, cy + outer * sa, track)
            val v = avg[h] ?: continue
            val frac = ((v - minDb) / (maxDb - minDb)).coerceIn(0.08f, 1f) * reveal
            val r = inner + (outer - inner) * frac
            val c = levelColors.getValue(NoiseLevel.of(v))
            spoke.color = if (selected >= 0 && selected != h) ColorUtils.setAlphaComponent(c, 90) else c
            canvas.drawLine(cx + inner * ca, cy + inner * sa, cx + r * ca, cy + r * sa, spoke)
        }
        // hour labels at 0 / 6 / 12 / 18
        listOf(0, 6, 12, 18).forEach { h ->
            val a = Math.toRadians(h * 15.0 - 90.0)
            val r = outer + 10 * d
            canvas.drawText(String.format(Locale.getDefault(), "%02d", h),
                cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat() + 4 * d, hourLabel)
        }

        val h = if (selected >= 0) selected else loudestHour
        if (h < 0) {
            canvas.drawText(context.getString(app.torann.R.string.no_data_title), cx, cy + 4 * d, centerSmall)
            return
        }
        val v = avg[h]
        canvas.drawText(context.getString(if (selected >= 0) app.torann.R.string.rhythm_at else app.torann.R.string.stat_loudest), cx, cy - 16 * d, centerSmall)
        canvas.drawText(String.format(Locale.getDefault(), "%02d:00", h), cx, cy + 8 * d, centerBig)
        canvas.drawText(
            if (v != null) context.getString(app.torann.R.string.db_avg, v) else context.getString(app.torann.R.string.no_data),
            cx, cy + 26 * d, centerSmall
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val dx = event.x - width / 2f
                val dy = event.y - height / 2f
                if (hypot(dx, dy) < 24 * d) return true
                parent?.requestDisallowInterceptTouchEvent(true)
                var deg = Math.toDegrees(atan2(dy, dx).toDouble()) + 90.0
                if (deg < 0) deg += 360.0
                val h = ((deg + 7.5) / 15.0).toInt() % 24
                if (h != selected) {
                    selected = h
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
