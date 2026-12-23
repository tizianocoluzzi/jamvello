package com.jamvello.sensors

import kotlin.math.sqrt

private const val SECOND_NANOS = 1_000_000_000L

/**
 * Decides whether the user is moving from how much the acceleration magnitude varies.
 *
 * Gravity is constant, so it does not affect the standard deviation. Two thresholds and two hold
 * times stop the state from flapping. The values are starting points, to be tuned on a real phone.
 */
class MotionDetector(
    private val movingThreshold: Double = 0.5,
    private val stillThreshold: Double = 0.3,
    private val movingHoldNanos: Long = 1 * SECOND_NANOS,
    private val stillHoldNanos: Long = 5 * SECOND_NANOS,
    private val windowNanos: Long = 2 * SECOND_NANOS,
) {
    private class Magnitude(val timestampNanos: Long, val value: Double)

    private val window = ArrayDeque<Magnitude>()
    private var changeStartedAt: Long? = null

    var isMoving = false
        private set

    fun update(sample: AccelerationSample): Boolean {
        val now = sample.timestampNanos
        window.addLast(Magnitude(now, sample.magnitude()))
        while (now - window.first().timestampNanos >= windowNanos) window.removeFirst()
        if (window.size < MIN_SAMPLES) {
            changeStartedAt = null
            return isMoving
        }

        val deviation = standardDeviation()
        val wantsChange = if (isMoving) deviation < stillThreshold else deviation > movingThreshold
        if (!wantsChange) {
            changeStartedAt = null
            return isMoving
        }

        val startedAt = changeStartedAt ?: now.also { changeStartedAt = it }
        if (now - startedAt >= if (isMoving) stillHoldNanos else movingHoldNanos) {
            isMoving = !isMoving
            changeStartedAt = null
        }
        return isMoving
    }

    private fun standardDeviation(): Double {
        val mean = window.sumOf { it.value } / window.size
        return sqrt(window.sumOf { (it.value - mean) * (it.value - mean) } / window.size)
    }

    private fun AccelerationSample.magnitude(): Double =
        sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z)

    private companion object {
        const val MIN_SAMPLES = 10
    }
}
