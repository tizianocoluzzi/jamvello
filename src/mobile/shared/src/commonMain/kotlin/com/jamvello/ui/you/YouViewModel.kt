package com.jamvello.ui.you

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.MusicRepository
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.PrivacySettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class YouUiState(
    val userName: String,
    val playlistCount: Int = 0,
    val sharedPlaylistCount: Int = 0,
    val friendCount: Int = 0,
    val friendsInEarshot: Int = 0,
    val privacy: PrivacySettings = PrivacySettings(),
)

class YouViewModel(music: MusicRepository, private val privacy: PrivacyRepository) : ViewModel() {
    val uiState: StateFlow<YouUiState> =
        combine(music.playlists, music.friends, privacy.settings) { playlists, friends, settings ->
            YouUiState(
                userName = music.userName,
                playlistCount = playlists.size,
                sharedPlaylistCount = playlists.count { it.isSharedWithFriends },
                friendCount = friends.size,
                friendsInEarshot = friends.count { it.distanceMeters != null },
                privacy = settings,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouUiState(music.userName))

    fun setSharing(isSharing: Boolean) = privacy.setSharing(isSharing)
    fun setHidesNearHome(hides: Boolean) = privacy.setHidesNearHome(hides)
}
