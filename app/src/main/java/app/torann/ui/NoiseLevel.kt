package app.torann.ui

import androidx.annotation.ColorRes
import app.torann.R

/** Shared noise-level scale used by the gauge, charts and map pins. */
enum class NoiseLevel(
    val bucketKey: String,
    val label: String,
    val shortLabel: String,
    val rangeLabel: String,
    val hint: String,
    @ColorRes val color: Int,
    val upperBound: Float
) {
    QUIET("quiet", "Quiet", "<40", "Under 40 dB", "Library, quiet room", R.color.level_quiet, 40f),
    MODERATE("moderate", "Moderate", "40", "40–59 dB", "Conversation, office", R.color.level_moderate, 60f),
    BUSY("busy", "Busy", "60", "60–74 dB", "Busy restaurant, traffic", R.color.level_busy, 75f),
    LOUD("loud", "Loud", "75", "75–89 dB", "Heavy traffic, loud music", R.color.level_loud, 90f),
    EXTREME("extreme", "Very loud", "90+", "90+ dB", "Long exposure can harm hearing", R.color.level_extreme, Float.MAX_VALUE);

    companion object {
        fun of(db: Float): NoiseLevel = entries.first { db < it.upperBound }
    }
}
