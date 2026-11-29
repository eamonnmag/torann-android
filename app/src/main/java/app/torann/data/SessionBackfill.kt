package app.torann.data

import android.content.Context
import androidx.core.content.edit
import kotlin.math.log10
import kotlin.math.pow

/**
 * One-off: builds sessions from readings recorded before sessions existed.
 * Readings are only stored while monitoring, so a gap longer than [GAP_MS]
 * marks the boundary between two recordings.
 */
object SessionBackfill {
    private const val GAP_MS = 10 * 60_000L
    private const val MIN_READINGS = 3

    suspend fun runOnce(context: Context) {
        val prefs = context.getSharedPreferences("torann_migrations", Context.MODE_PRIVATE)
        if (prefs.getBoolean("sessions_backfilled", false)) return
        val db = TorannDatabase.getInstance(context)
        if (db.sessionDao().count() == 0) {
            val rows = db.noiseMeasurementDao().allForBackfill()
            db.sessionDao().insertAll(split(rows))
        }
        prefs.edit { putBoolean("sessions_backfilled", true) }
    }

    fun split(rows: List<BackfillRow>): List<Session> {
        val out = ArrayList<Session>()
        var start = 0
        for (i in 1..rows.size) {
            if (i == rows.size || rows[i].timestamp - rows[i - 1].timestamp > GAP_MS) {
                val chunk = rows.subList(start, i)
                if (chunk.size >= MIN_READINGS) out += summarise(chunk)
                start = i
            }
        }
        return out
    }

    private fun summarise(chunk: List<BackfillRow>): Session {
        val levels = chunk.map { it.decibelLevel }
        val leq = 10 * log10(levels.sumOf { 10.0.pow(it / 10.0) } / levels.size)
        // most frequent ~100 m cell as the session's place
        val place = chunk.filter { it.latitude != null && it.longitude != null }
            .groupingBy { Math.round(it.latitude!! * 1000) to Math.round(it.longitude!! * 1000) }
            .eachCount().maxByOrNull { it.value }?.key
        return Session(
            startTs = chunk.first().timestamp,
            endTs = chunk.last().timestamp,
            leq = leq.toFloat(),
            minDb = levels.min(),
            peakDb = levels.max(),
            latitude = place?.first?.div(1000.0),
            longitude = place?.second?.div(1000.0)
        )
    }
}
