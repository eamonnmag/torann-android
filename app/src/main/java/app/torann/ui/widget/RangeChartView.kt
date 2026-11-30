package app.torann.ui.widget

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R
import app.torann.ui.NoiseLevel
import java.util.Locale
import kotlin.math.abs

/**
 * Time-series "range" chart: for each time bucket a translucent capsule spans
 * min→max and a dot marks the average, coloured by noise zone. Faint zone bands
 * sit behind; a dashed line marks 85 dB. Touch & drag to inspect a bucket.
 */
class RangeChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    data class Point(val t: Long, val min: Float, val avg: Float, val max: Float, val count: Int)

    private var points: List<Point> = emptyList()
    private var start = 0L
    private var end = 1L
    var labelFormatter: (Long) -> String = { it.toString() }
    var tooltipTimeFormatter: (Long) -> String = { it.toString() }
    /** Notes shown as emoji markers along the top: (timestamp, emoji). */
    var notes: List<Pair<Long, String>> = emptyList()
        set(value) { field = value; invalidate() }
    /** Bucket width, used to match notes to the inspected bucket. */
    var bucketMs = 0L

    /** Points further apart than this aren't joined by the average line. */
    var maxGapMs = Long.MAX_VALUE
    /** Number of x-axis labels. */
    var xLabels = 5

    private val d = resources.displayMetrics.density
    private val sd = resources.displayMetrics.scaledDensity
    private val minDb = 20f
    private var maxDb = 110f

    private val padL = 28 * d
    private val padR = 8 * d
    private val padT = 8 * d
    private val padB = 22 * d

    private val levelColors = NoiseLevel.entries.associateWith { ContextCompat.getColor(context, it.color) }
    private val bandPaint = Paint()
    private val gridLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_tertiary)
        textSize = 10 * sd
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1 * d
        color = ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.level_extreme), 150)
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private val capsulePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        strokeJoin = Paint.Join.ROUND
        color = ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.brand_sky), 120)
    }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1 * d
        color = ContextCompat.getColor(context, R.color.text_secondary)
    }
    private val tipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_highest)
    }
    private val tipTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_secondary)
        textSize = 11 * sd
    }
    private val tipValue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_primary)
        textSize = 13 * sd
        isFakeBoldText = true
    }
    private val markerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface_highest)
    }
    private val markerLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1 * d
        color = ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.text_secondary), 70)
        pathEffect = DashPathEffect(floatArrayOf(2 * d, 3 * d), 0f)
    }
    private val markerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11 * sd
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()

    private var reveal = 1f
    private var selected: Int = -1

    fun setData(points: List<Point>, start: Long, end: Long, animate: Boolean) {
        this.points = points
        this.start = start
        this.end = end
        maxDb = maxOf(110f, (points.maxOfOrNull { it.max } ?: 0f) + 5f)
        selected = -1
        if (animate && animatorsEnabled()) {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 500
                interpolator = DecelerateInterpolator()
                addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            reveal = 1f
            invalidate()
        }
    }

    private fun x(t: Long): Float {
        val w = width - padL - padR
        return padL + (t - start).toFloat() / (end - start).coerceAtLeast(1) * w
    }

    private fun y(db: Float): Float {
        val h = height - padT - padB
        val v = minDb + (db.coerceIn(minDb, maxDb) - minDb) * reveal
        return padT + h - (v - minDb) / (maxDb - minDb) * h
    }

    override fun onDraw(canvas: Canvas) {
        val right = width - padR
        // zone bands
        var lower = minDb
        NoiseLevel.entries.forEach { lvl ->
            val upper = lvl.upperBound.coerceAtMost(maxDb)
            bandPaint.color = ColorUtils.setAlphaComponent(levelColors.getValue(lvl), 14)
            val r = reveal; reveal = 1f
            canvas.drawRect(padL, y(upper), right, y(lower), bandPaint)
            reveal = r
            lower = upper
        }
        // y labels
        val saved = reveal; reveal = 1f
        listOf(40, 60, 80, 100).forEach { v ->
            if (v <= maxDb) canvas.drawText(v.toString(), 2 * d, y(v.toFloat()) + 4 * d, gridLabel)
        }
        canvas.drawLine(padL, y(85f), right, y(85f), dashPaint)
        reveal = saved

        // x labels
        gridLabel.textAlign = Paint.Align.CENTER
        for (i in 0 until xLabels) {
            val t = start + ((end - start) * (i + 0.5f) / xLabels).toLong()
            canvas.drawText(labelFormatter(t), x(t), height - 6 * d, gridLabel)
        }
        gridLabel.textAlign = Paint.Align.LEFT

        drawNotes(canvas)
        if (points.isEmpty()) return

        val slot = (width - padL - padR) / points.size.coerceAtLeast(12).toFloat()
        val capW = (slot * 0.55f).coerceIn(2.5f * d, 10f * d)

        // average line
        path.reset()
        points.forEachIndexed { i, p ->
            val gap = i > 0 && p.t - points[i - 1].t > maxGapMs
            if (i == 0 || gap) path.moveTo(x(p.t), y(p.avg)) else path.lineTo(x(p.t), y(p.avg))
        }
        canvas.drawPath(path, linePaint)

        points.forEachIndexed { i, p ->
            val cx = x(p.t)
            val c = levelColors.getValue(NoiseLevel.of(p.avg))
            val dim = selected >= 0 && selected != i
            rect.set(cx - capW / 2, y(p.max) - capW / 2, cx + capW / 2, y(p.min) + capW / 2)
            capsulePaint.color = ColorUtils.setAlphaComponent(c, if (dim) 40 else 90)
            canvas.drawRoundRect(rect, capW / 2, capW / 2, capsulePaint)
            dotPaint.color = if (dim) ColorUtils.setAlphaComponent(c, 120) else c
            canvas.drawCircle(cx, y(p.avg), capW * 0.62f, dotPaint)
        }

        if (selected in points.indices) drawTooltip(canvas, points[selected])
    }

    private fun drawNotes(canvas: Canvas) {
        if (notes.isEmpty()) return
        val r = 10 * d
        val cy = padT + r
        notes.forEach { (t, emoji) ->
            if (t < start || t > end) return@forEach
            val cx = x(t)
            canvas.drawLine(cx, cy + r, cx, height - padB, markerLine)
            canvas.drawCircle(cx, cy, r, markerBg)
            canvas.drawText(emoji, cx, cy - (markerText.descent() + markerText.ascent()) / 2, markerText)
        }
    }

    private fun notesIn(p: Point): String {
        if (bucketMs <= 0) return ""
        return notes.filter { abs(it.first - p.t) <= bucketMs / 2 }.joinToString("") { it.second }
    }

    private fun drawTooltip(canvas: Canvas, p: Point) {
        val cx = x(p.t)
        canvas.drawLine(cx, padT, cx, height - padB, cursorPaint)
        val title = tooltipTimeFormatter(p.t)
        val value = context.getString(app.torann.R.string.db_avg, p.avg)
        val range = String.format(Locale.getDefault(), "%.0f–%.0f dB · %s", p.min, p.max,
            NoiseLevel.of(p.avg).label)
        val noteLine = notesIn(p).let { if (it.isEmpty()) "" else context.getString(app.torann.R.string.tooltip_notes, it) }
        val tw = maxOf(tipTitle.measureText(title), tipValue.measureText(value), tipTitle.measureText(range),
            tipTitle.measureText(noteLine)) + 20 * d
        val th = (if (noteLine.isEmpty()) 58 else 76) * d
        var left = cx - tw / 2
        left = left.coerceIn(padL, width - padR - tw)
        rect.set(left, padT, left + tw, padT + th)
        canvas.drawRoundRect(rect, 12 * d, 12 * d, tipBg)
        canvas.drawText(title, left + 10 * d, padT + 17 * d, tipTitle)
        canvas.drawText(value, left + 10 * d, padT + 35 * d, tipValue)
        canvas.drawText(range, left + 10 * d, padT + 51 * d, tipTitle)
        if (noteLine.isNotEmpty()) canvas.drawText(noteLine, left + 10 * d, padT + 69 * d, tipTitle)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (points.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val idx = points.indices.minByOrNull { abs(x(points[it].t) - event.x) } ?: -1
                if (idx != selected) {
                    selected = idx
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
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
