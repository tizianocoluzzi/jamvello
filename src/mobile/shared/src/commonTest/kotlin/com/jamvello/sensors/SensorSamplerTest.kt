package com.jamvello.sensors

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SensorSamplerTest {

    /** 50 Hz input: still for 10 s, walking until 30 s, then still. */
    private fun TestScope.accelerometer() = object : AccelerometerSource {
        override val samples: Flow<AccelerationSample> = flow {
            while (true) {
                val now = currentTime
                val amplitude = if (now in 10_000 until 30_000) 2.0 else 0.0
                val z = 9.81 + amplitude * sin(2 * PI * 2 * now / 1_000)
                emit(AccelerationSample(now * 1_000_000, 0f, 0f, z.toFloat()))
                delay(20)
            }
        }
    }

    private class FakeLocation(private val error: Throwable? = null) : LocationSource {
        val requests = mutableListOf<Long>()
        var active = 0

        override fun updates(intervalMillis: Long): Flow<LocationSample> = flow {
            requests += intervalMillis
            error?.let { throw it }
            active++
            try {
                while (true) {
                    emit(LocationSample(0, 41.9, 12.5, 5f))
                    delay(intervalMillis)
                }
            } finally {
                active--
            }
        }
    }

    private fun TestScope.collectFor(millis: Long, location: LocationSource): List<SensorReading> {
        val readings = mutableListOf<SensorReading>()
        val job = launch {
            SensorSampler(accelerometer(), location).readings.collect { readings += it }
        }
        advanceTimeBy(millis)
        job.cancel()
        testScheduler.runCurrent()
        return readings
    }

    @Test
    fun gpsIntervalFollowsMotionWithOneRequestPerChange() = runTest {
        val location = FakeLocation()
        val readings = collectFor(50_000, location)

        assertEquals(listOf(5_000L, 1_000L, 5_000L), location.requests)
        assertEquals(0, location.active, "GPS must stop when collection stops")
        val mems = readings.count { it is SensorReading.Motion }
        assertTrue(mems in 475..525, "expected 10 Hz over 50 s, got $mems samples")
    }

    @Test
    fun memsContinuesWithoutLocation() = runTest {
        val readings = collectFor(5_000, FakeLocation(IllegalStateException("no permission")))

        assertEquals(1, readings.count { it is SensorReading.LocationUnavailable })
        assertTrue(readings.count { it is SensorReading.Motion } in 47..53)
    }
}
