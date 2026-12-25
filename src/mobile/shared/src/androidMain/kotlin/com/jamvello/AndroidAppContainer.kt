package com.jamvello

import android.content.Context
import com.jamvello.sensors.AndroidAccelerometerSource
import com.jamvello.sensors.AndroidLocationSource
import com.jamvello.sensors.SensorSampler

fun createAppContainer(context: Context): AppContainer {
    val appContext = context.applicationContext
    return AppContainer(SensorSampler(AndroidAccelerometerSource(appContext), AndroidLocationSource(appContext)))
}
