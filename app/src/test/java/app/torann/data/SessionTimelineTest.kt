package app.torann.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTimelineTest {
    @Test
    fun shortSessionKeepsOneSecondResolution() {
        val t = SessionTimeline.fromSeconds(0L, List(60) { 40f }, List(60) { 45f })
        assertEquals(60, t.size)
        assertEquals(1000L, t.stepMs)
        assertEquals(40f, t.leq[0], 1e-4f)
    }

    @Test
    fun longSessionIsCappedAndEnergyAveraged() {
        // 2 h of alternating 60/70 dB seconds
        val n = 7200
        val leq = List(n) { if (it % 2 == 0) 60f else 70f }
        val t = SessionTimeline.fromSeconds(0L, leq, leq)
        assertEquals(600, t.size)
        assertEquals(12_000L, t.stepMs)
        // 10·log10((1e6 + 1e7)/2) = 67.40 dB
        assertEquals(67.40f, t.leq[0], 0.01f)
        assertEquals(70f, t.max[0], 0f)
    }

    @Test
    fun encodeRoundTrip() {
        val v = floatArrayOf(31.5f, 52.25f, 104f)
        assertArrayEquals(v, SessionTimeline.decode(SessionTimeline.encode(v)), 0f)
    }
}
