package app.torann.export

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/** One exported note plus (optionally) the measured levels around it. */
data class ExportRow(
    val timestamp: Long,
    val tagIds: List<String>,
    val tagLabels: List<String>,
    val text: String?,
    val levelAtNote: Float?,
    val latitude: Double?,
    val longitude: Double?,
    val window: WindowStats? = null
)

/** Stored readings within ± the export window around a note. */
data class WindowStats(val leq: Float, val max: Float, val min: Float, val count: Int)

/** Builds RFC 4180 CSV for notes. Pure Kotlin so it can be unit-tested. */
object NoteCsv {

    fun header(includeWindow: Boolean, windowMinutes: Int): List<String> = buildList {
        addAll(listOf("timestamp_utc", "date_local", "time_local", "tags", "tag_ids", "note", "level_at_note_db"))
        if (includeWindow) addAll(listOf(
            "leq_pm${windowMinutes}min_db", "max_pm${windowMinutes}min_db",
            "min_pm${windowMinutes}min_db", "readings_pm${windowMinutes}min"
        ))
        addAll(listOf("latitude", "longitude", "map_link"))
    }

    fun build(rows: List<ExportRow>, includeWindow: Boolean, windowMinutes: Int, zone: ZoneId): String {
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(zone)
        val time = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(zone)
        val sb = StringBuilder()
        sb.append(line(header(includeWindow, windowMinutes)))
        rows.forEach { r ->
            val instant = Instant.ofEpochMilli(r.timestamp)
            val cells = mutableListOf(
                DateTimeFormatter.ISO_INSTANT.format(instant),
                date.format(instant),
                time.format(instant),
                r.tagLabels.joinToString("; "),
                r.tagIds.joinToString(";"),
                r.text.orEmpty(),
                r.levelAtNote?.let { num(it) }.orEmpty()
            )
            if (includeWindow) {
                val w = r.window
                cells += listOf(
                    w?.let { num(it.leq) }.orEmpty(), w?.let { num(it.max) }.orEmpty(),
                    w?.let { num(it.min) }.orEmpty(), w?.count?.toString() ?: "0"
                )
            }
            cells += listOf(
                r.latitude?.let { String.format(Locale.US, "%.5f", it) }.orEmpty(),
                r.longitude?.let { String.format(Locale.US, "%.5f", it) }.orEmpty(),
                if (r.latitude != null && r.longitude != null) String.format(
                    Locale.US, "https://www.openstreetmap.org/?mlat=%.5f&mlon=%.5f#map=17/%.5f/%.5f",
                    r.latitude, r.longitude, r.latitude, r.longitude
                ) else ""
            )
            sb.append(line(cells))
        }
        return sb.toString()
    }

    private fun num(v: Float) = String.format(Locale.US, "%.1f", v)

    private fun line(cells: List<String>) = cells.joinToString(",") { escape(it) } + "\r\n"

    /** RFC 4180: quote fields containing comma, quote or line breaks; double inner quotes. */
    fun escape(s: String): String {
        // Neutralise spreadsheet formula injection (cells starting with = + - @).
        val safe = if (s.isNotEmpty() && s[0] in "=+-@" && s.toDoubleOrNull() == null) "'$s" else s
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    /** Energy-average (Leq) of dB values. */
    fun leq(levels: List<Float>): Float? {
        if (levels.isEmpty()) return null
        val mean = levels.sumOf { 10.0.pow(it / 10.0) } / levels.size
        return (10 * log10(mean)).toFloat()
    }

    fun window(levels: List<Float>): WindowStats? {
        val l = leq(levels) ?: return null
        return WindowStats(l, levels.max(), levels.min(), levels.size)
    }
}
