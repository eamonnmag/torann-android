package app.torann.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class NoteCsvTest {

    @Test
    fun escapesCommasQuotesAndNewlines() {
        assertEquals("plain", NoteCsv.escape("plain"))
        assertEquals("\"a,b\"", NoteCsv.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", NoteCsv.escape("say \"hi\""))
        assertEquals("\"line1\nline2\"", NoteCsv.escape("line1\nline2"))
    }

    @Test
    fun neutralisesFormulaInjectionButKeepsNegativeNumbers() {
        assertEquals("'=HYPERLINK(1)", NoteCsv.escape("=HYPERLINK(1)").removeSurrounding("\""))
        assertEquals("-3.5", NoteCsv.escape("-3.5"))
    }

    @Test
    fun leqIsEnergyAverage() {
        // Two equal levels → same level
        assertEquals(60f, NoteCsv.leq(listOf(60f, 60f))!!, 1e-4f)
        // 60 and 70 dB: 10·log10((10^6 + 10^7)/2) = 67.40 dB
        assertEquals(67.40f, NoteCsv.leq(listOf(60f, 70f))!!, 0.01f)
        assertNull(NoteCsv.leq(emptyList()))
    }

    @Test
    fun buildsRowsWithLocalTimeAndWindow() {
        val row = ExportRow(
            timestamp = 1_764_340_000_000L, // 2025-11-28T14:26:40Z
            tagIds = listOf("construction", "custom:Leaf blower"),
            tagLabels = listOf("Construction", "Leaf blower"),
            text = "Jackhammer, again",
            levelAtNote = 72.34f,
            latitude = 46.20912, longitude = 6.17123,
            window = WindowStats(70f, 81.2f, 55f, 120)
        )
        val csv = NoteCsv.build(listOf(row), includeWindow = true, windowMinutes = 5, zone = ZoneId.of("Europe/Zurich"))
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("timestamp_utc,date_local,time_local,tags,tag_ids,note,level_at_note_db,leq_pm5min_db"))
        assertTrue(lines[1].startsWith("2025-11-28T14:26:40Z,2025-11-28,15:26:40,Construction; Leaf blower,construction;custom:Leaf blower,\"Jackhammer, again\",72.3,70.0,81.2,55.0,120,46.20912,6.17123,"))
    }
}
