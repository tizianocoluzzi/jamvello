package com.jamvello.ui.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.Friend
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.Song
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class FriendsUiState(val inEarshot: List<Friend>, val others: List<Friend>) {
    val total: Int get() = inEarshot.size + others.size
}

class FriendProfileViewModel(
    friendId: String,
    music: MusicRepository,
    private val player: PlayerRepository,
) : ViewModel() {
    /** Null while loading. */
    val friend: StateFlow<Friend?> = music.friends
        .map { friends -> friends.find { it.id == friendId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun listenAlong(song: Song) = player.play(listOf(song))
}

class FriendsViewModel(music: MusicRepository) : ViewModel() {
    /** Null while loading. Friends in earshot come first, nearest at the top. */
    val uiState: StateFlow<FriendsUiState?> = music.friends
        .map { friends ->
            val (near, far) = friends.partition { it.distanceMeters != null }
            FriendsUiState(near.sortedBy { it.distanceMeters }, far)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
