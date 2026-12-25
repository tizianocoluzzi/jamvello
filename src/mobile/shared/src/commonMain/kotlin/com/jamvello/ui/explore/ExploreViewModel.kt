package com.jamvello.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.District
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ExploreUiState(
    val query: String = "",
    val districts: List<District> = emptyList(),
    val matchingSongs: List<Song> = emptyList(),
    val matchingDistricts: List<District> = emptyList(),
)

class ExploreViewModel(private val music: MusicRepository, private val player: PlayerRepository) : ViewModel() {
    private val query = MutableStateFlow("")

    val uiState: StateFlow<ExploreUiState> = combine(query, music.districts) { query, districts ->
        val text = query.trim()
        fun String.matches() = text.isNotEmpty() && contains(text, ignoreCase = true)
        ExploreUiState(
            query = query,
            districts = districts,
            matchingSongs = music.songs.filter { it.title.matches() || it.artist.matches() },
            matchingDistricts = districts.filter { it.name.matches() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExploreUiState())

    fun search(text: String) {
        query.value = text
    }

    fun play(song: Song) = player.play(listOf(song))
}
