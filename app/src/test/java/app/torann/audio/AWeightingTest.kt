package app.torann.audio

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin

class AWeightingTest {

    private val fs = 44100.0
    private val filter = AWeighting(fs)

    @Test
    fun matchesAnalogPrototype() {
        // Octave-band centres from 31.5 Hz to 8 kHz
        val freqs = doubleArrayOf(31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0)
        for (fs in doubleArrayOf(44100.0, 48000.0)) for (f in freqs) {
            val filter = AWeighting(fs)
            val digital = filter.responseDb(f)
            val analog = AWeighting.analogDb(f)
            println(String.format("%7.1f Hz  digital %7.2f dB  analog %7.2f dB  diff %5.2f", f, digital, analog, digital - analog))
            assertEquals("at $f Hz, fs=$fs", analog, digital, if (f <= 4000.0) 0.1 else 1.0)
        }
    }

    @Test
    fun oneKilohertzIsUnityGain() {
        assertEquals(0.0, filter.responseDb(1000.0), 1e-9)
    }

    @Test
    fun fullScaleSineAtOneKilohertzIsMinus3dBFS() {
        // A full-scale sine has mean square 0.5 → 10·log10(0.5) ≈ −3.01 dBFS
        val n = 44100
        val pcm = ShortArray(n) { (32767 * sin(2 * PI * 1000.0 * it / fs)).toInt().toShort() }
        val f = AWeighting(fs)
        f.meanSquare(pcm, n) // settle filter state
        val ms = f.meanSquare(pcm, n)
        assertEquals(-3.01, 10 * log10(ms), 0.1)
    }
}
