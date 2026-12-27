package com.jamvello.ui.playlist

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamvello.data.Load
import com.jamvello.data.Playlist
import com.jamvello.data.Song
import com.jamvello.data.valueOrNull
import com.jamvello.ui.components.ChartPage
import com.jamvello.ui.components.ConfirmDialog
import com.jamvello.ui.components.EmptyMessage
import com.jamvello.ui.components.Island
import com.jamvello.ui.components.LoadContent
import com.jamvello.ui.components.NameDialog
import com.jamvello.ui.components.PillButton
import com.jamvello.ui.components.PillKind
import com.jamvello.ui.components.SongPickerSheet
import com.jamvello.ui.components.SongRow
import com.jamvello.ui.components.TitleAndSubtitle
import com.jamvello.ui.components.asDuration
import com.jamvello.ui.components.count
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.ic_chevron
import jamvello.shared.generated.resources.listener_sara
import org.jetbrains.compose.resources.painterResource

private val Playlist.summary: String
    get() = count(songCount, "song", "songs") + if (isSharedWithFriends) ", shared with friends" else ""

val List<Playlist>.summary: String get() = "$size saved, ${count { it.isSharedWithFriends }} shared with friends"

@Composable
fun PlaylistsScreen(
    load: Load<List<Playlist>>,
    onRetry: () -> Unit,
    onOpen: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onBack: () -> Unit,
) {
    var isNaming by rememberSaveable { mutableStateOf(false) }
    ChartPage("Playlists", load.valueOrNull?.summary.orEmpty(), onBack) {
        LoadContent(load, onRetry) { playlists ->
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                item {
                    PillButton("New playlist", { isNaming = true }, Modifier.fillMaxWidth().padding(24.dp, 8.dp))
                }
                if (playlists.isEmpty()) item { EmptyMessage("You have no playlists yet.") }
                items(playlists, key = { it.id }) { PlaylistRow(it, onClick = { onOpen(it) }) }
            }
        }
    }
    if (isNaming) {
        NameDialog(
            label = "Playlist name",
            confirm = "Create",
            onConfirm = {
                isNaming = false
                onCreate(it)
            },
            onDismiss = { isNaming = false },
        )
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
            if (playlist.songCount > 0) {
                Island(playlist.songs.firstOrNull()?.id ?: playlist.id, Modifier.size(56.dp))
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
fun PlaylistScreen(
    load: Load<Playlist>,
    songsToAdd: List<Song>?,
    onRetry: () -> Unit,
    onPlay: (Int) -> Unit,
    onStartAdding: () -> Unit,
    onStopAdding: () -> Unit,
    onAdd: (Song) -> Unit,
    onRemove: (Int) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var isConfirming by rememberSaveable { mutableStateOf(false) }
    val shown = load.valueOrNull
    ChartPage(shown?.name.orEmpty(), shown?.summary.orEmpty(), onBack) {
        LoadContent(load, onRetry) { playlist ->
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
                item { PlaylistButtons(playlist, onPlayAll = { onPlay(0) }, onStartAdding) }
                if (playlist.songs.isEmpty()) item { EmptyMessage("This playlist has no songs yet.") }
                itemsIndexed(playlist.songs) { index, song ->
                    SongRow(song, onClick = { onPlay(index) }) {
                        Text(
                            text = song.durationSeconds.asDuration(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = ChartColors.Slate,
                        )
                        if (playlist.isMine) RemoveButton("Remove ${song.title}", onClick = { onRemove(index) })
                    }
                }
                if (playlist.isMine) {
                    item {
                        PillButton(
                            text = "Delete playlist",
                            onClick = { isConfirming = true },
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            kind = PillKind.SECONDARY,
                        )
                    }
                }
            }
        }
    }
    if (songsToAdd != null) SongPickerSheet("Add a song", songsToAdd, onPick = onAdd, onDismiss = onStopAdding)
    if (isConfirming) {
        ConfirmDialog(
            text = "Delete “${shown?.name.orEmpty()}”? This can't be undone.",
            confirm = "Delete",
            onConfirm = {
                isConfirming = false
                onDelete()
            },
            onDismiss = { isConfirming = false },
        )
    }
}

@Composable
private fun PlaylistButtons(playlist: Playlist, onPlayAll: () -> Unit, onAdd: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(24.dp, 8.dp),
    ) {
        if (playlist.songs.isNotEmpty()) PillButton("Play all", onPlayAll, Modifier.weight(1f))
        if (playlist.isMine) PillButton("Add a song", onAdd, Modifier.weight(1f), PillKind.SECONDARY)
    }
}

@Composable
private fun RemoveButton(description: String, onClick: () -> Unit) {
    Canvas(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(18.dp),
    ) {
        val stroke = 2.2.dp.toPx()
        drawLine(ChartColors.Slate, Offset.Zero, Offset(size.width, size.height), stroke, StrokeCap.Round)
        drawLine(ChartColors.Slate, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
    }
}
