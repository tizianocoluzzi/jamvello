package com.jamvello.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.alegreya_sans_bold
import jamvello.shared.generated.resources.alegreya_sans_extra_bold
import jamvello.shared.generated.resources.alegreya_sans_medium
import jamvello.shared.generated.resources.alegreya_sans_medium_italic
import org.jetbrains.compose.resources.Font

private val LightScheme = lightColorScheme(
    primary = LightPalette.signal,
    onPrimary = LightPalette.onSignal,
    secondaryContainer = LightPalette.swell,
    onSecondaryContainer = LightPalette.ink,
    background = LightPalette.openWater,
    onBackground = LightPalette.ink,
    surface = LightPalette.paper,
    onSurface = LightPalette.ink,
    onSurfaceVariant = LightPalette.slate,
    surfaceContainerLow = LightPalette.paper,
)

/** Also sets the inverse colours, used by the snackbar, because Material's dark defaults are lilac-grey. */
private val DarkScheme = darkColorScheme(
    primary = DarkPalette.signal,
    onPrimary = DarkPalette.onSignal,
    secondaryContainer = DarkPalette.swell,
    onSecondaryContainer = DarkPalette.ink,
    background = DarkPalette.openWater,
    onBackground = DarkPalette.ink,
    surface = DarkPalette.paper,
    onSurface = DarkPalette.ink,
    onSurfaceVariant = DarkPalette.slate,
    surfaceContainerLow = DarkPalette.paper,
    inverseSurface = DarkPalette.ink,
    inverseOnSurface = DarkPalette.openWater,
)

/** Mockup styles: displaySmall Place, headlineSmall Title, titleLarge Name, titleMedium Text strong, bodyLarge Text, labelMedium Tab. */
@Composable
private fun chartTypography(): Typography {
    val family = FontFamily(
        Font(Res.font.alegreya_sans_medium, FontWeight.Medium),
        Font(Res.font.alegreya_sans_medium_italic, FontWeight.Medium, FontStyle.Italic),
        Font(Res.font.alegreya_sans_bold, FontWeight.Bold),
        Font(Res.font.alegreya_sans_extra_bold, FontWeight.ExtraBold),
    )
    fun style(size: Int, lineHeight: Int, weight: FontWeight) = TextStyle(
        fontFamily = family,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        fontWeight = weight,
        letterSpacing = 0.sp,
        // Figma keeps the full line height on the first and last line.
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    return Typography(
        displaySmall = style(36, 38, FontWeight.ExtraBold),
        headlineSmall = style(26, 30, FontWeight.ExtraBold),
        titleLarge = style(20, 24, FontWeight.Bold),
        titleMedium = style(17, 22, FontWeight.Bold),
        bodyLarge = style(17, 22, FontWeight.Medium),
        labelMedium = style(14, 18, FontWeight.Bold),
    )
}

/** Italic is only for distance and direction. */
val Typography.distance: TextStyle get() = bodyLarge.copy(fontStyle = FontStyle.Italic)

val Typography.street: TextStyle get() = distance.copy(fontSize = 13.sp, lineHeight = 16.sp)

/** Follows the system setting, like the drawables in `drawable-dark`. */
@Composable
fun JamvelloTheme(content: @Composable () -> Unit) {
    val isDark = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (isDark) DarkScheme else LightScheme, typography = chartTypography()) {
        CompositionLocalProvider(
            LocalChartPalette provides if (isDark) DarkPalette else LightPalette,
            // The default is black, which would make the touch ripple invisible on dark water.
            LocalContentColor provides if (isDark) DarkPalette.ink else LocalContentColor.current,
            content = content,
        )
    }
}
