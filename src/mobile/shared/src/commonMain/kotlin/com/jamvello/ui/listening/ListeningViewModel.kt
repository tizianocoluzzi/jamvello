package com.jamvello.ui.listening

import androidx.lifecycle.ViewModel
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PlayerState
import kotlinx.coroutines.flow.StateFlow

class ListeningViewModel(private val player: PlayerRepository) : ViewModel() {
    val uiState: StateFlow<PlayerState> = player.state

    fun togglePlaying() = player.togglePlaying()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(positionSeconds: Int) = player.seekTo(positionSeconds)
    fun toggleSaved() = player.toggleSaved()
    fun setNeighboursCanAdd(allowed: Boolean) = player.setNeighboursCanAdd(allowed)
    fun playFromQueue(index: Int) = player.playFromQueue(index)
}
