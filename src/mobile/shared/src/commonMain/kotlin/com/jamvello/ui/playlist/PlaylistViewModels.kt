package com.jamvello.ui.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.Playlist
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class PlaylistsViewModel(music: MusicRepository) : ViewModel() {
    /** Null while loading. */
    val playlists: StateFlow<List<Playlist>?> =
        music.playlists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

class PlaylistViewModel(
    playlistId: String,
    music: MusicRepository,
    private val player: PlayerRepository,
) : ViewModel() {
    /** Null while loading. */
    val playlist: StateFlow<Playlist?> = combine(music.playlists, music.friends) { own, friends ->
        (own + friends.flatMap { it.sharedPlaylists }).find { it.id == playlistId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun play(songIndex: Int) {
        playlist.value?.let { player.play(it.songs, songIndex) }
    }
}
