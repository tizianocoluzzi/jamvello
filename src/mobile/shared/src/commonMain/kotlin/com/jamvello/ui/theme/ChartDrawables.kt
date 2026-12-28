package com.jamvello.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_explore
import jamvello.shared.generated.resources.chart_explore_dark
import jamvello.shared.generated.resources.chart_listening
import jamvello.shared.generated.resources.chart_listening_dark
import jamvello.shared.generated.resources.chart_nearby
import jamvello.shared.generated.resources.chart_nearby_dark
import jamvello.shared.generated.resources.chart_you
import jamvello.shared.generated.resources.chart_you_dark
import jamvello.shared.generated.resources.ic_heart_filled
import jamvello.shared.generated.resources.ic_heart_filled_dark
import jamvello.shared.generated.resources.listener_sara
import jamvello.shared.generated.resources.listener_sara_dark
import jamvello.shared.generated.resources.listener_teo
import jamvello.shared.generated.resources.listener_teo_dark
import jamvello.shared.generated.resources.you_marker
import jamvello.shared.generated.resources.you_marker_dark
import org.jetbrains.compose.resources.DrawableResource

/**
 * Drawings with several colours, which cannot be tinted, in the current theme's version. The `-dark` resource
 * qualifier would follow the system setting instead of the theme chosen in the app.
 */
object ChartDrawables {
    val ChartExplore: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.chart_explore, Res.drawable.chart_explore_dark)
    val ChartListening: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.chart_listening, Res.drawable.chart_listening_dark)
    val ChartNearby: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.chart_nearby, Res.drawable.chart_nearby_dark)
    val ChartYou: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.chart_you, Res.drawable.chart_you_dark)
    val HeartFilled: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.ic_heart_filled, Res.drawable.ic_heart_filled_dark)
    val ListenerSara: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.listener_sara, Res.drawable.listener_sara_dark)
    val ListenerTeo: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.listener_teo, Res.drawable.listener_teo_dark)
    val YouMarker: DrawableResource
        @Composable @ReadOnlyComposable get() = themed(Res.drawable.you_marker, Res.drawable.you_marker_dark)
}

@Composable
@ReadOnlyComposable
private fun themed(light: DrawableResource, dark: DrawableResource): DrawableResource =
    if (LocalChartPalette.current.isDark) dark else light
