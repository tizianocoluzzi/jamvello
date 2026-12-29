package com.jamvello

import android.content.Context
import android.content.SharedPreferences
import com.jamvello.data.KeyValueStore
import com.jamvello.playback.Media3PlayerRepository
import com.jamvello.sensors.AndroidAccelerometerSource
import com.jamvello.sensors.AndroidLocationSource
import com.jamvello.sensors.SensorSampler

fun createAppContainer(context: Context, hasDeveloperOptions: Boolean): AppContainer {
    val appContext = context.applicationContext
    return AppContainer(
        sensorSampler = SensorSampler(AndroidAccelerometerSource(appContext), AndroidLocationSource(appContext)),
        store = PreferencesStore(appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)),
        createPlayer = { initialState, library, onError ->
            Media3PlayerRepository(appContext, library, initialState, onError)
        },
        hasDeveloperOptions = hasDeveloperOptions,
    )
}

private class PreferencesStore(private val preferences: SharedPreferences) : KeyValueStore {
    override fun get(key: String): String? = preferences.getString(key, null)
    override fun set(key: String, value: String?) = preferences.edit().putString(key, value).apply()
}
