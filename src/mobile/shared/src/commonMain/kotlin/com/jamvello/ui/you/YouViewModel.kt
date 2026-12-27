package com.jamvello.ui.you

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.FriendList
import com.jamvello.data.Load
import com.jamvello.data.MusicRepository
import com.jamvello.data.Playlist
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.PrivacySettings
import com.jamvello.ui.Messages
import com.jamvello.ui.launchReporting
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class YouUiState(
    val userName: String,
    val playlists: Load<List<Playlist>> = Load.Loading,
    val friends: Load<FriendList> = Load.Loading,
    val privacy: PrivacySettings = PrivacySettings(),
    val hasLocationFeatures: Boolean = true,
)

class YouViewModel(
    private val music: MusicRepository,
    private val privacy: PrivacyRepository,
    private val messages: Messages,
) : ViewModel() {
    val uiState: StateFlow<YouUiState> =
        combine(music.playlists, music.friends, privacy.settings) { playlists, friends, settings ->
            YouUiState(
                userName = music.userName,
                playlists = playlists,
                friends = friends,
                privacy = settings,
                hasLocationFeatures = music.hasLocationFeatures,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouUiState(music.userName, hasLocationFeatures = music.hasLocationFeatures))

    fun refresh() {
        viewModelScope.launch { music.refreshPlaylists() }
        viewModelScope.launch { music.refreshFriends() }
    }

    fun setSharing(isSharing: Boolean) {
        launchReporting(messages) { privacy.setSharing(isSharing) }
    }

    fun setHidesNearHome(hides: Boolean) = privacy.setHidesNearHome(hides)
}
