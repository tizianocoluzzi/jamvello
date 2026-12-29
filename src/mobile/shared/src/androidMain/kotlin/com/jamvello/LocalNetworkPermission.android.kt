package com.jamvello

import android.Manifest.permission.ACCESS_LOCAL_NETWORK
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** The permission exists from Android 17. Earlier versions allow it to every app. */
@Composable
actual fun rememberLocalNetworkPermission(): ((Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        pending?.invoke(isGranted)
        pending = null
    }
    return { onResult ->
        val isGranted = Build.VERSION.SDK_INT < 37 ||
            context.checkSelfPermission(ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        if (isGranted) {
            onResult(true)
        } else {
            pending = onResult
            launcher.launch(ACCESS_LOCAL_NETWORK)
        }
    }
}
