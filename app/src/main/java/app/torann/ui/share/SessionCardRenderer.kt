package app.torann.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R
import app.torann.data.SessionTimeline
import app.torann.ui.NoiseLevel
import app.torann.ui.widget.LevelGlyphDrawable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

enum class CardFormat(val width: Int, val height: Int) { POST(1080, 1350), STORY(1080, 1920) }

data class SessionCard(
    val title: String,
    val start: Long,
    val end: Long,
    val leq: Float,
    val min: Float?,
    val peak: Float,
    /** Level history for the chart; null if the session has too little data. */
    val timeline: SessionTimeline?,
    val place: String?,
    val calibrationOffset: Float
)

/** Draws a shareable summary image of one recording session. */
class SessionCardRenderer(private val ctx: Context) {

    private fun c(res: Int) = ContextCompat.getColor(ctx, res)
    private val text = c(R.color.text_primary)
    private val text2 = c(R.color.text_secondary)
    private val text3 = c(R.color.text_tertiary)
    private val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)

    fun render(card: SessionCard, format: CardFormat): Bitmap {
        val w = format.width.toFloat()
        val h = format.height.toFloat()
        val story = format == CardFormat.STORY
        val bmp = Bitmap.createBitmap(format.width, format.height, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val pad = 72f
        val peakLevel = NoiseLevel.of(card.peak)
        val peakColor = c(peakLevel.color)

        // ---- background
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h, Color.rgb(30, 48, 60), Color.rgb(14, 22, 28), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        val heroY = if (story) 640f else 470f
        p.shader = RadialGradient(w * 0.72f, heroY, 520f,
            intArrayOf(ColorUtils.setAlphaComponent(peakColor, 80), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        p.shader = null
        drawWaves(cv, -40f, w + 40f, heroY + 10f, 70f, 42)

        var y = if (story) 170f else pad

        // ---- header: mark + wordmark + date
        drawMark(cv, pad, y, 64f)
        val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 30f; color = text2; letterSpacing = 0.18f }
        cv.drawText("TORANN", pad + 84f, y + 34f, small)
        val dateStr = SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(Date(card.start))
        small.letterSpacing = 0f; small.typeface = regular
        cv.drawText(dateStr, w - pad - small.measureText(dateStr), y + 34f, small)
        y += if (story) 112f else 98f

        // ---- title + subtitle
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = 64f; color = text }
        val titleLayout = StaticLayout.Builder.obtain(card.title, 0, card.title.length, titlePaint, (w - 2 * pad).toInt())
            .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.05f).build()
        cv.save(); cv.translate(pad, y); titleLayout.draw(cv); cv.restore()
        y += titleLayout.height + 16f
        val tf = SimpleDateFormat("HH:mm", Locale.getDefault())
        val durH = (card.end - card.start) / 3_600_000.0
        val sub = buildList {
            add("${tf.format(Date(card.start))}–${tf.format(Date(card.end))}")
            add(Exposure.formatDuration(durH))
            card.place?.let { add(it) }
        }.joinToString("  ·  ")
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = 34f; color = text2 }
        cv.drawText(TextUtils.ellipsize(sub, subPaint, w - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, y + 34f, subPaint)
        y += if (story) 120f else 62f

        // ---- hero: peak
        val over = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 28f; color = text2; letterSpacing = 0.16f }
        cv.drawText("PEAK", pad, y + 28f, over)
        val bigSize = if (story) 250f else 184f
        val big = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = light; textSize = bigSize; color = text }
        val peakStr = String.format(Locale.getDefault(), "%.0f", card.peak)
        val bigBaseline = y + bigSize
        cv.drawText(peakStr, pad - 8f, bigBaseline, big)
        val unit = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 48f; color = text2 }
        cv.drawText("dBA", pad + big.measureText(peakStr) + 10f, bigBaseline - 24f, unit)
        drawChip(cv, w - pad, bigBaseline - bigSize * 0.6f, peakLevel)
        y = bigBaseline + (if (story) 70f else 34f)

        // ---- stat tiles
        val aboveMin = minutesAbove(card, 85f)
        val tiles = listOf(
            "Average (Leq)" to fmtDb(card.leq),
            "Minimum" to (card.min?.let { fmtDb(it) } ?: "–"),
            "Time ≥ 85 dB" to (if (aboveMin <= 0.0) "none" else Exposure.formatDuration(aboveMin / 60.0))
        )
        val gap = 20f
        val tw = (w - 2 * pad - 2 * gap) / 3
        val th = if (story) 150f else 118f
        tiles.forEachIndexed { i, (label, value) ->
            val x = pad + i * (tw + gap)
            p.color = ColorUtils.setAlphaComponent(Color.WHITE, 16)
            cv.drawRoundRect(RectF(x, y, x + tw, y + th), 32f, 32f, p)
            val lp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = if (story) 26f else 23f; color = text3 }
            cv.drawText(label, x + 28f, y + (if (story) 50f else 38f), lp)
            val vp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = medium
                textSize = when {
                    value.length > 6 -> if (story) 40f else 36f
                    else -> if (story) 54f else 46f
                }
                color = if (i == 0) c(NoiseLevel.of(card.leq).color) else text
            }
            cv.drawText(value, x + 28f, y + th - (if (story) 34f else 22f), vp)
        }
        y += th + (if (story) 28f else 22f)

        // ---- bottom-up: footer, exposure, zones; the timeline fills what's left
        val footerTop = h - pad - 56f
        val showExposure = card.leq >= 70f && durH > 0 && Exposure.dosePercent(card.leq.toDouble(), durH) >= 1.0
        val exposureH = if (showExposure) 86f else 0f
        val zonesH = 26f + 60f
        val gapS = if (story) 48f else 22f
        val exposureTop = footerTop - gapS - exposureH
        val zonesTop = (if (showExposure) exposureTop - gapS else footerTop - gapS) - zonesH
        val tlTop = y
        val tlBottom = zonesTop - gapS
        drawTimeline(cv, RectF(pad, tlTop, w - pad, tlBottom), card, tf)
        drawZones(cv, pad, zonesTop, w - pad, card)

        if (showExposure) {
            val dose = Exposure.dosePercent(card.leq.toDouble(), durH)
            val allowed = Exposure.allowedHours(card.leq.toDouble())
            val warn = dose >= 100
            val ep = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = medium; textSize = 32f; color = if (warn) c(R.color.level_loud) else text
            }
            cv.drawText(String.format(Locale.getDefault(), "≈ %.0f%% of a daily noise dose", dose), pad, exposureTop + 32f, ep)
            val np = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = 25f; color = text3 }
            val line = "NIOSH limit: 85 dBA for 8 h, halving every 3 dB · at this level ${Exposure.formatDuration(allowed)} a day"
            cv.drawText(TextUtils.ellipsize(line, np, w - 2 * pad, TextUtils.TruncateAt.END).toString(), pad, exposureTop + 74f, np)
        }

        // ---- footer
        val fy = h - pad - 8f
        drawMark(cv, pad, fy - 40f, 44f)
        val fp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 28f; color = text2 }
        cv.drawText("Measured with Torann", pad + 60f, fy - 8f, fp)
        val note = if (card.calibrationOffset != 0f)
            String.format(Locale.getDefault(), "Phone measurement · offset %+.1f dB", card.calibrationOffset)
        else "Phone measurement · estimate"
        fp.typeface = regular; fp.color = text3; fp.textSize = 24f
        cv.drawText(note, w - pad - fp.measureText(note), fy - 8f, fp)
        return bmp
    }

    private fun fmtDb(v: Float) = String.format(Locale.getDefault(), "%.0f", v)

    /** Minutes at or above [threshold], from the timeline buckets' Leq. */
    private fun minutesAbove(card: SessionCard, threshold: Float): Double {
        val t = card.timeline ?: return 0.0
        return t.leq.count { it >= threshold } * t.stepMs / 60_000.0
    }

    private fun drawChip(cv: Canvas, right: Float, top: Float, level: NoiseLevel) {
        val col = c(level.color)
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 36f; color = col }
        val glyph = 34f
        val wChip = 36f + glyph + 14f + tp.measureText(level.label) + 36f
        val r = RectF(right - wChip, top, right, top + 76f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(col, 46) }
        cv.drawRoundRect(r, 38f, 38f, p)
        LevelGlyphDrawable.drawGlyph(cv, r.left + 36f, r.centerY() - glyph / 2, glyph, glyph, level, col,
            ColorUtils.setAlphaComponent(col, 70), Paint(Paint.ANTI_ALIAS_FLAG))
        cv.drawText(level.label, r.left + 36f + glyph + 14f, r.centerY() + 13f, tp)
    }

    /**
     * Time-series chart: the Leq line with a fill coloured by noise zone, a faint
     * band up to each bucket's maximum, an adaptive dB axis with gridlines, time
     * ticks, and a labelled peak ("52 dBA · 07:50").
     */
    private fun drawTimeline(cv: Canvas, r: RectF, card: SessionCard, tf: SimpleDateFormat) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ColorUtils.setAlphaComponent(Color.WHITE, 12)
        cv.drawRoundRect(r, 36f, 36f, p)
        val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 26f; color = text2 }
        cv.drawText("Timeline", r.left + 28f, r.top + 42f, head)
        val legend = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = 22f; color = text3 }
        val legendText = "line = average · band = peaks"
        cv.drawText(legendText, r.right - 28f - legend.measureText(legendText), r.top + 42f, legend)

        val t = card.timeline
        if (t == null || t.size < 2) {
            val msg = "Not enough data for a timeline"
            cv.drawText(msg, r.centerX() - legend.measureText(msg) / 2, r.centerY(), legend)
            return
        }
        val axis = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = 22f; color = text3 }
        val inner = RectF(r.left + 76f, r.top + 70f, r.right - 30f, r.bottom - 52f)

        // adaptive scale with round 10 dB bounds and at least 30 dB of range
        val lo = t.leq.min()
        val hi = t.max.max()
        var yMin = (kotlin.math.floor((lo - 6f) / 10f) * 10f).coerceAtLeast(0f)
        var yMax = kotlin.math.ceil((hi + 4f) / 10f) * 10f
        if (yMax - yMin < 30f) yMax = yMin + 30f
        val stepDb = if (yMax - yMin > 60f) 20f else 10f
        fun yOf(db: Float) = inner.bottom - (db.coerceIn(yMin, yMax) - yMin) / (yMax - yMin) * inner.height()
        fun xOf(i: Int) = inner.left + i * inner.width() / (t.size - 1)

        // gridlines + dB labels
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f; color = ColorUtils.setAlphaComponent(Color.WHITE, 22) }
        var g = yMin
        while (g <= yMax + 0.1f) {
            val gy = yOf(g)
            cv.drawLine(inner.left, gy, inner.right, gy, grid)
            val lbl = g.toInt().toString()
            cv.drawText(lbl, inner.left - 14f - axis.measureText(lbl), gy + 8f, axis)
            g += stepDb
        }
        // 85 dB reference, only when it's within the visible range
        if (85f in yMin..yMax) {
            val y85 = yOf(85f)
            val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2.5f
                color = ColorUtils.setAlphaComponent(c(R.color.level_extreme), 170)
                pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
            }
            cv.drawLine(inner.left, y85, inner.right, y85, dash)
        }

        // vertical gradient that switches colour at the zone boundaries
        val boundaries = NoiseLevel.entries.dropLast(1).map { it.upperBound } // 40, 60, 75, 90
        val colors = ArrayList<Int>(); val stops = ArrayList<Float>()
        val top = yOf(yMax); val bottom = yOf(yMin); val span = bottom - top
        fun pos(db: Float) = ((yOf(db) - top) / span).coerceIn(0f, 1f)
        colors += c(NoiseLevel.of(yMax).color); stops += 0f
        boundaries.reversed().forEach { b ->
            if (b > yMin && b < yMax) {
                colors += c(NoiseLevel.of(b).color); stops += pos(b)          // above boundary (louder zone)
                colors += c(NoiseLevel.of(b - 0.01f).color); stops += pos(b)   // below boundary
            }
        }
        colors += c(NoiseLevel.of(yMin).color); stops += 1f
        val zoneShader = LinearGradient(0f, top, 0f, bottom, colors.toIntArray(), stops.toFloatArray(), Shader.TileMode.CLAMP)

        // peaks band (between Leq and max)
        val band = Path()
        for (i in 0 until t.size) { val x = xOf(i); if (i == 0) band.moveTo(x, yOf(t.max[i])) else band.lineTo(x, yOf(t.max[i])) }
        for (i in t.size - 1 downTo 0) band.lineTo(xOf(i), yOf(t.leq[i]))
        band.close()
        p.shader = zoneShader; p.alpha = 70
        cv.drawPath(band, p)

        // Leq area + line
        val line = Path()
        for (i in 0 until t.size) { val x = xOf(i); val y = yOf(t.leq[i]); if (i == 0) line.moveTo(x, y) else line.lineTo(x, y) }
        val area = Path(line).apply { lineTo(xOf(t.size - 1), inner.bottom); lineTo(xOf(0), inner.bottom); close() }
        val fade = LinearGradient(0f, top, 0f, inner.bottom, Color.argb(150, 255, 255, 255), Color.argb(10, 255, 255, 255), Shader.TileMode.CLAMP)
        p.shader = android.graphics.ComposeShader(zoneShader, fade, android.graphics.PorterDuff.Mode.DST_IN)
        p.alpha = 255
        cv.drawPath(area, p)
        p.shader = zoneShader
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4.5f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
            shader = zoneShader
        }
        cv.drawPath(line, stroke)
        p.shader = null; p.alpha = 255

        // 85 dB tag on top of the data so it stays legible
        if (85f in yMin..yMax) {
            val y85 = yOf(85f)
            val tag = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 22f; color = c(R.color.level_extreme) }
            val tw = tag.measureText("85 dB")
            p.color = Color.rgb(24, 36, 44)
            cv.drawRoundRect(RectF(inner.left + 6f, y85 - 17f, inner.left + tw + 24f, y85 + 17f), 17f, 17f, p)
            cv.drawText("85 dB", inner.left + 15f, y85 + 8f, tag)
        }

        // peak marker with value + time
        var pi = 0
        for (i in 1 until t.size) if (t.max[i] > t.max[pi]) pi = i
        val px = xOf(pi); val py = yOf(t.max[pi])
        p.color = Color.WHITE
        cv.drawCircle(px, py, 8f, p)
        p.color = c(NoiseLevel.of(t.max[pi]).color)
        cv.drawCircle(px, py, 5f, p)
        val pk = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 26f; color = text }
        val label = String.format(Locale.getDefault(), "%.0f dBA · %s", t.max[pi], tf.format(Date(t.timeAt(pi))))
        val lw = pk.measureText(label) + 28f
        val above = py - 54f >= r.top + 54f
        val lx: Float
        val ly: Float
        if (above) {
            lx = (px - lw / 2).coerceIn(inner.left, inner.right - lw)
            ly = py - 54f
        } else {
            // no room above: sit beside the point, towards the chart's centre
            lx = if (px > inner.centerX()) px - lw - 16f else px + 16f
            ly = py - 20f
        }
        p.color = Color.rgb(40, 58, 70)
        cv.drawRoundRect(RectF(lx, ly, lx + lw, ly + 40f), 20f, 20f, p)
        cv.drawText(label, lx + 14f, ly + 29f, pk)

        // time ticks
        val durMs = card.end - card.start
        val tickFmt = if (durMs < 10 * 60_000L) SimpleDateFormat("HH:mm:ss", Locale.getDefault()) else tf
        val ticks = 4
        for (k in 0 until ticks) {
            val f = k / (ticks - 1f)
            val x = inner.left + f * inner.width()
            cv.drawLine(x, inner.bottom, x, inner.bottom + 8f, grid)
            val lbl = tickFmt.format(Date(card.start + (f * durMs).toLong()))
            val lw2 = axis.measureText(lbl)
            val tx = when (k) { 0 -> x; ticks - 1 -> x - lw2; else -> x - lw2 / 2 }
            cv.drawText(lbl, tx, inner.bottom + 36f, axis)
        }
    }

    /** Stacked bar of time in each zone plus a legend; returns the bottom y. */
    private fun drawZones(cv: Canvas, left: Float, top: Float, right: Float, card: SessionCard): Float {
        val leq = card.timeline?.leq ?: FloatArray(0)
        val counts = NoiseLevel.entries.associateWith { lvl -> leq.count { NoiseLevel.of(it) == lvl } }
        val total = counts.values.sum().coerceAtLeast(1)
        val barH = 26f
        val bar = RectF(left, top, right, top + barH)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        cv.save()
        val clip = Path().apply { addRoundRect(bar, barH / 2, barH / 2, Path.Direction.CW) }
        cv.clipPath(clip)
        p.color = ColorUtils.setAlphaComponent(Color.WHITE, 20)
        cv.drawRect(bar, p)
        var x = left
        NoiseLevel.entries.forEach { lvl ->
            val wSeg = bar.width() * counts.getValue(lvl) / total
            if (wSeg > 0) { p.color = c(lvl.color); cv.drawRect(x, top, x + wSeg, top + barH, p); x += wSeg }
        }
        cv.restore()

        // legend (zones with ≥1%)
        var lx = left
        val ly = top + barH + 50f
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular; textSize = 26f }
        NoiseLevel.entries.forEach { lvl ->
            val pct = 100f * counts.getValue(lvl) / total
            if (pct < 1f) return@forEach
            val col = c(lvl.color)
            val label = String.format(Locale.getDefault(), "%s %.0f%%", lvl.label, pct)
            val itemW = 30f + 10f + tp.measureText(label) + 34f
            if (lx + itemW > right + 34f) return@forEach
            LevelGlyphDrawable.drawGlyph(cv, lx, ly - 26f, 28f, 28f, lvl, col, ColorUtils.setAlphaComponent(col, 60), p)
            tp.color = text2
            cv.drawText(label, lx + 40f, ly, tp)
            lx += itemW
        }
        return ly + 10f
    }

    /** Four lens-shaped waves, like the app icon. */
    private fun drawWaves(cv: Canvas, x0: Float, x1: Float, cy: Float, amp: Float, alpha: Int) {
        val cols = intArrayOf(c(R.color.brand_deep), c(R.color.brand_blue), c(R.color.brand_sky), c(R.color.brand_teal))
        val spec = arrayOf(floatArrayOf(1f, 1f, 0f), floatArrayOf(1.5f, 0.7f, 1.3f), floatArrayOf(1f, -0.95f, 2.1f), floatArrayOf(1.6f, 0.55f, 0.6f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }
        spec.forEachIndexed { i, (cycles, a, ph) ->
            val path = Path()
            for (k in 0..120) {
                val t = k / 120f
                val yy = cy + a * amp * sin(PI * t).toFloat() * sin(2 * PI * cycles * t + ph).toFloat()
                val xx = x0 + t * (x1 - x0)
                if (k == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
            }
            p.color = ColorUtils.setAlphaComponent(cols[i], alpha)
            cv.drawPath(path, p)
        }
    }

    /** The app icon's four-wave mark, [size] wide, top-left at (x, y). */
    private fun drawMark(cv: Canvas, x: Float, y: Float, size: Float) {
        val s = size / 56f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.8f * s; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        fun X(v: Float) = x + (v - 26f) * s
        fun Y(v: Float) = y + (v - 34.5f) * s
        val deep = Path().apply { moveTo(X(26f), Y(54f)); cubicTo(X(34f), Y(62f), X(44f), Y(73.5f), X(58f), Y(73.5f)); cubicTo(X(70f), Y(73.5f), X(78f), Y(62f), X(82f), Y(54f)) }
        val mid = Path().apply { moveTo(X(26f), Y(54f)); cubicTo(X(30f), Y(50f), X(34f), Y(46f), X(39f), Y(46f)); cubicTo(X(48f), Y(46f), X(54f), Y(58f), X(64f), Y(58f)); cubicTo(X(72f), Y(58f), X(78f), Y(56f), X(82f), Y(54f)) }
        val sky = Path().apply { moveTo(X(26f), Y(54f)); cubicTo(X(36f), Y(56f), X(44f), Y(34.5f), X(58f), Y(34.5f)); cubicTo(X(70f), Y(34.5f), X(78f), Y(46f), X(82f), Y(54f)) }
        val teal = Path().apply { moveTo(X(26f), Y(55f)); cubicTo(X(38f), Y(60f), X(48f), Y(46f), X(62f), Y(46f)); cubicTo(X(72f), Y(46f), X(78f), Y(50f), X(82f), Y(54f)) }
        listOf(deep to R.color.brand_deep, mid to R.color.brand_blue, sky to R.color.brand_sky, teal to R.color.brand_teal)
            .forEach { (path, col) -> p.color = c(col); cv.drawPath(path, p) }
    }
}
