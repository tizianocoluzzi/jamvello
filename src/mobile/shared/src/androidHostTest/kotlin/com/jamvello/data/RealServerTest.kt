package com.jamvello.data

import com.jamvello.AppSession
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.CloudApi
import com.jamvello.data.remote.EdgeDiscoverDto
import com.jamvello.data.remote.FriendshipStatusDto
import com.jamvello.data.remote.ListeningInputDto
import com.jamvello.data.remote.ListeningStateDto
import com.jamvello.data.remote.ServerAddress
import com.jamvello.serverSession
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Runs against a real server with `AUTH_MODE=dev` and the seeded catalog. Skipped unless its address is given:
 * `JAMVELLO_SERVER=127.0.0.1:8000 ./gradlew :shared:testAndroidHostTest`. It changes the development accounts.
 */
class RealServerTest {
    private val address = System.getenv("JAMVELLO_SERVER")?.let(ServerAddress::parse)

    private class User(val api: CloudApi, val session: AppSession)

    private suspend fun signIn(name: String): User {
        val api = CloudApi(address!!)
        val session = serverSession(api, InMemoryStore())
        if (!session.auth.logIn("$name@example.com", "not sent")) {
            session.auth.createProfile(name, name.replaceFirstChar { it.uppercase() })
        }
        return User(api, session)
    }

    private fun onServer(test: suspend () -> Unit) {
        assumeTrue("Set JAMVELLO_SERVER to run", address != null)
        runBlocking { test() }
    }

    @Test
    fun unknownAccountsAreRefused() = onServer {
        val e = assertFailsWith<ApiException> {
            serverSession(CloudApi(address!!), InMemoryStore()).auth.logIn("nobody@example.com", "x")
        }
        assertEquals("UNAUTHENTICATED", e.code)
    }

    @Test
    fun readsTheCatalog() = onServer {
        val user = signIn("tiziano")
        assertEquals("ok", user.api.health().status)
        assertEquals(listOf("Night Drive"), user.session.music.searchSongs("night").map { it.title })
        assertEquals(228, user.session.music.searchSongs("night").single().durationSeconds)
        assertTrue(user.session.music.searchSongs("").size >= 3)
        assertEquals("s42", user.api.song("s42").songId)
        assertEquals(listOf("s42", "s43"), user.api.album("al5").songs.map { it.songId })
        assertEquals(listOf("al5"), user.api.albums("city").map { it.albumId })
        assertEquals(listOf("a12"), user.api.artists("demo").map { it.artistId })
        assertEquals("a12", user.api.artist("a12").artistId)
        assertEquals(listOf("al5"), user.api.artistAlbums("a12").map { it.albumId })
        assertEquals(listOf("s42", "s43"), user.api.artistSongs("a12").map { it.songId })
        assertEquals("NOT_FOUND", assertFailsWith<ApiException> { user.api.song("missing") }.code)
    }

    @Test
    fun editsPlaylistsAndSavedSongs() = onServer {
        val music = signIn("chrision").session.music
        val (first, second) = music.searchSongs("")
        val name = "Test ${System.nanoTime()}"
        music.createPlaylist(name)
        val id = music.playlists.value.valueOrNull!!.single { it.name == name }.id

        music.addSong(id, first)
        music.addSong(id, second)
        music.addSong(id, first)
        music.removeSong(music.playlist(id), 0)
        assertEquals(listOf(second, first), music.playlist(id).songs)
        assertEquals(2, music.playlists.value.valueOrNull!!.single { it.id == id }.songCount)

        music.setSaved(first, true)
        music.setSaved(first, true)
        music.refreshPlaylists()
        assertTrue(first.id in music.savedSongIds.value)
        music.setSaved(first, false)
        music.refreshPlaylists()
        assertFalse(first.id in music.savedSongIds.value)

        music.deletePlaylist(id)
        assertFailsWith<ApiException> { music.playlist(id) }
    }

    @Test
    fun friendsSeeWhatIsShared() = onServer {
        val tiziano = signIn("tiziano")
        val aldo = signIn("aldo")
        for (user in listOf(tiziano, aldo)) {
            for (status in FriendshipStatusDto.entries) {
                user.api.friends(status).forEach { user.api.removeFriend(it.friendship.friendshipId) }
            }
            user.session.privacy.setDefaultLevel(PrivacyLevel.EVERYONE)
        }
        tiziano.api.requestFriend(aldo.api.me().profile.userId)

        val aldosMusic = aldo.session.music
        aldosMusic.refreshFriends()
        val request = aldosMusic.friends.value.valueOrNull!!.requests.single()
        assertEquals("tiziano", request.username)
        tiziano.session.music.refreshFriends()
        assertEquals(emptyList(), tiziano.session.music.friends.value.valueOrNull!!.requests)
        aldosMusic.answerRequest(request, accept = true)

        tiziano.api.reportListening(ListeningInputDto("s42", ListeningStateDto.PLAYING, 12_000))
        aldosMusic.refreshFriends()
        assertEquals("Night Drive", aldosMusic.friends.value.valueOrNull!!.friends.single().song?.title)

        tiziano.session.privacy.setSharing(false)
        aldosMusic.refreshFriends()
        assertNull(aldosMusic.friends.value.valueOrNull!!.friends.single().song)

        aldosMusic.removeFriend(aldosMusic.friends.value.valueOrNull!!.friends.single())
        assertEquals(emptyList(), aldosMusic.friends.value.valueOrNull!!.friends)
        tiziano.session.auth.logOut()
    }

    @Test
    fun privacyIsStoredOnTheServer() = onServer {
        val session = signIn("chrision").session
        for (level in PrivacyLevel.entries) {
            session.privacy.setDefaultLevel(level)
            session.privacy.setNeighboursCanAdd(level == PrivacyLevel.FRIENDS)
            val settings = signIn("chrision").session.privacy.settings.value
            assertEquals(level, settings.currentLevel)
            assertEquals(level == PrivacyLevel.FRIENDS, settings.neighboursCanAdd)
        }
    }

    @Test
    fun missingServicesAreReported() = onServer {
        val api = signIn("tiziano").api
        for (request in listOf<suspend () -> Any>(
            { api.playback("s42") },
            { api.discoverEdge(EdgeDiscoverDto(region = "rome")) },
            { api.jamRoute("j1") },
        )) {
            assertEquals(503, assertFailsWith<ApiException> { request() }.status)
        }
    }
}
