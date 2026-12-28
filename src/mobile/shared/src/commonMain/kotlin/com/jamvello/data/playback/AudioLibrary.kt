package com.jamvello.data.playback

import com.jamvello.data.KeyValueStore
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.PlaybackGrantDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val TEST_SOUNDS = "test-sounds"

/**
 * Whether songs without audio play a generated melody, so that the player can be tried without a music server.
 * Always off when not [isAvailable]; the stored choice is kept.
 */
class TestSoundSetting(private val store: KeyValueStore, private val isAvailable: Boolean = true) {
    private val _isOn = MutableStateFlow(isAvailable && store.get(TEST_SOUNDS) != "off")
    val isOn = _isOn.asStateFlow()

    fun set(isOn: Boolean) {
        if (!isAvailable) return
        store.set(TEST_SOUNDS, if (isOn) "on" else "off")
        _isOn.value = isOn
    }
}

sealed interface SongAudio {
    /** A link that works for a few minutes, so ask again before every new connection. */
    data class Stream(val url: String) : SongAudio

    /** To be made by [TestMelody]. */
    data object TestSound : SongAudio
}

/** Finds the audio of a song. [requestAudio] asks the server; it is null for the sample data, which has none. */
class AudioLibrary(
    private val testSounds: TestSoundSetting,
    private val requestAudio: (suspend (songId: String) -> PlaybackGrantDto)? = null,
) {
    private val _testSoundSongIds = MutableStateFlow(emptySet<String>())

    /** The songs whose last answer was a test sound. */
    val testSoundSongIds = _testSoundSongIds.asStateFlow()

    /** Throws [ApiException] when the song can't be played. */
    suspend fun find(songId: String): SongAudio = try {
        if (requestAudio == null) throw ApiException("MEDIA_NOT_CONFIGURED", message = "Sample songs have no audio")
        SongAudio.Stream(requestAudio(songId).url).also { _testSoundSongIds.update { it - songId } }
    } catch (e: ApiException) {
        if (!e.isMissingAudio || !testSounds.isOn.value) throw e
        _testSoundSongIds.update { it + songId }
        SongAudio.TestSound
    }
}
