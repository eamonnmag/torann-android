package app.torann.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.torann.R
import app.torann.ui.NoiseLevel
import java.util.Locale

/**
 * Noise-level glyph: five rising bars, the first (level + 1) filled.
 * Quiet = 1 bar … Very loud = 5 bars, so level is readable without colour.
 */
class LevelGlyphDrawable(
    private val level: NoiseLevel,
    private val fillColor: Int,
    private val dimColor: Int,
    private val sizePx: Int
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun draw(canvas: Canvas) = drawGlyph(canvas, bounds.left.toFloat(), bounds.top.toFloat(),
        bounds.width().toFloat(), bounds.height().toFloat(), level, fillColor, dimColor, paint, rect)

    override fun getIntrinsicWidth() = sizePx
    override fun getIntrinsicHeight() = sizePx
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val BARS = 5

        fun drawGlyph(
            canvas: Canvas, x: Float, y: Float, w: Float, h: Float,
            level: NoiseLevel, fill: Int, dim: Int, paint: Paint, rect: RectF = RectF()
        ) {
            val gap = w * 0.08f
            val barW = (w - gap * (BARS - 1)) / BARS
            val filled = level.ordinal + 1
            for (i in 0 until BARS) {
                val bh = h * (0.32f + 0.68f * i / (BARS - 1))
                val left = x + i * (barW + gap)
                rect.set(left, y + h - bh, left + barW, y + h)
                paint.color = if (i < filled) fill else dim
                canvas.drawRoundRect(rect, barW / 2, barW / 2, paint)
            }
        }

        /** Glyph tinted with the level colour on a dim track (for dark surfaces). */
        fun forLevel(ctx: Context, level: NoiseLevel, sizeDp: Int): LevelGlyphDrawable {
            val px = (sizeDp * ctx.resources.displayMetrics.density).toInt()
            return LevelGlyphDrawable(
                level,
                ContextCompat.getColor(ctx, level.color),
                ContextCompat.getColor(ctx, R.color.surface_highest),
                px
            ).apply { setBounds(0, 0, px, px) }
        }
    }
}

/** Renders map pin badges: [glyph 62] in the level colour with a pointer underneath. */
object PinFactory {
    fun create(ctx: Context, db: Float, selected: Boolean = false): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val level = NoiseLevel.of(db)
        val bg = ContextCompat.getColor(ctx, level.color)
        val ink = ContextCompat.getColor(ctx, R.color.on_brand)
        val label = String.format(Locale.getDefault(), "%.0f", db)

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 13 * d
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val glyph = 13 * d
        val padH = 9 * d
        val gap = 5 * d
        val bodyH = 28 * d
        val pointer = 7 * d
        val stroke = (if (selected) 3f else 2f) * d
        val bodyW = padH * 2 + glyph + gap + text.measureText(label)
        val w = (bodyW + stroke * 2).toInt()
        val h = (bodyH + pointer + stroke * 2).toInt()

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val body = RectF(stroke, stroke, stroke + bodyW, stroke + bodyH)
        val shape = Path().apply {
            addRoundRect(body, bodyH / 2, bodyH / 2, Path.Direction.CW)
            moveTo(body.centerX() - pointer * 0.8f, body.bottom - 1)
            lineTo(body.centerX(), body.bottom + pointer)
            lineTo(body.centerX() + pointer * 0.8f, body.bottom - 1)
            close()
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke * 2
        p.strokeJoin = Paint.Join.ROUND
        p.color = if (selected) 0xFFFFFFFF.toInt() else ContextCompat.getColor(ctx, R.color.brand_navy)
        c.drawPath(shape, p)
        p.style = Paint.Style.FILL
        p.color = bg
        c.drawPath(shape, p)

        val gx = body.left + padH
        val gy = body.centerY() - glyph / 2
        LevelGlyphDrawable.drawGlyph(c, gx, gy, glyph, glyph, level, ink, ColorUtils.setAlphaComponent(ink, 70), p)
        val baseline = body.centerY() - (text.descent() + text.ascent()) / 2
        c.drawText(label, gx + glyph + gap, baseline, text)
        return bmp
    }
}
