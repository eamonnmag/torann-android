package app.torann.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionBackfillTest {
    private fun r(min: Int, db: Float) = BackfillRow(min * 60_000L, db, 53.3409, -6.2603)

    @Test
    fun splitsOnGapsAndDropsTinyChunks() {
        val rows = listOf(r(0, 60f), r(1, 70f), r(2, 60f), /* 30 min gap */ r(32, 50f), r(33, 50f), /* gap */ r(60, 40f), r(61, 40f), r(62, 40f))
        val s = SessionBackfill.split(rows)
        assertEquals(2, s.size) // middle chunk has only 2 readings
        assertEquals(0L, s[0].startTs)
        assertEquals(2 * 60_000L, s[0].endTs)
        assertEquals(70f, s[0].peakDb!!, 0f)
        // Leq of 60,70,60 = 10·log10((1e6+1e7+1e6)/3) = 66.02 dB
        assertEquals(66.02f, s[0].leq!!, 0.01f)
        assertEquals(53.341, s[0].latitude!!, 1e-9)
    }
}
