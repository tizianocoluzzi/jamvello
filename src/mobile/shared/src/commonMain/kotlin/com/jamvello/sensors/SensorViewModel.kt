package com.jamvello.sensors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

data class SensorStatus(val isMoving: Boolean = false, val location: LocationSample? = null)

class SensorViewModel(sampler: SensorSampler?) : ViewModel() {
    private val hasLocationPermission = MutableStateFlow(false)

    /** The sensors run only while this is collected, and restart when the permission changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val status: StateFlow<SensorStatus> = hasLocationPermission
        .flatMapLatest { sampler?.readings ?: emptyFlow() }
        .scan(SensorStatus()) { status, reading ->
            when (reading) {
                is SensorReading.Motion -> status.copy(isMoving = reading.isMoving)
                is SensorReading.Position -> status.copy(location = reading.location)
                is SensorReading.LocationUnavailable -> status.copy(location = null)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), SensorStatus())

    fun onLocationPermission(isGranted: Boolean) {
        hasLocationPermission.value = isGranted
    }
}
