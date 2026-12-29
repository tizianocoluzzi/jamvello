package com.jamvello.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val DESIGN_WIDTH = 412.dp
private val DESIGN_STATUS_BAR = 40.dp

/** Lays out [content] in the mockup's coordinates, 412 dp wide, scaled to the available width. */
@Composable
fun ChartCanvas(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val scaled = Density(density.density * (maxWidth / DESIGN_WIDTH), density.fontScale)
        CompositionLocalProvider(LocalDensity provides scaled) {
            Box(Modifier.requiredWidth(DESIGN_WIDTH), content = content)
        }
    }
}

/** How much taller the device's status bar is than the mockup's. Charts and headers move down by this. */
@Composable
fun extraTopInset(): Dp =
    (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - DESIGN_STATUS_BAR).coerceAtLeast(0.dp)

/** Places an element at a position and size taken from the mockup. */
fun Modifier.place(x: Double, y: Double, width: Double, height: Double): Modifier =
    offset(x.dp, y.dp).size(width.dp, height.dp)

/** A chart drawing. It keeps its own size and may extend below its parent. [tint] is for drawings of one colour. */
@Composable
fun BoxScope.ChartImage(
    drawable: DrawableResource,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        colorFilter = tint?.let { ColorFilter.tint(it) },
        modifier = Modifier
            .matchParentSize()
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .then(modifier)
            .requiredSize(width, height),
    )
}
