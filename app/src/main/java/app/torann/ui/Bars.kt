package app.torann.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import app.torann.R
import app.torann.data.BucketCount
import java.util.Locale

/** Small helpers that render proportional bars with layout weights (no pixel maths). */
object Bars {

    private fun Context.dp(v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun Context.pill(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(100).toFloat()
        setColor(color)
    }

    /** One row per [NoiseLevel]: dot + label, rounded bar, percentage. */
    fun renderZones(container: LinearLayout, buckets: List<BucketCount>) {
        val ctx = container.context
        container.removeAllViews()
        val byKey = buckets.associate { it.bucket to it.count }
        val total = byKey.values.sum()

        NoiseLevel.entries.forEach { level ->
            val count = byKey[level.bucketKey] ?: 0
            val color = ContextCompat.getColor(ctx, level.color)
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = ctx.dp(12) }
            }
            row.addView(android.widget.ImageView(ctx).apply {
                setImageDrawable(app.torann.ui.widget.LevelGlyphDrawable.forLevel(ctx, level, 14))
                contentDescription = level.label
                layoutParams = LinearLayout.LayoutParams(ctx.dp(14), ctx.dp(14)).apply { marginEnd = ctx.dp(10) }
            })
            row.addView(TextView(ctx).apply {
                text = "${level.label}\n${level.rangeLabel}"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                setLineSpacing(0f, 0.95f)
                layoutParams = LinearLayout.LayoutParams(ctx.dp(92), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            row.addView(weightedBar(ctx, listOf(count to color), total, ctx.dp(10)).apply {
                layoutParams = LinearLayout.LayoutParams(0, ctx.dp(10), 1f)
            })
            row.addView(TextView(ctx).apply {
                text = if (total > 0) String.format(Locale.getDefault(), "%.0f%%", 100f * count / total) else "–"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(ctx.dp(44), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            container.addView(row)
        }
    }

    /** Compact horizontal legend: glyph + short label per level. */
    fun renderLegend(container: LinearLayout, short: Boolean, textColorRes: Int = R.color.text_secondary) {
        val ctx = container.context
        container.removeAllViews()
        NoiseLevel.entries.forEachIndexed { i, level ->
            container.addView(TextView(ctx).apply {
                text = if (short) level.shortLabel else level.label
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelSmall)
                setTextColor(ContextCompat.getColor(ctx, textColorRes))
                val g = app.torann.ui.widget.LevelGlyphDrawable.forLevel(ctx, level, 12)
                setCompoundDrawablesRelative(g, null, null, null)
                compoundDrawablePadding = ctx.dp(4)
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = if (short) LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (i > 0) marginStart = ctx.dp(10) }
                else LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
    }

    /**
     * A rounded track filled with segments proportional to their counts.
     * Remaining (total - sum) is left as empty track.
     */
    fun weightedBar(ctx: Context, parts: List<Pair<Int, Int>>, total: Int, heightPx: Int): LinearLayout {
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ctx.pill(ContextCompat.getColor(ctx, R.color.surface_highest))
            clipToOutline = true
            minimumHeight = heightPx
        }
        val filled = parts.sumOf { it.first }
        parts.filter { it.first > 0 }.forEach { (count, color) ->
            bar.addView(View(ctx).apply {
                setBackgroundColor(color)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, count.toFloat())
            })
        }
        val empty = (total - filled).coerceAtLeast(0)
        if (empty > 0 || filled == 0) bar.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, if (filled == 0) 1f else empty.toFloat()
            )
        })
        return bar
    }
}
