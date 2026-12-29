package com.jamvello.sensors

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

const val MEMS_PERIOD_MILLIS = 100L
const val GPS_MOVING_INTERVAL_MILLIS = 1_000L
const val GPS_STILL_INTERVAL_MILLIS = 5_000L

fun gpsIntervalMillis(isMoving: Boolean): Long =
    if (isMoving) GPS_MOVING_INTERVAL_MILLIS else GPS_STILL_INTERVAL_MILLIS

sealed interface SensorReading {
    /** A filtered acceleration sample and the motion state it led to. */
    data class Motion(val acceleration: AccelerationSample, val isMoving: Boolean) : SensorReading

    data class Position(val location: LocationSample) : SensorReading

    /** GPS could not start, for example without the location permission. MEMS sampling continues. */
    data class LocationUnavailable(val cause: Throwable) : SensorReading
}

/** Samples MEMS at 10 Hz and GPS at 1 Hz while moving or 0.2 Hz while still. */
class SensorSampler(
    private val accelerometer: AccelerometerSource,
    private val location: LocationSource,
) {
    /** Sensors run only while this flow is collected. Each collection starts as still. */
    val readings: Flow<SensorReading> = channelFlow {
        val isMoving = MutableStateFlow(false)

        launch {
            val limiter = RateLimiter(MEMS_PERIOD_MILLIS * 1_000_000)
            val filter = LowPassFilter()
            val detector = MotionDetector()
            accelerometer.samples.collect { raw ->
                if (!limiter.accept(raw.timestampNanos)) return@collect
                val filtered = filter.filter(raw)
                isMoving.value = detector.update(filtered)
                send(SensorReading.Motion(filtered, isMoving.value))
            }
        }

        // collectLatest cancels the previous GPS request when the motion state changes.
        isMoving.collectLatest { moving ->
            location.updates(gpsIntervalMillis(moving))
                .catch { send(SensorReading.LocationUnavailable(it)) }
                .collect { send(SensorReading.Position(it)) }
        }
    }
}
