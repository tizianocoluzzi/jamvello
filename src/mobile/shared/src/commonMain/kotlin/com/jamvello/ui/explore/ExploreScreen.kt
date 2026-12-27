package com.jamvello.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamvello.data.District
import com.jamvello.data.Song
import com.jamvello.ui.components.ChartCanvas
import com.jamvello.ui.components.ChartImage
import com.jamvello.ui.components.EmptyMessage
import com.jamvello.ui.components.LoadContent
import com.jamvello.ui.components.SongIsland
import com.jamvello.ui.components.SongRow
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.extraTopInset
import com.jamvello.ui.components.place
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.distance
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.chart_explore
import jamvello.shared.generated.resources.explore_district_description
import jamvello.shared.generated.resources.explore_empty
import jamvello.shared.generated.resources.explore_nothing_found
import jamvello.shared.generated.resources.explore_search_hint_albums
import jamvello.shared.generated.resources.explore_search_hint_places
import jamvello.shared.generated.resources.explore_title
import jamvello.shared.generated.resources.explore_top_song_description
import jamvello.shared.generated.resources.ic_search
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The header stays in place, so the scrolling chart starts this far down the mockup. */
private val HEADER_BOTTOM = 160.dp

/** One row per distance band. Text and island swap sides on every other row. */
private class DistrictPlace(
    val textX: Double,
    val textY: Double,
    val textWidth: Double,
    val islandX: Double,
    val islandY: Double,
    val islandWidth: Double,
    val islandHeight: Double,
)

private val districtPlaces = listOf(
    DistrictPlace(24.0, 190.0, 216.0, 263.86, 198.67, 132.80, 111.13),
    DistrictPlace(160.0, 362.0, 228.0, 28.73, 369.61, 109.87, 117.69),
    DistrictPlace(24.0, 522.0, 216.0, 277.14, 520.07, 103.55, 123.30),
    DistrictPlace(160.0, 682.0, 228.0, 18.27, 686.89, 120.93, 105.13),
)

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    onSearch: (String) -> Unit,
    onPlay: (Song) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(ChartColors.OpenWater)) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(ChartColors.Land)
                .padding(start = 24.dp, top = extraTopInset() + 52.dp, end = 24.dp, bottom = 10.dp),
        ) {
            Text(
                text = stringResource(Res.string.explore_title),
                style = MaterialTheme.typography.displaySmall,
                color = ChartColors.Ink,
            )
            SearchField(
                placeholder = stringResource(
                    if (state.hasLocationFeatures) {
                        Res.string.explore_search_hint_places
                    } else {
                        Res.string.explore_search_hint_albums
                    },
                ),
                onSearch = onSearch,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        if (state.query.isBlank() && state.districts.isNotEmpty()) {
            DistrictChart(state.districts)
        } else {
            LoadContent(state.songs, onRetry) { SearchResults(state, it, onPlay) }
        }
    }
}

@Composable
private fun SearchField(placeholder: String, onSearch: (String) -> Unit, modifier: Modifier = Modifier) {
    val field = rememberTextFieldState()
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { onSearch(it) } }
    BasicTextField(
        state = field,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = ChartColors.Ink),
        cursorBrush = SolidColor(ChartColors.Signal),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        decorator = { innerField ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(ChartColors.Paper, RoundedCornerShape(24.dp))
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 18.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_search), null, Modifier.size(22.dp), tint = ChartColors.Ink)
                Box(Modifier.weight(1f)) {
                    if (field.text.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = ChartColors.Slate)
                    }
                    innerField()
                }
            }
        },
    )
}

@Composable
private fun DistrictChart(districts: List<District>) {
    Column(Modifier.fillMaxSize().clipToBounds().verticalScroll(rememberScrollState())) {
        ChartCanvas {
            Box(Modifier.size(412.dp, 831.dp - HEADER_BOTTOM)) {
                ChartImage(Res.drawable.chart_explore, 412.dp, 915.dp, Modifier.offset(y = -HEADER_BOTTOM))
                Box(Modifier.offset(y = -HEADER_BOTTOM)) {
                    districts.zip(districtPlaces).forEach { (district, place) -> DistrictRow(district, place) }
                }
            }
        }
    }
}

@Composable
private fun DistrictRow(district: District, place: DistrictPlace) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.offset(place.textX.dp, place.textY.dp).width(place.textWidth.dp),
    ) {
        Text(district.name, style = MaterialTheme.typography.headlineSmall, color = ChartColors.Ink)
        Text(district.whereabouts, style = MaterialTheme.typography.distance, color = ChartColors.Ink)
        Text(
            text = pluralStringResource(
                Res.plurals.explore_district_description,
                district.peoplePlaying,
                district.peoplePlaying,
                district.sound,
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = ChartColors.Ink,
        )
    }
    val description = stringResource(Res.string.explore_top_song_description, district.name, district.topSong.title)
    SongIsland(
        song = district.topSong,
        modifier = Modifier
            .place(place.islandX, place.islandY, place.islandWidth, place.islandHeight)
            .semantics { contentDescription = description },
    )
}

@Composable
private fun SearchResults(state: ExploreUiState, songs: List<Song>, onPlay: (Song) -> Unit) {
    if (songs.isEmpty() && state.matchingDistricts.isEmpty()) {
        EmptyMessage(
            if (state.query.isBlank()) stringResource(Res.string.explore_empty)
            else stringResource(Res.string.explore_nothing_found, state.query.trim()),
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(songs, key = { it.id }) { SongRow(it, onClick = { onPlay(it) }) }
        items(state.matchingDistricts, key = { it.name }) {
            TitleAndSubtitle(
                title = it.name,
                subtitle = it.whereabouts,
                subtitleStyle = MaterialTheme.typography.distance,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }
}
