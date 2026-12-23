package com.jamvello

import android.app.Application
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
        // The design is light only, so the system bars always need dark icons.
        val lightBars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(lightBars, lightBars)
        super.onCreate(savedInstanceState)

        val container = (application as JamvelloApplication).container
        setContent { App(container) }
    }
}
