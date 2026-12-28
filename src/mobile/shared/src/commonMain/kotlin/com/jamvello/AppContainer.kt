package com.jamvello

import com.jamvello.data.AuthRepository
import com.jamvello.data.Failure
import com.jamvello.data.FakeAuthRepository
import com.jamvello.data.FakeMusicRepository
import com.jamvello.data.FakePrivacyRepository
import com.jamvello.data.InMemoryStore
import com.jamvello.data.KeyValueStore
import com.jamvello.data.MusicRepository
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PlayerState
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.SampleData
import com.jamvello.data.SilentPlayerRepository
import com.jamvello.data.ThemeSetting
import com.jamvello.data.playback.AudioLibrary
import com.jamvello.data.playback.TestSoundSetting
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.CloudApi
import com.jamvello.data.remote.ServerAddress
import com.jamvello.data.server.DevAuthRepository
import com.jamvello.data.server.ServerMusicRepository
import com.jamvello.data.server.ServerPrivacyRepository
import com.jamvello.data.server.reportListening
import com.jamvello.sensors.SensorSampler
import com.jamvello.ui.Message
import com.jamvello.ui.Messages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val SERVER_ADDRESS = "server-address"
private const val LOG_OUT_LIMIT_MS = 2_000L

typealias PlayerFactory =
    (initialState: PlayerState, library: AudioLibrary, onError: (failure: Failure) -> Unit) -> PlayerRepository

/** Shows a player without sound, for tests and for iOS. */
private val silentPlayer: PlayerFactory = { initialState, _, _ -> SilentPlayerRepository(initialState) }

/**
 * The app's dependencies. [sensorSampler] is null where sensors are not implemented (iOS).
 *
 * [hasDeveloperOptions] must be false in production: the server address and the test sounds are then ignored.
 */
class AppContainer(
    val sensorSampler: SensorSampler? = null,
    private val store: KeyValueStore = InMemoryStore(),
    private val createPlayer: PlayerFactory = silentPlayer,
    val hasDeveloperOptions: Boolean = false,
) {
    val messages = Messages()

    /** Belongs to the phone, not to the session. */
    val theme = ThemeSetting(store)
    val testSounds = TestSoundSetting(store, isAvailable = hasDeveloperOptions)
    private val _session = MutableStateFlow(newSession())

    /** Replaced when the user logs out or picks another server, which also returns to the login page. */
    val session = _session.asStateFlow()

    /** Null goes back to the sample data. Does nothing without developer options. */
    fun useServer(address: ServerAddress?) {
        if (!hasDeveloperOptions) return
        store.set(SERVER_ADDRESS, address?.toString())
        startNewSession()
    }

    suspend fun logOut() {
        try {
            withTimeoutOrNull(LOG_OUT_LIMIT_MS) { _session.value.auth.logOut() }
        } catch (_: ApiException) {
            // The server forgets what was playing by itself.
        }
        startNewSession()
    }

    private fun showFailure(failure: Failure) = messages.show(Message.Failed(failure))

    private fun startNewSession() {
        val old = _session.value
        _session.value = newSession()
        old.close()
    }

    private fun newSession(): AppSession {
        val address = if (hasDeveloperOptions) store.get(SERVER_ADDRESS)?.let(ServerAddress::parse) else null
        return if (address == null) {
            val library = AudioLibrary(testSounds)
            sampleSession(library, createPlayer(SampleData.player, library, ::showFailure))
        } else {
            val api = CloudApi(address)
            val library = AudioLibrary(testSounds, requestAudio = { api.playback(it) })
            serverSession(api, store, library, createPlayer(PlayerState(), library, ::showFailure))
        }
    }
}

/** Where the data comes from, for one signed-in user. */
class AppSession(
    /** Null for sample data. */
    val server: ServerAddress?,
    val auth: AuthRepository,
    val music: MusicRepository,
    val player: PlayerRepository,
    val privacy: PrivacyRepository,
    val library: AudioLibrary,
    val close: () -> Unit = player::close,
)

private fun sampleSession(library: AudioLibrary, player: PlayerRepository) = AppSession(
    server = null,
    auth = FakeAuthRepository(),
    music = FakeMusicRepository(),
    player = player,
    privacy = FakePrivacyRepository(),
    library = library,
)

fun serverSession(
    api: CloudApi,
    store: KeyValueStore,
    library: AudioLibrary = AudioLibrary(TestSoundSetting(store), requestAudio = { api.playback(it) }),
    player: PlayerRepository = SilentPlayerRepository(),
): AppSession {
    val music = ServerMusicRepository(api)
    val privacy = ServerPrivacyRepository(api, store)
    // Not tied to the screen, because music also plays in the background.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    var reporting: Job? = null
    return AppSession(
        server = api.address,
        auth = DevAuthRepository(
            api = api,
            onSignedIn = { me ->
                music.onSignedIn(me)
                privacy.onSignedIn(me)
                reporting = scope.launch { reportListening(api, player) }
            },
            onSigningOut = { reporting?.cancelAndJoin() },
        ),
        music = music,
        player = player,
        privacy = privacy,
        library = library,
        close = {
            scope.cancel()
            player.close()
            api.close()
        },
    )
}
