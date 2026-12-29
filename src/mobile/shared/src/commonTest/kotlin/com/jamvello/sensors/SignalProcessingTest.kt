package com.jamvello.sensors

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val MILLI = 1_000_000L
private const val GRAVITY = 9.81f

class SignalProcessingTest {

    private fun acceptedOver10Seconds(timestampsMillis: List<Long>): Int {
        val limiter = RateLimiter(100 * MILLI)
        return timestampsMillis.filter { it < 10_000 }.count { limiter.accept(it * MILLI) }
    }

    private fun assertTenHertz(accepted: Int) =
        assertTrue(accepted in 95..105, "expected 100 ± 5 samples in 10 s, got $accepted")

    @Test
    fun limiterReduces50HzTo10Hz() =
        assertTenHertz(acceptedOver10Seconds(List(500) { it * 20L }))

    @Test
    fun limiterKeeps10HzInputWithJitter() {
        val random = Random(1)
        assertTenHertz(acceptedOver10Seconds(List(100) { it * 100L + random.nextLong(-20, 21) }))
    }

    @Test
    fun limiterHandlesIrregularInput() {
        val random = Random(2)
        val times = generateSequence(0L) { it + random.nextLong(5, 60) }.takeWhile { it < 10_000 }
        assertTenHertz(acceptedOver10Seconds(times.toList()))
    }

    @Test
    fun limiterDoesNotBurstAfterAGap() {
        val limiter = RateLimiter(100 * MILLI)
        limiter.accept(0)
        val afterGap = (5_000L until 6_000L step 20).count { limiter.accept(it * MILLI) }
        assertTrue(afterGap in 9..11, "got $afterGap")
    }

    @Test
    fun filterKeepsConstantInput() {
        val filter = LowPassFilter()
        repeat(20) {
            val sample = AccelerationSample(it * 100 * MILLI, 1f, 2f, GRAVITY)
            assertEquals(sample, filter.filter(sample))
        }
    }

    @Test
    fun filterReducesHighFrequencyNoise() {
        // Alternating samples are 5 Hz, the highest frequency 10 Hz sampling can represent.
        val filter = LowPassFilter()
        val output = List(50) {
            filter.filter(AccelerationSample(it * 100 * MILLI, if (it % 2 == 0) 1f else -1f, 0f, 0f)).x
        }
        assertTrue(output.drop(10).all { abs(it) < 0.6f })
    }

    /** Runs filter and detector on a 2 Hz vertical oscillation; returns the state after each sample. */
    private fun MotionDetector.run(
        fromSecond: Int,
        toSecond: Int,
        filter: LowPassFilter,
        amplitude: (Int) -> Float,
    ): List<Boolean> = (fromSecond * 10 until toSecond * 10).map {
        val z = GRAVITY + amplitude(it) * sin(2 * PI * 2 * it / 10.0).toFloat()
        update(filter.filter(AccelerationSample(it * 100 * MILLI, 0f, 0f, z)))
    }

    @Test
    fun phoneAtRestIsStill() {
        val random = Random(3)
        val states = MotionDetector().run(0, 30, LowPassFilter()) { random.nextFloat() * 0.1f }
        assertTrue(states.none { it })
    }

    @Test
    fun walkingIsDetectedAndEndsAfterStopping() {
        val detector = MotionDetector()
        val filter = LowPassFilter()
        assertTrue(detector.run(0, 10, filter) { 2f }.last())
        val stopping = detector.run(10, 20, filter) { 0f }
        assertTrue(stopping[20], "must not switch to still right away")
        assertFalse(stopping.last())
    }

    @Test
    fun signalBetweenThresholdsDoesNotFlap() {
        // Amplitude 0.75 gives a filtered deviation of about 0.4, between 0.3 and 0.5.
        val fromStill = MotionDetector().run(0, 30, LowPassFilter()) { 0.75f }
        assertTrue(fromStill.none { it })

        val detector = MotionDetector()
        val filter = LowPassFilter()
        detector.run(0, 10, filter) { 2f }
        assertTrue(detector.run(10, 40, filter) { 0.75f }.all { it })
    }

    @Test
    fun shortBumpIsIgnored() {
        val states = MotionDetector().run(0, 20, LowPassFilter()) { if (it == 101) 2f else 0f }
        assertTrue(states.none { it })
    }
}
