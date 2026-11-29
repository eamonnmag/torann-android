package app.torann.demo

import android.content.Context
import androidx.core.content.edit
import app.torann.data.Annotation
import app.torann.data.NoiseMeasurement
import app.torann.data.Settings
import app.torann.data.TorannDatabase
import kotlinx.coroutines.runBlocking
import java.util.Calendar
import java.util.Random

/**
 * Demo build only: fills the database with ~30 days of synthetic readings and
 * notes around public places in central Dublin, for store screenshots.
 * All values are generated from simple per-place models — not real measurements.
 */
object DemoSeeder {

    private data class Spot(
        val lat: Double, val lng: Double, val base: Double, val spread: Double,
        val hourAdj: (Int) -> Double = { 0.0 }
    )

    private val home = Spot(53.3316, -6.2652, 44.0, 3.0) { h -> if (h < 7 || h >= 23) -7.0 else 0.0 }
    private val oconnell = Spot(53.3498, -6.2603, 70.0, 3.5)
    private val canal = Spot(53.3393, -6.2386, 58.0, 4.0)
    private val green = Spot(53.3382, -6.2591, 49.0, 3.0)
    private val grafton = Spot(53.3409, -6.2603, 66.0, 3.5)
    private val templeBar = Spot(53.3452, -6.2643, 72.0, 4.5) { h -> if (h >= 21 || h < 2) 4.0 else 0.0 }
    private val park = Spot(53.3559, -6.3298, 41.0, 3.0)

    @JvmStatic
    fun seed(context: Context) {
        val prefs = context.getSharedPreferences("demo", Context.MODE_PRIVATE)
        if (prefs.getBoolean("seeded", false)) return
        runBlocking { seedNow(context) }
        // Concert levels exceed what an uncalibrated phone can show (~90 dBA at full scale),
        // so the demo assumes a calibrated phone.
        Settings.setCalibrationOffset(context, 12f)
        Settings.addCustomTag(context, "Leaf blower")
        Settings.addCustomTag(context, "Bin lorry")
        prefs.edit { putBoolean("seeded", true) }
    }

    private suspend fun seedNow(context: Context) {
        val db = TorannDatabase.getInstance(context)
        val rnd = Random(42)
        val now = System.currentTimeMillis()
        val rows = ArrayList<NoiseMeasurement>(60_000)

        // Concert yesterday 20:30–22:45 at 3Arena (public venue)
        val concertStart = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -1); set(Calendar.HOUR_OF_DAY, 20); set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val concertEnd = concertStart + 135 * 60_000L

        val dayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -29)
        }
        repeat(30) {
            val cal = dayStart.clone() as Calendar
            val weekend = cal.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
            val friSat = cal.get(Calendar.DAY_OF_WEEK).let { it == Calendar.FRIDAY || it == Calendar.SATURDAY }
            val construction = !weekend
            var t = cal.timeInMillis
            val end = t + 24 * 3600_000L
            while (t < end && t <= now) {
                if (t in concertStart..concertEnd) { t += 60_000L; continue }
                val c = Calendar.getInstance().apply { timeInMillis = t }
                val h = c.get(Calendar.HOUR_OF_DAY)
                val m = h * 60 + c.get(Calendar.MINUTE)
                val spot = where(m, weekend, friSat)
                var level = spot.base + spot.hourAdj(h) + rnd.nextGaussian() * spot.spread
                if (spot === canal && construction && h in 8..15 && rnd.nextDouble() < 0.35) level += 10 + rnd.nextDouble() * 8
                if (spot === oconnell && rnd.nextDouble() < 0.04) level += 12 // sirens / mopeds
                level = level.coerceIn(30.0, 96.0)
                val jitter = { rnd.nextGaussian() * 0.00002 } // stays within one ~100 m map cell
                rows += NoiseMeasurement(
                    timestamp = t, decibelLevel = level.toFloat(),
                    location = null, latitude = spot.lat + jitter(), longitude = spot.lng + jitter(),
                    note = null, isPeak = false
                )
                t += if (spot === home && (h < 7 || h >= 23)) 180_000L else 60_000L
            }
            dayStart.add(Calendar.DAY_OF_YEAR, 1)
        }
        // concert readings every 15 s
        val arenaLat = 53.3475; val arenaLng = -6.2285
        var ct = concertStart
        while (ct <= concertEnd && ct <= now) {
            val min = (ct - concertStart) / 60_000.0
            var level = when {
                min < 30 -> 80.0 + rnd.nextGaussian() * 2.5                       // support act / crowd
                min < 125 -> {                                                    // main set: ~4 min songs, short breaks
                    val inSong = ((min - 30) % 4.5) < 4.0
                    if (inSong) 97.0 + rnd.nextGaussian() * 1.8 else 89.0 + rnd.nextGaussian() * 2.0
                }
                else -> 99.5 + rnd.nextGaussian() * 1.5                           // encore
            }
            level = level.coerceIn(70.0, 103.5)
            rows += NoiseMeasurement(timestamp = ct, decibelLevel = level.toFloat(), location = null,
                latitude = arenaLat, longitude = arenaLng, note = null, isPeak = false)
            ct += 15_000L
        }
        db.noiseMeasurementDao().insertAll(rows)

        // Sessions: the concert (titled), weekday commutes and Friday nights out
        fun session(from: Long, to: Long, title: String? = null): app.torann.data.Session? {
            val chunk = rows.filter { it.timestamp in from..to }
            if (chunk.size < 3) return null
            val lv = chunk.map { it.decibelLevel }
            val leq = 10 * kotlin.math.log10(lv.sumOf { Math.pow(10.0, it / 10.0) } / lv.size)
            return app.torann.data.Session(
                startTs = chunk.first().timestamp, endTs = chunk.last().timestamp,
                leq = leq.toFloat(), minDb = lv.min(),
                peakDb = lv.max() + 1.5f, // Fast peak sits a little above stored averages
                latitude = chunk.first().latitude, longitude = chunk.first().longitude, title = title
            )
        }
        val sessions = mutableListOf<app.torann.data.Session>()
        session(concertStart, concertEnd, "Concert at 3Arena")?.let { sessions += it }
        for (d in 0..13) {
            val day = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -d); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val dow = day.get(Calendar.DAY_OF_WEEK)
            fun at(h: Int, m: Int) = (day.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis
            if (dow != Calendar.SATURDAY && dow != Calendar.SUNDAY) session(at(7, 50), at(8, 40))?.let { sessions += it }
            if (dow == Calendar.FRIDAY) session(at(20, 15), at(23, 30))?.let { sessions += it }
            if (dow == Calendar.SATURDAY) session(at(14, 0), at(17, 20))?.let { sessions += it }
        }
        db.sessionDao().insertAll(sessions)

        // Notes: (days ago, hour, minute, spot, tags, text, extra dB)
        data class N(val d: Int, val h: Int, val m: Int, val s: Spot, val tags: String, val text: String?, val extra: Double = 0.0)
        val notes = listOf(
            N(0, 9, 40, canal, "construction,machinery", "Jackhammer at the corner site again", 14.0),
            N(0, 8, 20, oconnell, "mopeds,cars", "Delivery mopeds weaving through traffic", 6.0),
            N(1, 22, 15, templeBar, "music,people", "Live music spilling out of the pubs", 6.0),
            N(1, 12, 50, green, "nature,people", "Calm lunch by the pond"),
            N(2, 23, 40, home, "neighbours", "Party upstairs", 14.0),
            N(2, 8, 25, oconnell, "sirens", "Ambulance", 16.0),
            N(3, 10, 5, canal, "construction", "Concrete pour, trucks idling", 12.0),
            N(4, 17, 55, grafton, "music,people", "Buskers on Grafton Street", 4.0),
            N(5, 11, 30, park, "dogs,nature", null),
            N(5, 7, 10, home, "custom:Bin lorry", "Collection day", 18.0),
            N(6, 21, 45, templeBar, "people,music", "Stag party singing", 8.0),
            N(7, 9, 15, canal, "construction,trucks", null, 13.0),
            N(8, 13, 5, green, "custom:Leaf blower", "Park maintenance", 15.0),
            N(9, 8, 35, oconnell, "trucks,cars", "Rush hour", 5.0),
            N(10, 14, 20, park, "aircraft", "Low plane overhead", 9.0),
            N(12, 9, 50, canal, "construction", "Pile driving", 16.0),
            N(13, 22, 50, templeBar, "people", null, 5.0),
            N(15, 18, 10, grafton, "street,people", null, 3.0),
            N(18, 8, 15, oconnell, "trains", "Luas bell", 7.0),
            N(21, 10, 40, canal, "construction,machinery", null, 12.0),
            N(24, 23, 20, home, "neighbours,music", "Bass through the wall", 10.0),
            N(27, 8, 40, oconnell, "mopeds", null, 6.0),
        )
        val dao = db.annotationDao()
        notes.forEach { n ->
            val ts = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -n.d)
                set(Calendar.HOUR_OF_DAY, n.h); set(Calendar.MINUTE, n.m); set(Calendar.SECOND, 0)
            }.timeInMillis
            if (ts > now) return@forEach
            dao.upsert(
                Annotation(
                    timestamp = ts, tags = n.tags, text = n.text,
                    decibelLevel = (n.s.base + n.extra + rnd.nextGaussian() * 2).toFloat(),
                    latitude = n.s.lat, longitude = n.s.lng
                )
            )
        }
    }

    /** Where the demo person is at minute-of-day [m]. */
    private fun where(m: Int, weekend: Boolean, friSat: Boolean): Spot = when {
        m < 7 * 60 + 30 -> home
        weekend -> when {
            m < 10 * 60 -> home
            m < 13 * 60 -> park
            m < 14 * 60 -> green
            m < 17 * 60 + 30 -> grafton
            friSat && m >= 20 * 60 -> templeBar
            else -> home
        }
        m < 8 * 60 + 45 -> oconnell
        m < 12 * 60 + 30 -> canal
        m < 13 * 60 + 15 -> green
        m < 17 * 60 + 30 -> canal
        m < 18 * 60 + 30 -> grafton
        friSat && m >= 20 * 60 -> templeBar
        else -> home
    }
}
