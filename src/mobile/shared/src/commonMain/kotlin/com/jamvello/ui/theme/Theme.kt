package com.jamvello.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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

/** The "Sounding chart" palette from the mockup. */
object ChartColors {
    val OpenWater = Color(0xFFEEF6F8)
    val Swell = Color(0xFFD3E8EF)
    val Shoal = Color(0xFFA3CFE0)
    val Foreshore = Color(0xFFA8CFAE)
    val Land = Color(0xFFF6DE93)
    val Ink = Color(0xFF15263F)
    val Slate = Color(0xFF4A5D75)
    val Signal = Color(0xFFBF1363)
    val Paper = Color(0xFFFFFFFF)
}

private val colorScheme = lightColorScheme(
    primary = ChartColors.Signal,
    onPrimary = ChartColors.Paper,
    secondaryContainer = ChartColors.Swell,
    onSecondaryContainer = ChartColors.Ink,
    background = ChartColors.OpenWater,
    onBackground = ChartColors.Ink,
    surface = ChartColors.Paper,
    onSurface = ChartColors.Ink,
    onSurfaceVariant = ChartColors.Slate,
    surfaceContainerLow = ChartColors.Paper,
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

@Composable
fun JamvelloTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colorScheme, typography = chartTypography(), content = content)
}
