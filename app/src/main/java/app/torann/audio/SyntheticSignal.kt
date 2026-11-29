package app.torann.audio

import java.util.Random
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates PCM that measures as a slowly wandering A-weighted level
 * (roughly 50–74 dBA given [baseOffsetDb]). Used only by the demo build.
 * A 1 kHz tone is used because A-weighting is 0 dB there.
 */
class SyntheticSignal(private val sampleRate: Int, private val baseOffsetDb: Double) {
    private val rnd = Random(7)
    private var phase = 0.0
    private var level = 58.0
    private var target = 64.0
    private var ticks = 0

    fun fill(buf: ShortArray): Int {
        if (ticks++ % 25 == 0) target = 52.0 + rnd.nextDouble() * 20.0
        level += (target - level) * 0.12 + rnd.nextGaussian() * 1.4
        // mean square of a sine with amplitude a is a²/2
        val a = sqrt(2 * 10.0.pow((level - baseOffsetDb) / 10.0)).coerceAtMost(0.95)
        val step = 2 * PI * 1000.0 / sampleRate
        for (i in buf.indices) {
            phase += step
            val v = a * sin(phase) + a * 0.15 * rnd.nextGaussian()
            buf[i] = (v.coerceIn(-1.0, 1.0) * 32767).toInt().toShort()
        }
        if (phase > 2 * PI * 1e6) phase %= 2 * PI
        return buf.size
    }
}
