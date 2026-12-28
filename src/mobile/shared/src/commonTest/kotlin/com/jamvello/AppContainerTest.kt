package com.jamvello

import com.jamvello.data.InMemoryStore
import com.jamvello.data.ThemeMode
import com.jamvello.data.playback.SongAudio
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.ServerAddress
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppContainerTest {
    private val address = ServerAddress("http", "192.168.1.20", 8000)
    private val store = InMemoryStore()
    private val containers = mutableListOf<AppContainer>()

    private fun debugApp() = AppContainer(store = store, hasDeveloperOptions = true).also { containers += it }

    /** The flag is left out on purpose: a build that forgets it must not get the developer options. */
    private fun releaseApp() = AppContainer(store = store).also { containers += it }

    @AfterTest
    fun closeSessions() = containers.forEach { it.session.value.close() }

    @Test
    fun aDebugBuildRemembersTheServerUntilSampleDataIsChosen() {
        val container = debugApp()
        assertNull(container.session.value.server)

        container.useServer(address)
        assertEquals(address, container.session.value.server)
        assertEquals(address, debugApp().session.value.server)

        container.useServer(null)
        assertNull(container.session.value.server)
        assertNull(debugApp().session.value.server)
    }

    @Test
    fun aReleaseBuildIgnoresTheServerOfADebugBuildButKeepsIt() {
        debugApp().useServer(address)

        assertNull(releaseApp().session.value.server)
        assertEquals(address.toString(), store.get("server-address"))
        assertEquals(address, debugApp().session.value.server)
    }

    @Test
    fun aReleaseBuildCannotChangeTheServer() {
        store.set("server-address", address.toString())
        val container = releaseApp()
        val session = container.session.value

        for (other in listOf(ServerAddress("http", "10.0.0.5", 9000), null)) {
            container.useServer(other)
            assertSame(session, container.session.value, "The user must not be logged out")
            assertEquals(address.toString(), store.get("server-address"))
        }
    }

    @Test
    fun aReleaseBuildStaysOnSampleDataAfterLoggingOut() = runTest {
        store.set("server-address", address.toString())
        val container = releaseApp()
        val session = container.session.value
        container.logOut()
        assertNotSame(session, container.session.value)
        assertNull(container.session.value.server)
    }

    @Test
    fun testSoundsPlayOnlyInADebugBuild() = runTest {
        val debug = debugApp()
        debug.testSounds.set(true)
        assertEquals(SongAudio.TestSound, debug.session.value.library.find("s42"))

        val release = releaseApp()
        assertFalse(release.testSounds.isOn.value)
        assertFailsWith<ApiException> { release.session.value.library.find("s42") }

        release.testSounds.set(false)
        assertTrue(debugApp().testSounds.isOn.value)
    }

    @Test
    fun theThemeSurvivesChangingServerLoggingOutAndRestarting() = runTest {
        val container = debugApp()
        container.theme.set(ThemeMode.DARK)

        container.useServer(address)
        assertEquals(ThemeMode.DARK, container.theme.mode.value)
        // Back to sample data first, so that logging out does not contact a server.
        container.useServer(null)
        container.logOut()
        assertEquals(ThemeMode.DARK, container.theme.mode.value)

        assertEquals(ThemeMode.DARK, debugApp().theme.mode.value)
        assertEquals(ThemeMode.DARK, releaseApp().theme.mode.value)
    }

    @Test
    fun aReleaseBuildCanChangeTheTheme() {
        releaseApp().theme.set(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, releaseApp().theme.mode.value)
    }
}
