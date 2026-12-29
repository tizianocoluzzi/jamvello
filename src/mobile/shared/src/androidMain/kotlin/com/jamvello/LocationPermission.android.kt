package com.jamvello

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

private fun Context.hasPreciseLocation(): Boolean =
    checkSelfPermission(ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@Composable
actual fun rememberLocationPermission(): LocationPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isGranted by remember { mutableStateOf(context.hasPreciseLocation()) }
    var wasRefused by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        isGranted = context.hasPreciseLocation()
        wasRefused = !isGranted
    }

    // The permission can also change in the system settings.
    LifecycleResumeEffect(Unit) {
        isGranted = context.hasPreciseLocation()
        onPauseOrDispose {}
    }

    return LocationPermission(isGranted) {
        val canAskAgain = activity?.shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION) == true
        if (wasRefused && !canAskAgain) {
            activity?.openAppSettings()
        } else {
            launcher.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
        }
    }
}

/** Android stops showing the permission dialog after repeated refusals: only the settings can grant it. */
private fun Activity.openAppSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
)
