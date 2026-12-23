package com.jamvello

import androidx.compose.runtime.Composable

/** Sensors are not implemented on iOS, so there is nothing to ask for. */
@Composable
actual fun rememberLocationPermission(): LocationPermission = LocationPermission(isGranted = true, request = {})
