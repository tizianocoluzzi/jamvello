package com.jamvello.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class AndroidAccelerometerSource(context: Context) : AccelerometerSource {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    override val samples: Flow<AccelerationSample> = callbackFlow {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val (x, y, z) = event.values
                trySend(AccelerationSample(event.timestamp, x, y, z))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val periodMicros = (MEMS_PERIOD_MILLIS * 1_000).toInt()
        if (sensor == null || !sensorManager.registerListener(listener, sensor, periodMicros)) {
            Log.w("Jamvello", "Accelerometer unavailable: motion is not detected")
        }
        awaitClose { sensorManager.unregisterListener(listener) }
    }
}
