package com.jamvello.ui.playlist

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jamvello.data.Playlist
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.EmptyMessage
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.SongIsland
import com.jamvello.ui.components.SongRow
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.asDuration
import com.jamvello.ui.components.count
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.ic_chevron
import jamvello.shared.generated.resources.listener_sara
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.graphics.ColorFilter

private val Playlist.summary: String
    get() = count(songs.size, "song", "songs") + if (isSharedWithFriends) ", shared with friends" else ""

@Composable
fun PlaylistsScreen(playlists: List<Playlist>?, onOpen: (Playlist) -> Unit, onBack: () -> Unit) {
    val subtitle = playlists?.let { all -> "${all.size} saved, ${all.count { it.isSharedWithFriends }} shared with friends" }
    ChartPage("Playlists", subtitle.orEmpty(), onBack) {
        if (playlists?.isEmpty() == true) EmptyMessage("You have no playlists yet.")
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
            items(playlists.orEmpty(), key = { it.id }) { PlaylistRow(it, onClick = { onOpen(it) }) }
        }
    }
}

@Composable
fun PlaylistRow(playlist: Playlist, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 11.dp),
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            val firstSong = playlist.songs.firstOrNull()
            if (firstSong != null) {
                SongIsland(firstSong, Modifier.size(56.dp))
            } else {
                Image(
                    painter = painterResource(Res.drawable.listener_sara),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(ChartColors.Swell),
                )
            }
        }
        TitleAndSubtitle(playlist.name, playlist.summary, Modifier.weight(1f))
        Image(painterResource(Res.drawable.ic_chevron), null, Modifier.size(24.dp))
    }
}

@Composable
fun PlaylistScreen(playlist: Playlist?, onPlay: (Int) -> Unit, onBack: () -> Unit) {
    ChartPage(playlist?.name.orEmpty(), playlist?.summary.orEmpty(), onBack) {
        if (playlist == null) return@ChartPage
        if (playlist.songs.isEmpty()) {
            EmptyMessage("This playlist has no songs yet.")
            return@ChartPage
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                PillButton("Play all", { onPlay(0) }, Modifier.fillMaxWidth().padding(24.dp, 20.dp, 24.dp, 8.dp))
            }
            itemsIndexed(playlist.songs) { index, song ->
                SongRow(song, onClick = { onPlay(index) }) {
                    Text(
                        text = song.durationSeconds.asDuration(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = ChartColors.Slate,
                    )
                }
            }
        }
    }
}
