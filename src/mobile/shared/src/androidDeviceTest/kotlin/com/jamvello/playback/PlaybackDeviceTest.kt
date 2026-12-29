package com.jamvello.playback

import android.app.Activity
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.jamvello.data.Failure
import com.jamvello.data.FailureReason
import com.jamvello.data.InMemoryStore
import com.jamvello.data.PlayerState
import com.jamvello.data.Song
import com.jamvello.data.playback.AudioLibrary
import com.jamvello.data.playback.TestMelody
import com.jamvello.data.playback.TestSoundSetting
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.PlaybackGrantDto
import com.jamvello.sensors.ForegroundActivity
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Plays through the real Media3 player and its service. */
class PlaybackDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val first = Song("first", "First", "Test", 30)
    private val second = Song("second", "Second", "Test", 4)
    private val setting = TestSoundSetting(InMemoryStore())
    private val errors = mutableListOf<Failure>()
    private lateinit var activity: Activity
    private lateinit var player: Media3PlayerRepository
    private val state: PlayerState get() = player.state.value

    @Before
    fun bringToForeground() {
        val intent = Intent(instrumentation.targetContext, ForegroundActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent)
    }

    @After
    fun stop() {
        onMain { player.close() }
        activity.finish()
    }

    private fun onMain(action: () -> Unit) = instrumentation.runOnMainSync(action)

    private fun open(requestAudio: suspend (String) -> PlaybackGrantDto): AudioLibrary {
        val library = AudioLibrary(setting, requestAudio)
        onMain { player = Media3PlayerRepository(instrumentation.targetContext, library, PlayerState(), errors::add) }
        return library
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        repeat(150) {
            if (condition()) return
            Thread.sleep(100)
        }
        fail("Waited for: $what. State: $state, errors: $errors")
    }

    private fun noAudio(): Nothing = throw ApiException("MEDIA_NOT_CONFIGURED", 503, "No media")

    @Test
    fun testSoundsPlaySeekPauseAndContinueWithTheNextSong() {
        val library = open { noAudio() }
        onMain { player.play(listOf(first, second)) }
        waitUntil("the song to advance") { state.isPlaying && state.positionSeconds >= 2 }
        assertEquals(setOf("first"), library.testSoundSongIds.value - "second")

        onMain { player.togglePlaying() }
        waitUntil("the pause") { !state.isPlaying }
        val paused = state.positionSeconds
        Thread.sleep(1_500)
        assertEquals(paused, state.positionSeconds)

        onMain { player.seekTo(28) }
        onMain { player.togglePlaying() }
        waitUntil("the second song") { state.index == 1 && state.positionSeconds >= 1 }
        waitUntil("the end") { !state.isPlaying }
        assertEquals(4, state.positionSeconds)
        assertEquals(emptyList(), errors)
    }

    @Test
    fun withoutTestSoundsTheUserIsToldAndCanTryAgain() {
        setting.set(false)
        open { noAudio() }
        onMain { player.play(listOf(first)) }
        waitUntil("the error") { errors.isNotEmpty() && !state.isPlaying }
        assertEquals(Failure(FailureReason.MISSING_AUDIO), errors.single())

        setting.set(true)
        onMain { player.togglePlaying() }
        waitUntil("the song to play") { state.positionSeconds >= 1 }
    }

    @Test
    fun audioFromTheServerIsStreamedAndCanBeSought() {
        val server = AudioServer(TestMelody("streamed", first.durationSeconds))
        val library = open { id ->
            PlaybackGrantDto(id, "1", "HTTPS_PROGRESSIVE", "CLOUD", server.url, null, "", "audio/mp4", "aac-lc", 1, true)
        }
        onMain { player.play(listOf(first)) }
        waitUntil("the stream to advance") { state.positionSeconds >= 1 }
        onMain { player.seekTo(20) }
        waitUntil("the stream to advance after the jump") { state.positionSeconds >= 21 }
        assertEquals(emptySet(), library.testSoundSongIds.value)
        assertEquals(emptyList(), errors)
        assertTrue(server.requests.none { "authorization" in it.lowercase() })
        server.close()
    }
}

/** Serves one file to one client at a time, with ranges, like the storage behind the real API. */
private class AudioServer(private val melody: TestMelody) {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}/song"
    val requests = mutableListOf<String>()

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) runCatching { socket.accept().use(::answer) }
        }
    }

    private fun answer(client: java.net.Socket) {
        val request = client.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.joinToString("\n")
        requests += request
        var position = Regex("bytes=(\\d+)-").find(request)?.groupValues?.get(1)?.toLong() ?: 0
        val status = if (position > 0) "206 Partial Content" else "200 OK"
        val out = client.getOutputStream()
        out.write(
            ("HTTP/1.1 $status\r\nContent-Length: ${melody.size - position}\r\n" +
                "Content-Range: bytes $position-${melody.size - 1}/${melody.size}\r\nConnection: close\r\n\r\n")
                .toByteArray(),
        )
        val buffer = ByteArray(16_384)
        while (true) {
            val count = melody.read(position, buffer, 0, buffer.size)
            if (count == 0) break
            out.write(buffer, 0, count)
            position += count
        }
    }

    fun close() = socket.close()
}
