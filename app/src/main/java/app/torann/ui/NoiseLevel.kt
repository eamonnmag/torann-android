package app.torann.ui

import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import app.torann.L10n
import app.torann.R

/** Shared noise-level scale used by the gauge, charts and map pins. */
enum class NoiseLevel(
    val bucketKey: String,
    @StringRes private val labelRes: Int,
    val shortLabel: String,
    @StringRes private val rangeRes: Int,
    @StringRes private val hintRes: Int,
    @ColorRes val color: Int,
    val upperBound: Float
) {
    QUIET("quiet", R.string.level_quiet, "<40", R.string.level_quiet_range, R.string.level_quiet_hint, R.color.level_quiet, 40f),
    MODERATE("moderate", R.string.level_moderate, "40", R.string.level_moderate_range, R.string.level_moderate_hint, R.color.level_moderate, 60f),
    BUSY("busy", R.string.level_busy, "60", R.string.level_busy_range, R.string.level_busy_hint, R.color.level_busy, 75f),
    LOUD("loud", R.string.level_loud, "75", R.string.level_loud_range, R.string.level_loud_hint, R.color.level_loud, 90f),
    EXTREME("extreme", R.string.level_extreme, "90+", R.string.level_extreme_range, R.string.level_extreme_hint, R.color.level_extreme, Float.MAX_VALUE);

    val label: String get() = L10n.str(labelRes)
    val rangeLabel: String get() = L10n.str(rangeRes)
    val hint: String get() = L10n.str(hintRes)

    companion object {
        fun of(db: Float): NoiseLevel = entries.first { db < it.upperBound }
    }
}
