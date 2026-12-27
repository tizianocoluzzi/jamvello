package com.jamvello.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_you
import jamvello.shared.generated.resources.common_back
import jamvello.shared.generated.resources.ic_chevron
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Layout for pages the mockup does not include: a chart header with a white sheet below. */
@Composable
fun ChartPage(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sheet: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(ChartColors.OpenWater).clipToBounds()) {
        ChartCanvas { Box(Modifier.size(412.dp, 1.dp)) { HeaderChart() } }
        Column(Modifier.fillMaxSize().padding(top = extraTopInset() + 44.dp)) {
            BackButton(onBack, Modifier.padding(start = 12.dp))
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 20.dp)) {
                Text(title, style = MaterialTheme.typography.displaySmall, color = ChartColors.Ink)
                Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = ChartColors.Ink)
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().clip(SheetShape).background(ChartColors.Paper),
                content = sheet,
            )
        }
    }
}

@Composable
private fun BoxScope.HeaderChart() = ChartImage(Res.drawable.chart_you, 412.dp, 540.dp, Modifier.offset(y = extraTopInset()))

@Composable
fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.common_back)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onBack)
            .semantics { contentDescription = description },
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_chevron),
            contentDescription = null,
            tint = ChartColors.Ink,
            modifier = Modifier.size(24.dp).rotate(180f),
        )
    }
}

@Composable
fun EmptyMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = ChartColors.Slate,
        modifier = modifier.padding(horizontal = 24.dp, vertical = 32.dp),
    )
}
