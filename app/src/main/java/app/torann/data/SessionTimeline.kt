package app.torann.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow

/**
 * Compact per-session timeline: up to [MAX_POINTS] buckets, each holding the
 * energy-averaged level (Leq) and the maximum level for that bucket.
 */
data class SessionTimeline(val startTs: Long, val stepMs: Long, val leq: FloatArray, val max: FloatArray) {

    val size get() = leq.size
    fun timeAt(i: Int) = startTs + i * stepMs + stepMs / 2

    companion object {
        const val MAX_POINTS = 600

        /**
         * Downsamples per-second samples (Leq and max per second) to at most
         * [maxPoints] buckets of a whole number of seconds.
         */
        fun fromSeconds(startTs: Long, secLeq: List<Float>, secMax: List<Float>, maxPoints: Int = MAX_POINTS): SessionTimeline {
            val n = secLeq.size
            val k = maxOf(1, ceil(n / maxPoints.toDouble()).toInt())
            val buckets = (n + k - 1) / k
            val leq = FloatArray(buckets)
            val max = FloatArray(buckets)
            for (b in 0 until buckets) {
                val from = b * k
                val to = minOf(n, from + k)
                var e = 0.0
                var m = Float.NEGATIVE_INFINITY
                for (i in from until to) {
                    e += 10.0.pow(secLeq[i] / 10.0)
                    if (secMax[i] > m) m = secMax[i]
                }
                leq[b] = (10 * log10(e / (to - from))).toFloat()
                max[b] = m
            }
            return SessionTimeline(startTs, k * 1000L, leq, max)
        }

        /** Fallback for sessions without a stored timeline: one bucket per stored reading. */
        fun fromReadings(points: List<TimelinePoint>): SessionTimeline? {
            if (points.size < 2) return null
            val step = ((points.last().timestamp - points.first().timestamp) / (points.size - 1)).coerceAtLeast(1000L)
            val v = FloatArray(points.size) { points[it].decibelLevel }
            return SessionTimeline(points.first().timestamp - step / 2, step, v, v.copyOf())
        }

        fun encode(values: FloatArray): ByteArray =
            ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putFloat(it) } }.array()

        fun decode(bytes: ByteArray): FloatArray {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(bytes.size / 4) { bb.getFloat() }
        }
    }

    override fun equals(other: Any?) = other is SessionTimeline && startTs == other.startTs && stepMs == other.stepMs &&
        leq.contentEquals(other.leq) && max.contentEquals(other.max)
    override fun hashCode() = (startTs * 31 + stepMs).toInt() * 31 + leq.contentHashCode()
}
