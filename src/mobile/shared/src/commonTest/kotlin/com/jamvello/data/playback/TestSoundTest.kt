package com.jamvello.data.playback

import com.jamvello.data.InMemoryStore
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.PlaybackGrantDto
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestSoundTest {
    private fun TestMelody.bytes(from: Long = 0) = ByteArray((size - from).toInt()).also {
        assertEquals(it.size, read(from, it, 0, it.size))
    }

    private fun sample(bytes: ByteArray, at: Int) = bytes[at].toInt() and 0xFF or (bytes[at + 1].toInt() shl 8)

    @Test
    fun theMelodyIsAWavFileOfTheRightLength() {
        val bytes = TestMelody("s42", 3).bytes()
        assertEquals("RIFF", bytes.decodeToString(0, 4))
        assertEquals("WAVEfmt ", bytes.decodeToString(8, 16))
        assertEquals("data", bytes.decodeToString(36, 40))
        assertEquals(44 + 3 * 22_050 * 2, bytes.size)
        val loudest = (44 until bytes.size step 2).maxOf { abs(sample(bytes, it)) }
        assertTrue(loudest in 5_000..12_000, "$loudest")
    }

    @Test
    fun readingFromTheMiddleGivesTheSameSound() {
        val melody = TestMelody("s42", 2)
        val whole = melody.bytes()
        for (from in listOf(1, 43, 45, 30_001)) {
            assertContentEquals(whole.copyOfRange(from, whole.size), melody.bytes(from.toLong()))
        }
        assertEquals(0, melody.read(melody.size, ByteArray(8), 0, 8))
    }

    @Test
    fun songsSoundDifferent() {
        assertFalse(TestMelody("s42", 2).bytes().contentEquals(TestMelody("s43", 2).bytes()))
        assertContentEquals(TestMelody("s42", 2).bytes(), TestMelody("s42", 2).bytes())
    }

    private val setting = TestSoundSetting(InMemoryStore())
    private fun grant(id: String) =
        PlaybackGrantDto(id, "1", "HTTPS_PROGRESSIVE", "CLOUD", "https://audio/$id", null, "", "audio/mp4", "aac-lc", 1, true)

    @Test
    fun audioFromTheServerIsPreferred() = runTest {
        val library = AudioLibrary(setting, ::grant)
        assertEquals(SongAudio.Stream("https://audio/s42"), library.find("s42"))
        assertEquals(emptySet(), library.testSoundSongIds.value)
    }

    @Test
    fun missingAudioGivesATestSoundUnlessTurnedOff() = runTest {
        val library = AudioLibrary(setting) { throw ApiException("MEDIA_NOT_CONFIGURED", 503, "") }
        assertEquals(SongAudio.TestSound, library.find("s42"))
        assertEquals(setOf("s42"), library.testSoundSongIds.value)
        setting.set(false)
        assertFailsWith<ApiException> { library.find("s42") }
    }

    @Test
    fun otherProblemsAreNotHidden() = runTest {
        for (code in listOf(ApiException.NETWORK, "UNAUTHENTICATED", "PLAYBACK_FORBIDDEN")) {
            val library = AudioLibrary(setting) { throw ApiException(code, message = "") }
            assertEquals(code, assertFailsWith<ApiException> { library.find("s42") }.code)
        }
    }

    @Test
    fun theSettingIsRemembered() {
        val store = InMemoryStore()
        assertTrue(TestSoundSetting(store).isOn.value)
        TestSoundSetting(store).set(false)
        assertFalse(TestSoundSetting(store).isOn.value)
    }

    @Test
    fun whenUnavailableTheSettingStaysOffAndKeepsTheStoredValue() {
        val store = InMemoryStore()
        val unavailable = TestSoundSetting(store, isAvailable = false)
        assertFalse(unavailable.isOn.value)
        unavailable.set(true)
        assertFalse(unavailable.isOn.value)
        assertNull(store.get("test-sounds"))

        TestSoundSetting(store).set(true)
        val stored = store.get("test-sounds")
        val restarted = TestSoundSetting(store, isAvailable = false)
        assertFalse(restarted.isOn.value)
        restarted.set(false)
        assertEquals(stored, store.get("test-sounds"))
        assertTrue(TestSoundSetting(store).isOn.value)
    }
}
