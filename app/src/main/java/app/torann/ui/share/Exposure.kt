package app.torann.ui.share

import kotlin.math.pow

/**
 * Noise dose using the NIOSH Recommended Exposure Limit (1998):
 * 85 dBA for 8 hours, with a 3 dB exchange rate (allowed time halves for every 3 dB above 85).
 */
object Exposure {
    const val REL_DB = 85.0
    const val REL_HOURS = 8.0
    const val EXCHANGE_DB = 3.0

    /** Hours of exposure allowed per day at [leq] dBA. */
    fun allowedHours(leq: Double): Double = REL_HOURS / 2.0.pow((leq - REL_DB) / EXCHANGE_DB)

    /** Daily noise dose in percent for [durationHours] at [leq] dBA. */
    fun dosePercent(leq: Double, durationHours: Double): Double = 100.0 * durationHours / allowedHours(leq)

    fun formatDuration(hours: Double, over24h: String = "> 24 h"): String {
        val minutes = hours * 60
        return when {
            minutes < 1 -> "${(minutes * 60).toInt().coerceAtLeast(1)} s"
            minutes < 60 -> "${minutes.toInt()} min"
            hours < 24 -> {
                val h = hours.toInt(); val m = ((hours - h) * 60).toInt()
                if (m == 0) "$h h" else "$h h $m min"
            }
            else -> over24h
        }
    }
}
