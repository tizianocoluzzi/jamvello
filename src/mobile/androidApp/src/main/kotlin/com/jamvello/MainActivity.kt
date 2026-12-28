package com.jamvello

import android.app.Application
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.jamvello.data.ThemeMode
import kotlinx.coroutines.launch

/** Owns the container, so data survives when the activity is recreated. */
class JamvelloApplication : Application() {
    val container by lazy { createAppContainer(this, hasDeveloperOptions = BuildConfig.DEBUG) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // ComponentActivity.enableEdgeToEdge is not used: SystemBarStyle.auto adds a scrim behind three-button
        // navigation, and any other style is applied again after some configuration changes, even when it is outdated.
        WindowCompat.enableEdgeToEdge(window)
        val container = (application as JamvelloApplication).container
        applyTheme(container.theme.mode.value)
        super.onCreate(savedInstanceState)

        lifecycleScope.launch { container.theme.mode.collect { applyTheme(it) } }
        setContent { App(container) }
    }

    /** Colours what Compose does not draw. A system theme change recreates the activity, which runs this again. */
    private fun applyTheme(mode: ThemeMode) {
        val isDark = when (mode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> {
                val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                nightMode == Configuration.UI_MODE_NIGHT_YES
            }
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        window.setBackgroundDrawableResource(
            if (isDark) R.color.window_background_dark else R.color.window_background_light,
        )
    }
}
