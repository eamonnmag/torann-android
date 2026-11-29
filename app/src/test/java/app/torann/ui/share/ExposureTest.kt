package app.torann.ui.share

import org.junit.Assert.assertEquals
import org.junit.Test

class ExposureTest {
    @Test fun eightHoursAt85() = assertEquals(8.0, Exposure.allowedHours(85.0), 1e-9)
    @Test fun halvesEvery3dB() {
        assertEquals(4.0, Exposure.allowedHours(88.0), 1e-9)
        assertEquals(0.25, Exposure.allowedHours(100.0), 1e-9) // 15 minutes
    }
    @Test fun dose() {
        assertEquals(100.0, Exposure.dosePercent(85.0, 8.0), 1e-9)
        assertEquals(900.0, Exposure.dosePercent(100.0, 2.25), 1e-9) // 2 h 15 min at 100 dBA
    }
    @Test fun formats() {
        assertEquals("15 min", Exposure.formatDuration(0.25))
        assertEquals("45 s", Exposure.formatDuration(45 / 3600.0))
        assertEquals("2 h 15 min", Exposure.formatDuration(2.25))
        assertEquals("8 h", Exposure.formatDuration(8.0))
    }
}
