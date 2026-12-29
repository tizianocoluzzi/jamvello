package com.jamvello

import androidx.compose.runtime.Composable

class LocationPermission(val isGranted: Boolean, val request: () -> Unit)

/** The current state of the precise location permission. */
@Composable
expect fun rememberLocationPermission(): LocationPermission
