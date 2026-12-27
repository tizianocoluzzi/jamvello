package com.jamvello.ui.listening

import androidx.lifecycle.ViewModel
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PlayerState
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.PrivacySettings
import com.jamvello.ui.Messages
import com.jamvello.ui.launchReporting
import kotlinx.coroutines.flow.StateFlow

class ListeningViewModel(
    private val music: MusicRepository,
    private val player: PlayerRepository,
    private val privacy: PrivacyRepository,
    private val messages: Messages,
) : ViewModel() {
    val playerState: StateFlow<PlayerState> = player.state
    val savedSongIds: StateFlow<Set<String>> = music.savedSongIds
    val settings: StateFlow<PrivacySettings> = privacy.settings

    fun togglePlaying() = player.togglePlaying()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(positionSeconds: Int) = player.seekTo(positionSeconds)
    fun playFromQueue(index: Int) = player.playFromQueue(index)

    fun toggleSaved() {
        val song = player.state.value.current
        launchReporting(messages) { music.setSaved(song, song.id !in savedSongIds.value) }
    }

    fun setNeighboursCanAdd(allowed: Boolean) {
        launchReporting(messages) { privacy.setNeighboursCanAdd(allowed) }
    }
}
