package com.jamvello.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamvello.data.District
import com.jamvello.data.Load
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.Song
import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

data class ExploreUiState(
    val searchHint: String,
    val query: String = "",
    val districts: List<District> = emptyList(),
    /** The songs matching [query], or all of them when it is blank. */
    val songs: Load<List<Song>> = Load.Loading,
    val matchingDistricts: List<District> = emptyList(),
)

private const val TYPING_PAUSE_MS = 300L

class ExploreViewModel(private val music: MusicRepository, private val player: PlayerRepository) : ViewModel() {
    private data class Search(val text: String = "", val attempt: Int = 0)

    private val initialState = ExploreUiState(
        if (music.hasLocationFeatures) "Search songs, artists or places" else "Search songs, artists or albums",
    )
    private val search = MutableStateFlow(Search())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val songs = search.transformLatest { search ->
        emit(Load.Loading)
        if (search.text.isNotBlank()) delay(TYPING_PAUSE_MS)
        emit(
            try {
                Load.Ready(music.searchSongs(search.text.trim()))
            } catch (e: ApiException) {
                Load.Failed(e.userMessage)
            },
        )
    }

    val uiState: StateFlow<ExploreUiState> = combine(search, songs, music.districts) { search, songs, districts ->
        val text = search.text.trim()
        initialState.copy(
            query = search.text,
            districts = districts,
            songs = songs,
            matchingDistricts = districts.filter { text.isNotEmpty() && it.name.contains(text, ignoreCase = true) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialState)

    fun search(text: String) = search.update { it.copy(text = text) }
    fun retry() = search.update { it.copy(attempt = it.attempt + 1) }
    fun play(song: Song) = player.play(listOf(song))
}
