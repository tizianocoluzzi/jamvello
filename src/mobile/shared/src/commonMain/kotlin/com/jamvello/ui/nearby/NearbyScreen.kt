package com.jamvello.ui.nearby

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jamvello.data.Neighbour
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.Song
import com.jamvello.ui.components.ChartCanvas
import com.jamvello.ui.components.ChartImage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.SheetShape
import com.jamvello.ui.components.SongPickerSheet
import com.jamvello.ui.components.count
import com.jamvello.ui.components.extraTopInset
import com.jamvello.ui.components.place
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.distance
import com.jamvello.ui.theme.street
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_nearby
import jamvello.shared.generated.resources.nearby_amina
import jamvello.shared.generated.resources.nearby_davide
import jamvello.shared.generated.resources.nearby_giulia
import jamvello.shared.generated.resources.nearby_luca
import jamvello.shared.generated.resources.nearby_sara
import jamvello.shared.generated.resources.nearby_teo
import jamvello.shared.generated.resources.streets
import jamvello.shared.generated.resources.you_marker
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Where each sample neighbour sits on the mockup's chart, whose coastline is drawn around them. */
private class IslandPlace(
    val drawable: DrawableResource,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val labelCenterX: Double,
    val labelY: Double,
)

private val islandPlaces = mapOf(
    "giulia" to IslandPlace(Res.drawable.nearby_giulia, 221.41, 266.60, 131.84, 111.54, 285.0, 387.0),
    "davide" to IslandPlace(Res.drawable.nearby_davide, 58.73, 207.36, 88.32, 82.16, 105.0, 299.0),
    "sara" to IslandPlace(Res.drawable.nearby_sara, 294.58, 460.71, 83.18, 94.49, 335.0, 556.0),
    "teo" to IslandPlace(Res.drawable.nearby_teo, 224.95, 543.81, 79.64, 74.80, 262.0, 627.0),
    "amina" to IslandPlace(Res.drawable.nearby_amina, 30.53, 379.63, 81.82, 96.35, 72.0, 481.0),
    "luca" to IslandPlace(Res.drawable.nearby_luca, 60.17, 547.58, 80.67, 83.17, 100.0, 635.0),
)

@Composable
fun NearbyScreen(
    state: NearbyUiState,
    showLocationNotice: Boolean,
    onAllowLocation: () -> Unit,
    onSelect: (Neighbour) -> Unit,
    onListenAlong: (Neighbour) -> Unit,
    onToggleVisibility: () -> Unit,
    onSuggested: (Neighbour, Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isSuggesting by rememberSaveable { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    val sheetHeight = with(LocalDensity.current) { sheetHeightPx.toDp() }

    Box(modifier.fillMaxSize().background(ChartColors.OpenWater)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ChartCanvas {
                // The chart has open water at the top, so a taller status bar only moves the header.
                Box(Modifier.size(412.dp, 679.dp)) {
                    ChartImage(Res.drawable.chart_nearby, 412.dp, 915.dp)
                    if (state.canFindNeighbours) Streets()
                    state.neighbours.forEach { neighbour ->
                        Island(
                            neighbour = neighbour,
                            onClick = {
                                if (neighbour == state.selected) onListenAlong(neighbour) else onSelect(neighbour)
                            },
                        )
                    }
                    YouMarker()
                }
            }
            Spacer(Modifier.height(sheetHeight))
        }
        Column {
            Header(state, onToggleVisibility)
            if (showLocationNotice) LocationNotice(onAllowLocation)
        }
        state.selected?.let { neighbour ->
            SelectedNeighbour(
                neighbour = neighbour,
                onListenAlong = { onListenAlong(neighbour) },
                onSuggest = { isSuggesting = true },
                modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { sheetHeightPx = it.height },
            )
        }
    }

    if (isSuggesting && state.selected != null) {
        SongPickerSheet(
            title = "Suggest a song to ${state.selected.name}",
            songs = state.songsToSuggest,
            onPick = {
                isSuggesting = false
                onSuggested(state.selected, it)
            },
            onDismiss = { isSuggesting = false },
        )
    }
}

@Composable
private fun Header(state: NearbyUiState, onToggleVisibility: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = extraTopInset() + 56.dp, end = 24.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(state.districtName, style = MaterialTheme.typography.displaySmall, color = ChartColors.Ink)
            Text(
                text = if (state.canFindNeighbours) {
                    "${count(state.neighbours.size, "person", "people")} in earshot"
                } else {
                    "This server can't find people around you yet"
                },
                style = MaterialTheme.typography.bodyLarge,
                color = ChartColors.Ink,
                modifier = Modifier.offset(y = 1.dp),
            )
        }
        PillButton(
            text = when (state.visibility) {
                PrivacyLevel.EVERYONE -> "Visible"
                PrivacyLevel.FRIENDS -> "Friends only"
                PrivacyLevel.PRIVATE -> "Hidden"
            },
            onClick = onToggleVisibility,
            kind = PillKind.PAPER,
            modifier = Modifier.offset(y = 2.dp),
        )
    }
}

@Composable
private fun LocationNotice(onAllow: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(ChartColors.Paper)
            .padding(20.dp),
    ) {
        Text(
            text = "Jamvello uses your precise location to find who is playing music near you.",
            style = MaterialTheme.typography.bodyLarge,
            color = ChartColors.Ink,
        )
        PillButton("Allow location", onAllow, Modifier.fillMaxWidth())
    }
}

@Composable
private fun BoxScope.Streets() {
    ChartImage(Res.drawable.streets, 447.dp, 777.dp, Modifier.offset((-13.5).dp, (-13.5).dp).alpha(0.85f))
    StreetName("Via dei Volsci", centerX = 189.0, centerY = 256.8, degrees = 88f)
    StreetName("Via degli Equi", centerX = 327.5, centerY = 171.7, degrees = 3f)
    StreetName("Via dei Sabelli", centerX = 329.0, centerY = 660.0, degrees = 0f)
}

@Composable
private fun StreetName(name: String, centerX: Double, centerY: Double, degrees: Float) {
    Text(
        text = name,
        style = MaterialTheme.typography.street,
        color = ChartColors.Slate,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.offset((centerX - 60).dp, (centerY - 8).dp).width(120.dp).rotate(degrees),
    )
}

@Composable
private fun Island(neighbour: Neighbour, onClick: () -> Unit) {
    val place = islandPlaces[neighbour.id] ?: return
    Image(
        painter = painterResource(place.drawable),
        contentDescription = "${neighbour.name}, playing ${neighbour.song.title}",
        contentScale = ContentScale.FillBounds,
        modifier = Modifier
            .place(place.x, place.y, place.width, place.height)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick),
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.offset((place.labelCenterX - 60).dp, place.labelY.dp).width(120.dp),
    ) {
        Text(neighbour.name, style = MaterialTheme.typography.titleLarge, color = ChartColors.Ink)
        Text(
            text = "${neighbour.distanceMeters} m",
            style = MaterialTheme.typography.distance,
            color = ChartColors.Ink,
            modifier = Modifier.offset(y = (-3).dp),
        )
    }
}

@Composable
private fun YouMarker() {
    Image(painterResource(Res.drawable.you_marker), null, Modifier.place(162.0, 442.0, 56.0, 56.0))
    Text(
        text = "You",
        style = MaterialTheme.typography.titleMedium,
        color = ChartColors.Signal,
        textAlign = TextAlign.Center,
        modifier = Modifier.offset(160.dp, 496.dp).width(60.dp),
    )
}

@Composable
private fun SelectedNeighbour(
    neighbour: Neighbour,
    onListenAlong: () -> Unit,
    onSuggest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(SheetShape)
            .background(ChartColors.Paper)
            .padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 18.dp),
    ) {
        Column {
            Text(neighbour.song.title, style = MaterialTheme.typography.headlineSmall, color = ChartColors.Ink)
            Text(
                text = "${neighbour.song.artist}, playing for ${neighbour.name}",
                style = MaterialTheme.typography.bodyLarge,
                color = ChartColors.Slate,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Listen along", onListenAlong, Modifier.weight(1f))
            PillButton("Suggest a song", onSuggest, Modifier.weight(1f), PillKind.SECONDARY)
        }
    }
}
