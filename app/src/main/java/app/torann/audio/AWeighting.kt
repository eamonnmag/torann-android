package app.torann.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * IEC 61672 A-weighting as a cascade of six first-order IIR sections, derived
 * from the analog prototype
 *
 *   H(s) = k·s⁴ / ((s+ω1)² (s+ω2) (s+ω3) (s+ω4)²)
 *
 * with f1 = 20.598997 Hz, f2 = 107.65265 Hz, f3 = 737.86223 Hz, f4 = 12194.217 Hz,
 * via the plain bilinear transform. Gain is normalised to 0 dB at 1 kHz.
 *
 * Measured against the analog closed form (see AWeightingTest): within 0.05 dB
 * from 31.5 Hz to 4 kHz; about −0.5 to −0.7 dB at 8 kHz depending on sample rate
 * (bilinear frequency warping). Pre-warping the poles was tried and was worse overall.
 */
class AWeighting(private val sampleRate: Double) {

    private val n = 6
    private val b0 = DoubleArray(n)
    private val b1 = DoubleArray(n)
    private val a1 = DoubleArray(n)
    private val x1 = DoubleArray(n)
    private val y1 = DoubleArray(n)
    private val gain: Double

    init {
        // first four sections pair a zero at s = 0 with a pole (high-pass form)
        val poles = doubleArrayOf(F1, F1, F4, F4, F2, F3)
        val k = 2 * sampleRate
        for (i in 0 until n) {
            val wa = 2 * PI * poles[i]
            val wd = wa
            val norm = k + wd
            if (i < 4) { b0[i] = k / norm; b1[i] = -k / norm }
            else { b0[i] = wd / norm; b1[i] = wd / norm }
            a1[i] = (wd - k) / norm
        }
        gain = 1.0 / magnitude(1000.0)
    }

    /** Linear magnitude of the digital filter (before normalisation) at [freq] Hz. */
    fun magnitude(freq: Double): Double {
        val w = 2 * PI * freq / sampleRate
        val zr = cos(w); val zi = -sin(w) // z⁻¹
        var mag = 1.0
        for (i in 0 until n) {
            val nr = b0[i] + b1[i] * zr; val ni = b1[i] * zi
            val dr = 1 + a1[i] * zr; val di = a1[i] * zi
            mag *= sqrt((nr * nr + ni * ni) / (dr * dr + di * di))
        }
        return mag
    }

    /** Normalised response in dB (0 dB at 1 kHz). */
    fun responseDb(freq: Double) = 20 * kotlin.math.log10(magnitude(freq) * gain)

    fun reset() { x1.fill(0.0); y1.fill(0.0) }

    /**
     * Filters [count] PCM-16 samples and returns the mean square of the
     * A-weighted signal, normalised to full scale (1.0 = full-scale square wave).
     * Filter state carries over between calls.
     */
    fun meanSquare(samples: ShortArray, count: Int): Double {
        var sum = 0.0
        for (j in 0 until count) {
            var v = samples[j] / 32768.0
            for (i in 0 until n) {
                val y = b0[i] * v + b1[i] * x1[i] - a1[i] * y1[i]
                x1[i] = v; y1[i] = y
                v = y
            }
            v *= gain
            sum += v * v
        }
        return if (count > 0) sum / count else 0.0
    }

    companion object {
        const val F1 = 20.598997
        const val F2 = 107.65265
        const val F3 = 737.86223
        const val F4 = 12194.217

        /** Analog A-weighting (dB) from the IEC 61672 closed form, normalised to 0 dB at 1 kHz. */
        fun analogDb(f: Double): Double {
            fun ra(x: Double): Double {
                val x2 = x * x
                return F4 * F4 * x2 * x2 /
                    ((x2 + F1 * F1) * sqrt((x2 + F2 * F2) * (x2 + F3 * F3)) * (x2 + F4 * F4))
            }
            return 20 * kotlin.math.log10(ra(f) / ra(1000.0))
        }
    }
}
