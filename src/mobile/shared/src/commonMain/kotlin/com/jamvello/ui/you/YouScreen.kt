package com.jamvello.ui.you

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jamvello.data.Load
import com.jamvello.data.PrivacyLevel
import com.jamvello.ui.components.ChartCanvas
import com.jamvello.ui.components.ChartImage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.SheetShape
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.ToggleRow
import com.jamvello.ui.components.extraTopInset
import com.jamvello.ui.components.place
import com.jamvello.ui.friends.summary
import com.jamvello.ui.playlist.summary
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_you
import jamvello.shared.generated.resources.ic_chevron
import jamvello.shared.generated.resources.you_marea
import jamvello.shared.generated.resources.you_notte
import jamvello.shared.generated.resources.you_salt
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
fun YouScreen(
    state: YouUiState,
    onOpenPlaylists: () -> Unit,
    onOpenFriends: () -> Unit,
    onOpenSettings: () -> Unit,
    onSharingChange: (Boolean) -> Unit,
    onHideNearHomeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().background(ChartColors.OpenWater)) {
        val viewportHeight = maxHeight
        val chartHeight = (490.dp + extraTopInset()) * (maxWidth / 412.dp)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ChartCanvas {
                Box(Modifier.size(412.dp, 490.dp + extraTopInset())) {
                    ChartImage(Res.drawable.chart_you, 412.dp, 540.dp, Modifier.offset(y = extraTopInset()))
                    Box(Modifier.offset(y = extraTopInset())) {
                        if (state.hasLocationFeatures) {
                            Place("Sapienza", "Salt", Res.drawable.you_salt, 215.5, 145.29, 99.95, 86.04, 268.0, 244.0)
                            Place("Villa Mercede", "Marea bassa", Res.drawable.you_marea, 236.54, 294.29, 127.98, 115.5, 296.0, 418.0)
                            Place("Termini", "Notte piena", Res.drawable.you_notte, 62.0, 241.06, 90.06, 103.81, 106.0, 350.0)
                        }
                        Header(state, onOpenSettings)
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewportHeight - chartHeight)
                    .clip(SheetShape)
                    .background(ChartColors.Paper)
                    .padding(top = 16.dp, bottom = 13.dp),
            ) {
                LinkRow(
                    title = "Playlists",
                    subtitle = state.playlists.summary { it.summary },
                    onClick = onOpenPlaylists,
                )
                LinkRow(
                    title = "Friends",
                    subtitle = state.friends.summary { it.summary(state.hasLocationFeatures) },
                    onClick = onOpenFriends,
                )
                ToggleRow(
                    title = "Share what I'm playing",
                    subtitle = when (state.privacy.currentLevel) {
                        PrivacyLevel.EVERYONE -> "Neighbours and friends can see it"
                        PrivacyLevel.FRIENDS -> "Only friends can see it"
                        PrivacyLevel.PRIVATE -> "No one can see it"
                    },
                    isOn = state.privacy.isSharing,
                    onToggle = onSharingChange,
                    modifier = Modifier.heightIn(min = 78.dp).padding(horizontal = 24.dp),
                )
                if (state.hasLocationFeatures) ToggleRow(
                    title = "Hide me near home",
                    subtitle = if (state.privacy.hidesNearHome) {
                        "No one sees you within 200 m"
                    } else {
                        "People can see you near home"
                    },
                    isOn = state.privacy.hidesNearHome,
                    onToggle = onHideNearHomeChange,
                    modifier = Modifier.heightIn(min = 78.dp).padding(horizontal = 24.dp),
                )
            }
        }
    }
}

private fun <T> Load<T>.summary(describe: (T) -> String) = when (this) {
    Load.Loading -> "Loading…"
    is Load.Failed -> "Couldn't load"
    is Load.Ready -> describe(value)
}

@Composable
private fun Header(state: YouUiState, onOpenSettings: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.offset(y = 52.dp).width(412.dp).padding(horizontal = 24.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(state.userName, style = MaterialTheme.typography.displaySmall, color = ChartColors.Ink)
            if (state.hasLocationFeatures) {
                Text(
                    text = "3 places shaped your island this month",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ChartColors.Ink,
                    modifier = Modifier.offset(y = 1.dp),
                )
            }
        }
        PillButton("Settings", onOpenSettings, Modifier.offset(y = 2.dp), PillKind.PAPER)
    }
}

@Composable
private fun Place(
    name: String,
    song: String,
    island: DrawableResource,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    labelCenterX: Double,
    labelY: Double,
) {
    Image(
        painter = painterResource(island),
        contentDescription = "Most played at $name: $song",
        contentScale = ContentScale.FillBounds,
        modifier = Modifier.place(x, y, width, height),
    )
    Text(
        text = name,
        style = MaterialTheme.typography.titleLarge,
        color = ChartColors.Ink,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.offset((labelCenterX - 80).dp, labelY.dp).width(160.dp),
    )
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 78.dp)
            .padding(horizontal = 24.dp),
    ) {
        TitleAndSubtitle(title, subtitle, Modifier.weight(1f))
        Image(painterResource(Res.drawable.ic_chevron), null, Modifier.size(24.dp))
    }
}
