package com.jamvello

import android.app.Application
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

/** Owns the container, so data survives when the activity is recreated. */
class JamvelloApplication : Application() {
    val container by lazy { createAppContainer(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // SystemBarStyle.auto would add a scrim behind three-button navigation, so choose the style here.
        // A theme change recreates the activity, which runs this again.
        val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val bars = if (nightMode == Configuration.UI_MODE_NIGHT_YES) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)

        val container = (application as JamvelloApplication).container
        setContent { App(container) }
    }
}
