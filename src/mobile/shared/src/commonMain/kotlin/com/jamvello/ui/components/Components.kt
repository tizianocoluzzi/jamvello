package com.jamvello.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.jamvello.data.Song
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.common_duration
import jamvello.shared.generated.resources.explore_glasshouse
import jamvello.shared.generated.resources.explore_marea
import jamvello.shared.generated.resources.explore_slow_tram
import jamvello.shared.generated.resources.explore_tetti
import jamvello.shared.generated.resources.nav_explore
import jamvello.shared.generated.resources.nav_listening
import jamvello.shared.generated.resources.nav_nearby
import jamvello.shared.generated.resources.nav_you
import jamvello.shared.generated.resources.tab_explore
import jamvello.shared.generated.resources.tab_listening
import jamvello.shared.generated.resources.tab_nearby
import jamvello.shared.generated.resources.tab_you
import jamvello.shared.generated.resources.you_notte
import jamvello.shared.generated.resources.you_salt
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

enum class PillKind { PRIMARY, SECONDARY, PAPER }

@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: PillKind = PillKind.PRIMARY) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                when (kind) {
                    PillKind.PRIMARY -> ChartColors.Signal
                    PillKind.SECONDARY -> ChartColors.Swell
                    PillKind.PAPER -> ChartColors.Paper
                },
            )
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 22.dp, vertical = 13.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = if (kind == PillKind.PRIMARY) ChartColors.OnSignal else ChartColors.Ink,
            textAlign = TextAlign.Center,
        )
    }
}

/** The toggle's drawing. The row around it handles the interaction. */
@Composable
private fun Toggle(isOn: Boolean) {
    val track by animateColorAsState(if (isOn) ChartColors.Signal else ChartColors.Slate)
    val knobX by animateDpAsState(if (isOn) 24.dp else 4.dp)
    val knob = if (isOn) ChartColors.OnSignal else ChartColors.Paper
    Box(Modifier.size(52.dp, 32.dp).background(track, RoundedCornerShape(16.dp))) {
        Box(Modifier.offset(knobX, 4.dp).size(24.dp).background(knob, CircleShape))
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    isOn: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleLarge,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onToggle),
    ) {
        TitleAndSubtitle(title, subtitle, Modifier.weight(1f), titleStyle)
        Toggle(isOn)
    }
}

@Composable
fun TitleAndSubtitle(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleLarge,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    Column(modifier) {
        Text(title, style = titleStyle, color = ChartColors.Ink)
        Text(
            text = subtitle,
            style = subtitleStyle,
            color = ChartColors.Slate,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(y = (-1).dp),
        )
    }
}

private val islands = listOf(
    Res.drawable.explore_marea,
    Res.drawable.explore_tetti,
    Res.drawable.explore_glasshouse,
    Res.drawable.explore_slow_tram,
    Res.drawable.you_notte,
    Res.drawable.you_salt,
)

/** The cover drawn for a sample song. Anything else always gets the same one of the six, chosen from its ID. */
private fun islandFor(id: String): DrawableResource = when (id) {
    "marea-bassa" -> Res.drawable.explore_marea
    "tetti" -> Res.drawable.explore_tetti
    "glasshouse" -> Res.drawable.explore_glasshouse
    "slow-tram" -> Res.drawable.explore_slow_tram
    "notte-piena" -> Res.drawable.you_notte
    "salt" -> Res.drawable.you_salt
    else -> islands[id.hashCode().mod(islands.size)]
}

@Composable
fun SongIsland(song: Song, modifier: Modifier = Modifier) = Island(song.id, modifier)

/** [id] is a song's or a playlist's. */
@Composable
fun Island(id: String, modifier: Modifier = Modifier) =
    Image(painterResource(islandFor(id)), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)

@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = song.artist,
    isCurrent: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        SongIsland(song, Modifier.size(56.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                color = if (isCurrent) ChartColors.Signal else ChartColors.Ink,
            )
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = ChartColors.Slate)
        }
        trailing()
    }
}

enum class MainTab(val label: StringResource, val icon: DrawableResource) {
    NEARBY(Res.string.tab_nearby, Res.drawable.nav_nearby),
    EXPLORE(Res.string.tab_explore, Res.drawable.nav_explore),
    LISTENING(Res.string.tab_listening, Res.drawable.nav_listening),
    YOU(Res.string.tab_you, Res.drawable.nav_you),
}

@Composable
fun MainNavigationBar(selected: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(ChartColors.Paper)
            .padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = bottomInset.coerceAtLeast(20.dp)),
    ) {
        MainTab.entries.forEach { tab ->
            val color = if (tab == selected) ChartColors.Signal else ChartColors.Slate
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp)
                    .selectable(tab == selected, role = Role.Tab, onClick = { onSelect(tab) }),
            ) {
                Icon(painterResource(tab.icon), contentDescription = null, tint = color, modifier = Modifier.size(26.dp))
                Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
    }
}

/** A number of seconds as minutes and seconds. */
@Composable
fun Int.asDuration(): String =
    stringResource(Res.string.common_duration, this / 60, (this % 60).toString().padStart(2, '0'))
