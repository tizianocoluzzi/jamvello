package com.jamvello.data.remote

import com.jamvello.data.SampleData
import com.jamvello.data.SilentPlayerRepository
import com.jamvello.data.server.reportListening
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val SETTINGS = """{"discovery_enabled":false,"profile_visibility":"PRIVATE",
    "default_jam_visibility":"PRIVATE","queue_policy":"HOST_ONLY","share_listening_with_friends":true,
    "collect_listening_statistics":false}"""

private fun song(id: String) = """{"song_id":"$id","title":"Night Drive","artist_id":"a12","artist":"Demo Artist",
    "album_id":null,"album":null,"genres":[],"duration_ms":228000,"album_cover_url":null,"added_later":1}"""

private fun error(code: String) = """{"error":{"code":"$code","message":"Because","request_id":"r-1"}}"""

@OptIn(ExperimentalCoroutinesApi::class)
class CloudApiTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun TestScope.api(answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): CloudApi {
        val config = MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler {
                requests += it
                answer(it)
            }
        }
        return CloudApi(ServerAddress.parse("host")!!, MockEngine(config)).apply { token = "dev-tiziano" }
    }

    private fun MockRequestHandleScope.json(text: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(text, status, headersOf(HttpHeaders.ContentType, "application/json"))

    @Test
    fun sendsTheTokenAndFollowsPages() = runTest {
        val api = api {
            if (it.url.parameters["cursor"] == null) {
                json("""{"items":[${song("s1")}],"next_cursor":"abc="}""")
            } else {
                json("""{"items":[${song("s2")}],"next_cursor":null}""")
            }
        }
        assertEquals(listOf("s1", "s2"), api.songs("night").map { it.songId })
        assertEquals("Bearer dev-tiziano", requests[0].headers[HttpHeaders.Authorization])
        assertEquals("/api/v1/songs", requests[0].url.encodedPath)
        assertEquals(listOf("night", "night"), requests.map { it.url.parameters["q"] })
        assertEquals("abc=", requests[1].url.parameters["cursor"])
    }

    @Test
    fun idsCannotChangeThePath() = runTest {
        api { json(song("x")) }.song("../users/me?a=b")
        assertEquals("/api/v1/songs/..%2Fusers%2Fme%3Fa=b", requests.single().url.encodedPath)
    }

    @Test
    fun patchSendsOnlyTheChangedSettings() = runTest {
        api { json(SETTINGS) }.updateSettings(SettingsPatchDto(shareListeningWithFriends = true))
        assertEquals("""{"share_listening_with_friends":true}""", requests.single().body.toByteArray().decodeToString())
    }

    @Test
    fun readsTheServersError() = runTest {
        val api = api { json(error("PROFILE_REQUIRED"), HttpStatusCode.NotFound) }
        val e = assertFailsWith<ApiException> { api.me() }
        assertEquals(ApiException.PROFILE_REQUIRED, e.code)
        assertEquals(404, e.status)
        assertEquals(1, requests.size)
    }

    @Test
    fun repeatsReadsAfterNetworkErrors() = runTest {
        val api = api { if (requests.size < 3) throw IOException("lost") else json(SETTINGS) }
        api.settings()
        assertEquals(3, requests.size)
    }

    @Test
    fun givesUpAfterThreeAttempts() = runTest {
        val e = assertFailsWith<ApiException> { api { throw IOException("lost") }.settings() }
        assertEquals(ApiException.NETWORK, e.code)
        assertEquals(3, requests.size)
    }

    @Test
    fun neverRepeatsAddingASong() = runTest {
        assertFailsWith<ApiException> { api { throw IOException("lost") }.addSong("p1", "s1") }
        assertEquals(1, requests.size)
    }

    @Test
    fun doesNotRepeatWhenTheServerIsNotConfigured() = runTest {
        val api = api { json(error("MEDIA_NOT_CONFIGURED"), HttpStatusCode.ServiceUnavailable) }
        assertFailsWith<ApiException> { api.playback("s1") }
        assertEquals(1, requests.size)
    }

    @Test
    fun deletingSomethingAlreadyGoneIsFine() = runTest {
        api { json(error("NOT_FOUND"), HttpStatusCode.NotFound) }.deletePlaylist("p1")
    }

    @Test
    fun anotherProgramAtTheAddressIsReported() = runTest {
        val api = api { respond("<html>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html")) }
        assertEquals(ApiException.BAD_RESPONSE, assertFailsWith<ApiException> { api.health() }.code)
    }

    @Test
    fun reportsListeningOnChangesAndEveryThirtySeconds() = runTest {
        val api = api { json("""{"song":${song("s1")},"state":"PLAYING","position_ms":0,"updated_at":""}""") }
        val player = SilentPlayerRepository()
        val job = backgroundScope.launch { reportListening(api, player) }
        advanceTimeBy(5_000)
        assertEquals(0, requests.size)

        player.play(listOf(SampleData.tetti))
        repeat(20) { player.seekTo(it) }
        advanceTimeBy(61_000)
        assertEquals(3, requests.size)
        assertEquals(
            """{"song_id":"tetti","state":"PLAYING","position_ms":19000}""",
            requests.last().body.toByteArray().decodeToString(),
        )
        job.cancel()
    }

    @Test
    fun theSongMovingForwardIsNotReportedAsAChange() = runTest {
        val api = api { json("""{"song":${song("s1")},"state":"PLAYING","position_ms":0,"updated_at":""}""") }
        val player = SilentPlayerRepository()
        backgroundScope.launch { reportListening(api, player) }
        player.play(listOf(SampleData.tetti))
        repeat(35) { second ->
            player.seekTo(second)
            advanceTimeBy(1_000)
        }
        assertEquals(2, requests.size)
        assertEquals(
            """{"song_id":"tetti","state":"PLAYING","position_ms":30000}""",
            requests.last().body.toByteArray().decodeToString(),
        )

        player.togglePlaying()
        advanceTimeBy(100_000)
        assertEquals(3, requests.size)
    }
}
