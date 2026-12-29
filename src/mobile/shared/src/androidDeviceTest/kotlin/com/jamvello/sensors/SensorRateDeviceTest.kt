package com.jamvello.sensors

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/** Measures the rates the device really delivers, from the sensors' own timestamps. */
class SensorRateDeviceTest {

    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var activity: Activity

    @Before
    fun bringToForeground() {
        val intent = Intent(context, ForegroundActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent)
    }

    @After
    fun finishActivity() = activity.finish()

    private fun assertRate(name: String, timestamps: List<Long>, expectedHz: Double, tolerance: Double) {
        val hz = (timestamps.size - 1) * 1e9 / (timestamps.last() - timestamps.first())
        Log.i("SensorRate", "$name: $hz Hz over ${timestamps.size} samples")
        Log.i("SensorRate", "$name gaps (ms): ${timestamps.zipWithNext { a, b -> (b - a) / 1_000_000 }}")
        assertTrue(
            hz in expectedHz * (1 - tolerance)..expectedHz * (1 + tolerance),
            "$name: expected $expectedHz Hz, measured $hz Hz",
        )
    }

    @Test
    fun memsIsSampledAt10Hz() = runBlocking {
        val noLocation = object : LocationSource {
            override fun updates(intervalMillis: Long): Flow<LocationSample> = emptyFlow()
        }
        val times = withTimeout(20_000) {
            SensorSampler(AndroidAccelerometerSource(context), noLocation).readings
                .filterIsInstance<SensorReading.Motion>()
                .map { it.acceleration.timestampNanos }
                .take(101)
                .toList()
        }
        assertRate("MEMS", times, expectedHz = 10.0, tolerance = 0.10)
    }

    private fun gpsTimes(isMoving: Boolean, count: Int, timeoutMillis: Long) = runBlocking {
        withTimeout(timeoutMillis) {
            AndroidLocationSource(context).updates(gpsIntervalMillis(isMoving))
                .map { it.timestampNanos }
                .take(count + 1)
                .toList()
                .drop(1) // The first fix can be an old cached one.
        }
    }

    @Test
    fun gpsIsSampledAt1HzWhileMoving() =
        assertRate("GPS moving", gpsTimes(true, 31, 60_000), expectedHz = 1.0, tolerance = 0.20)

    @Test
    fun gpsIsSampledAtOneFifthHzWhileStill() =
        assertRate("GPS still", gpsTimes(false, 13, 100_000), expectedHz = 0.2, tolerance = 0.20)
}
