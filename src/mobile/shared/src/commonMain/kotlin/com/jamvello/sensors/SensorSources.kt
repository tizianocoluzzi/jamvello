package com.jamvello.sensors

import kotlinx.coroutines.flow.Flow

/** Acceleration in m/s², gravity included. */
data class AccelerationSample(val timestampNanos: Long, val x: Float, val y: Float, val z: Float)

data class LocationSample(
    val timestampNanos: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
)

/** The sensor is active only while [samples] is being collected. */
interface AccelerometerSource {
    val samples: Flow<AccelerationSample>
}

/** Location updates are active only while the returned flow is being collected. */
interface LocationSource {
    fun updates(intervalMillis: Long): Flow<LocationSample>
}
