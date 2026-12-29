package com.jamvello.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jamvello.data.QueuedSong
import com.jamvello.data.Song
import com.jamvello.ui.theme.ChartColors
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.listening_artist_added_by
import org.jetbrains.compose.resources.stringResource

@Composable
fun SongPickerSheet(title: String, songs: List<Song>, onPick: (Song) -> Unit, onDismiss: () -> Unit) =
    SongSheet(title, songs.map(::QueuedSong), currentIndex = null, onPick = { onPick(songs[it]) }, onDismiss)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongSheet(
    title: String,
    songs: List<QueuedSong>,
    currentIndex: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = SheetShape, containerColor = ChartColors.Paper) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = ChartColors.Ink,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        LazyColumn {
            itemsIndexed(songs) { index, queued ->
                SongRow(
                    song = queued.song,
                    subtitle = queued.addedBy?.let {
                        stringResource(Res.string.listening_artist_added_by, queued.song.artist, it)
                    } ?: queued.song.artist,
                    isCurrent = index == currentIndex,
                    onClick = { onPick(index) },
                )
            }
        }
    }
}
