package com.jamvello.ui.explore

import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.FakeMusicRepository
import com.jamvello.data.Load
import com.jamvello.data.MusicRepository
import com.jamvello.data.SampleData
import com.jamvello.data.SilentPlayerRepository
import com.jamvello.data.Song
import com.jamvello.data.remote.ApiException
import com.jamvello.ui.ViewModelTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val TYPING_PAUSE_MS = 300L

@OptIn(ExperimentalCoroutinesApi::class)
class ExploreViewModelTest : ViewModelTest() {
    private class TestMusic(
        override val hasLocationFeatures: Boolean = true,
        private val sample: MusicRepository = FakeMusicRepository(),
    ) : MusicRepository by sample {
        val searches = mutableListOf<String>()
        var isOffline = false

        override suspend fun searchSongs(query: String): List<Song> {
            searches += query
            if (isOffline) throw ApiException(ApiException.NETWORK, message = "lost")
            return sample.searchSongs(query)
        }
    }

    private val music = TestMusic()

    /** The state is only kept up to date while a screen shows it. */
    private fun TestScope.shownViewModel(music: MusicRepository = this@ExploreViewModelTest.music): ExploreViewModel {
        val viewModel = ExploreViewModel(music, SilentPlayerRepository())
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel
    }

    private fun TestScope.passTime(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun tellsTheScreenWhetherPlacesAreKnown() = runTest {
        for (isKnown in listOf(true, false)) {
            val music = TestMusic(hasLocationFeatures = isKnown)
            val notShownYet = ExploreViewModel(music, SilentPlayerRepository())
            assertEquals(ExploreUiState(hasLocationFeatures = isKnown), notShownYet.uiState.value)
            assertEquals(isKnown, shownViewModel(music).uiState.value.hasLocationFeatures)
        }
    }

    @Test
    fun startsWithEverySongAndDistrict() = runTest {
        val state = shownViewModel().uiState.value
        assertEquals(Load.Ready(SampleData.songs), state.songs)
        assertEquals(SampleData.districts, state.districts)
        assertEquals(emptyList(), state.matchingDistricts)
    }

    @Test
    fun searchesOnlyAfterAPauseInTyping() = runTest {
        val viewModel = shownViewModel()
        music.searches.clear()

        viewModel.search("t")
        passTime(TYPING_PAUSE_MS - 1)
        viewModel.search(" tet ")
        passTime(TYPING_PAUSE_MS - 1)
        assertEquals(emptyList(), music.searches)
        assertEquals(" tet ", viewModel.uiState.value.query)
        assertEquals(Load.Loading, viewModel.uiState.value.songs)

        passTime(1)
        assertEquals(listOf("tet"), music.searches)
        assertEquals(Load.Ready(listOf(SampleData.tetti)), viewModel.uiState.value.songs)
    }

    @Test
    fun findsDistrictsAndCanFindNoSongs() = runTest {
        val viewModel = shownViewModel()
        viewModel.search("PIGN")
        passTime(TYPING_PAUSE_MS)
        assertEquals(listOf("Pigneto"), viewModel.uiState.value.matchingDistricts.map { it.name })
        assertEquals(Load.Ready(emptyList()), viewModel.uiState.value.songs)
    }

    @Test
    fun aFailedSearchCanBeTriedAgain() = runTest {
        val viewModel = shownViewModel()
        music.isOffline = true
        viewModel.search("salt")
        passTime(TYPING_PAUSE_MS)
        assertEquals(Load.Failed(Failure(FailureReason.NETWORK)), viewModel.uiState.value.songs)

        music.isOffline = false
        viewModel.retry()
        runCurrent()
        assertEquals(Load.Loading, viewModel.uiState.value.songs)
        passTime(TYPING_PAUSE_MS)
        assertEquals(Load.Ready(listOf(SampleData.salt)), viewModel.uiState.value.songs)
        assertEquals("salt", viewModel.uiState.value.query)
    }
}
