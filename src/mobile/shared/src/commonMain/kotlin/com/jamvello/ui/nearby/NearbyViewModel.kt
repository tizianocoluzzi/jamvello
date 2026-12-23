package com.jamvello.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.MusicRepository
import com.jamvello.data.Neighbour
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class NearbyUiState(
    val districtName: String,
    val neighbours: List<Neighbour> = emptyList(),
    /** The neighbour in the sheet: whoever started a song most recently, until the user picks another. */
    val selected: Neighbour? = null,
    val visibility: PrivacyLevel = PrivacyLevel.EVERYONE,
    val songsToSuggest: List<Song> = emptyList(),
)

class NearbyViewModel(
    private val music: MusicRepository,
    private val player: PlayerRepository,
    private val privacy: PrivacyRepository,
) : ViewModel() {
    private val selectedId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<NearbyUiState> =
        combine(music.neighbours, selectedId, privacy.settings) { neighbours, id, settings ->
            NearbyUiState(
                districtName = music.districtName,
                neighbours = neighbours,
                selected = neighbours.find { it.id == id } ?: neighbours.minByOrNull { it.startedMinutesAgo },
                visibility = settings.currentLevel,
                songsToSuggest = music.songs,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NearbyUiState(music.districtName))

    fun select(neighbour: Neighbour) {
        selectedId.value = neighbour.id
    }

    fun listenAlong(neighbour: Neighbour) = player.play(listOf(neighbour.song))

    fun toggleVisibility() = privacy.setSharing(!privacy.settings.value.isSharing)
}
