package com.jamvello.ui.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.Load
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.Playlist
import com.jamvello.data.Refreshable
import com.jamvello.data.Song
import com.jamvello.data.valueOrNull
import com.jamvello.ui.Messages
import com.jamvello.ui.launchReporting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlaylistsViewModel(private val music: MusicRepository, private val messages: Messages) : ViewModel() {
    val playlists: StateFlow<Load<List<Playlist>>> = music.playlists

    fun refresh() {
        viewModelScope.launch { music.refreshPlaylists() }
    }

    fun create(name: String) {
        launchReporting(messages) { music.createPlaylist(name) }
    }
}

class PlaylistViewModel(
    private val playlistId: String,
    private val music: MusicRepository,
    private val player: PlayerRepository,
    private val messages: Messages,
) : ViewModel() {
    private val loader = Refreshable { music.playlist(playlistId) }
    val playlist: StateFlow<Load<Playlist>> = loader.state

    /** Null until the user asks to add a song. */
    private val _songsToAdd = MutableStateFlow<List<Song>?>(null)
    val songsToAdd = _songsToAdd.asStateFlow()

    fun refresh() {
        viewModelScope.launch { loader.refresh() }
    }

    fun play(songIndex: Int) {
        playlist.value.valueOrNull?.let { player.play(it.songs, songIndex) }
    }

    fun startAdding() {
        launchReporting(messages) { _songsToAdd.value = music.searchSongs("") }
    }

    fun stopAdding() {
        _songsToAdd.value = null
    }

    fun add(song: Song) {
        stopAdding()
        launchReporting(messages) {
            music.addSong(playlistId, song)
            loader.refresh()
        }
    }

    fun remove(index: Int) {
        val shown = playlist.value.valueOrNull ?: return
        launchReporting(messages) {
            music.removeSong(shown, index)
            loader.refresh()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        launchReporting(messages) {
            music.deletePlaylist(playlistId)
            onDeleted()
        }
    }
}
