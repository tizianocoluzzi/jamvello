package com.jamvello.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.MusicRepository
import com.jamvello.data.Neighbour
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.Song
import com.jamvello.ui.Messages
import com.jamvello.ui.launchReporting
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
    val canFindNeighbours: Boolean = true,
)

class NearbyViewModel(
    private val music: MusicRepository,
    private val player: PlayerRepository,
    private val privacy: PrivacyRepository,
    private val messages: Messages,
) : ViewModel() {
    private val selectedId = MutableStateFlow<String?>(null)
    private val songsToSuggest = MutableStateFlow(emptyList<Song>())
    private val initialState =
        NearbyUiState(music.districtName, canFindNeighbours = music.hasLocationFeatures)

    val uiState: StateFlow<NearbyUiState> =
        combine(music.neighbours, selectedId, privacy.settings, songsToSuggest) { neighbours, id, settings, songs ->
            initialState.copy(
                neighbours = neighbours,
                selected = neighbours.find { it.id == id } ?: neighbours.minByOrNull { it.startedMinutesAgo },
                visibility = settings.currentLevel,
                songsToSuggest = songs,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialState)

    init {
        if (music.hasLocationFeatures) {
            launchReporting(messages) { songsToSuggest.value = music.searchSongs("") }
        }
    }

    fun select(neighbour: Neighbour) {
        selectedId.value = neighbour.id
    }

    fun listenAlong(neighbour: Neighbour) = player.play(listOf(neighbour.song))

    fun toggleVisibility() {
        launchReporting(messages) { privacy.setSharing(!privacy.settings.value.isSharing) }
    }
}
