package com.jamvello.ui.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamvello.data.Friend
import com.jamvello.data.Load
import com.jamvello.data.Playlist
import com.jamvello.data.Song
import com.jamvello.data.valueOrNull
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.ConfirmDialog
import com.jamvello.ui.components.EmptyMessage
import com.jamvello.ui.components.LoadContent
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.SongIsland
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.playlist.PlaylistRow
import com.jamvello.ui.theme.ChartColors

@Composable
fun FriendProfileScreen(
    load: Load<Friend?>,
    hasLocationFeatures: Boolean,
    onRetry: () -> Unit,
    onListenAlong: (Song) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    val shown = load.valueOrNull
    val whereabouts = when {
        shown == null || !hasLocationFeatures -> ""
        shown.distanceMeters != null -> "In earshot, ${shown.distanceMeters} m away"
        else -> "Out of earshot"
    }
    ChartPage(shown?.name.orEmpty(), whereabouts, onBack) {
        LoadContent(load, onRetry) { friend ->
            if (friend == null) {
                EmptyMessage("This person is no longer in your friends.")
            } else {
                FriendContent(friend, onListenAlong, onOpenPlaylist, onRemove)
            }
        }
    }
}

@Composable
private fun FriendContent(
    friend: Friend,
    onListenAlong: (Song) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onRemove: () -> Unit,
) {
    var isConfirming by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 20.dp)) {
        if (friend.hidesMusic) {
            SectionMessage("${friend.name} keeps their music private.")
        } else {
            Music(friend, onListenAlong, onOpenPlaylist)
        }
        PillButton(
            text = "Remove friend",
            onClick = { isConfirming = true },
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            kind = PillKind.SECONDARY,
        )
    }
    if (isConfirming) {
        ConfirmDialog(
            text = "Remove ${friend.name} from your friends?",
            confirm = "Remove",
            onConfirm = {
                isConfirming = false
                onRemove()
            },
            onDismiss = { isConfirming = false },
        )
    }
}

@Composable
private fun Music(friend: Friend, onListenAlong: (Song) -> Unit, onOpenPlaylist: (Playlist) -> Unit) {
    SectionTitle("Playing now")
    if (friend.song != null) {
        NowPlaying(friend.song, onListenAlong)
    } else {
        SectionMessage("${friend.name} is not sharing any music right now.")
    }
    val playlists = friend.sharedPlaylists ?: return
    SectionTitle("Shared playlists", Modifier.padding(top = 20.dp))
    playlists.forEach { PlaylistRow(it, onClick = { onOpenPlaylist(it) }) }
    if (playlists.isEmpty()) SectionMessage("${friend.name} has not shared any playlists.")
}

@Composable
private fun NowPlaying(song: Song, onListenAlong: (Song) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SongIsland(song, Modifier.size(96.dp))
            TitleAndSubtitle(song.title, song.artist, Modifier.weight(1f))
        }
        PillButton("Listen along", { onListenAlong(song) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = ChartColors.Ink,
        modifier = modifier.padding(horizontal = 24.dp).semantics { heading() },
    )
}

@Composable
private fun SectionMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = ChartColors.Slate,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
