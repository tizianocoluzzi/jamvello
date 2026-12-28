package com.jamvello.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The colours of one theme. Drawables with several colours repeat them, see [ChartDrawables]. */
@Immutable
internal class ChartPalette(
    val isDark: Boolean,
    val openWater: Color,
    val swell: Color,
    val shoal: Color,
    val foreshore: Color,
    val land: Color,
    val ink: Color,
    val slate: Color,
    val signal: Color,
    val onSignal: Color,
    val signalTextOnMap: Color,
    val paper: Color,
)

/** The "Sounding chart" palette from the mockup: a sea chart by day. */
internal val LightPalette = ChartPalette(
    isDark = false,
    openWater = Color(0xFFEEF6F8),
    swell = Color(0xFFD3E8EF),
    shoal = Color(0xFFA3CFE0),
    foreshore = Color(0xFFA8CFAE),
    land = Color(0xFFF6DE93),
    ink = Color(0xFF15263F),
    slate = Color(0xFF4A5D75),
    signal = Color(0xFFBF1363),
    onSignal = Color(0xFFFFFFFF),
    signalTextOnMap = Color(0xFFBF1363),
    paper = Color(0xFFFFFFFF),
)

/** The same chart as a dark ocean. */
internal val DarkPalette = ChartPalette(
    isDark = true,
    openWater = Color(0xFF071826),
    swell = Color(0xFF143A52),
    shoal = Color(0xFF1A4F6B),
    foreshore = Color(0xFF285F5B),
    land = Color(0xFF565843),
    ink = Color(0xFFE6F1F5),
    slate = Color(0xFFA9BFCD),
    signal = Color(0xFFFF3D94),
    onSignal = Color(0xFF071826),
    signalTextOnMap = Color(0xFFE6F1F5),
    paper = Color(0xFF0E2738),
)

internal val LocalChartPalette = staticCompositionLocalOf { LightPalette }

/** The current theme's colours by role. Read them before entering a draw lambda, which is not composable. */
object ChartColors {
    val OpenWater: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.openWater
    val Swell: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.swell
    val Shoal: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.shoal
    val Foreshore: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.foreshore
    val Land: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.land
    val Ink: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.ink
    val Slate: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.slate
    val Signal: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.signal

    /** Text, icons and switch knobs on [Signal]. */
    val OnSignal: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.onSignal

    /** Small [Signal] text on the map. In the dark theme it is [Ink], because Signal is hard to read there. */
    val SignalTextOnMap: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.signalTextOnMap
    val Paper: Color @Composable @ReadOnlyComposable get() = LocalChartPalette.current.paper
}
