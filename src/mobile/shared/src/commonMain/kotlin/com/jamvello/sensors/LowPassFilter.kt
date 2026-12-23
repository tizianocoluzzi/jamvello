package com.jamvello.sensors

/**
 * First-order low-pass filter applied to each axis.
 *
 * At 10 Hz the default [alpha] gives a cutoff of about 2.2 Hz, which keeps the walking cadence
 * (about 2 Hz) that [MotionDetector] relies on.
 */
class LowPassFilter(private val alpha: Float = 0.7f) {
    private var previous: AccelerationSample? = null

    fun filter(sample: AccelerationSample): AccelerationSample {
        val last = previous ?: sample
        return sample.copy(
            x = last.x + alpha * (sample.x - last.x),
            y = last.y + alpha * (sample.y - last.y),
            z = last.z + alpha * (sample.z - last.z),
        ).also { previous = it }
    }
}
