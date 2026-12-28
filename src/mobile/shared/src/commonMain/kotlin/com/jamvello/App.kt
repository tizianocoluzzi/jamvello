package com.jamvello

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.savedstate.read
import com.jamvello.data.ThemeMode
import com.jamvello.data.map
import com.jamvello.data.remote.ServerAddress
import com.jamvello.sensors.SensorViewModel
import com.jamvello.ui.LocalHasDeveloperOptions
import com.jamvello.ui.Message
import com.jamvello.ui.components.MainNavigationBar
import com.jamvello.ui.components.MainTab
import com.jamvello.ui.explore.ExploreScreen
import com.jamvello.ui.explore.ExploreViewModel
import com.jamvello.ui.friends.FriendProfileScreen
import com.jamvello.ui.friends.FriendProfileViewModel
import com.jamvello.ui.friends.FriendsScreen
import com.jamvello.ui.friends.FriendsViewModel
import com.jamvello.ui.listening.ListeningScreen
import com.jamvello.ui.listening.ListeningViewModel
import com.jamvello.ui.listening.NothingPlayingScreen
import com.jamvello.ui.loadText
import com.jamvello.ui.login.CreateProfileScreen
import com.jamvello.ui.login.LoginError
import com.jamvello.ui.login.LoginScreen
import com.jamvello.ui.login.LoginStep
import com.jamvello.ui.login.LoginViewModel
import com.jamvello.ui.nearby.NearbyScreen
import com.jamvello.ui.nearby.NearbyViewModel
import com.jamvello.ui.playlist.PlaylistScreen
import com.jamvello.ui.playlist.PlaylistViewModel
import com.jamvello.ui.playlist.PlaylistsScreen
import com.jamvello.ui.playlist.PlaylistsViewModel
import com.jamvello.ui.profile.ProfileSettingsScreen
import com.jamvello.ui.profile.ProfileSettingsViewModel
import com.jamvello.ui.server.ServerScreen
import com.jamvello.ui.server.ServerViewModel
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.JamvelloTheme
import com.jamvello.ui.you.YouScreen
import com.jamvello.ui.you.YouViewModel
import jamvello.shared.generated.resources.Res
import jamvello.shared.generated.resources.server_sample_data
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private object Routes {
    const val LOGIN = "login"
    const val SERVER = "server"
    const val NEARBY = "nearby"
    const val EXPLORE = "explore"
    const val LISTENING = "listening"
    const val YOU = "you"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST = "playlist/{id}"
    const val FRIENDS = "friends"
    const val FRIEND = "friend/{id}"
    const val PROFILE_SETTINGS = "profile-settings"

    fun playlist(id: String) = "playlist/$id"
    fun friend(id: String) = "friend/$id"
}

private val MainTab.route: String
    get() = when (this) {
        MainTab.NEARBY -> Routes.NEARBY
        MainTab.EXPLORE -> Routes.EXPLORE
        MainTab.LISTENING -> Routes.LISTENING
        MainTab.YOU -> Routes.YOU
    }

/** Pages opened from "You" keep that tab selected. */
private fun tabFor(route: String?): MainTab? = when (route) {
    null, Routes.LOGIN, Routes.SERVER -> null
    else -> MainTab.entries.find { it.route == route } ?: MainTab.YOU
}

/** Every tab sits directly above Nearby, so Back always returns to the home page. */
private fun NavHostController.open(tab: MainTab) = navigate(tab.route) {
    popUpTo(Routes.NEARBY)
    launchSingleTop = true
}

@Composable
fun App(container: AppContainer = remember { AppContainer() }) {
    val session by container.session.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(container) {
        container.messages.flow.collect { snackbar.showSnackbar(it.loadText(container.hasDeveloperOptions)) }
    }
    val themeMode by container.theme.mode.collectAsStateWithLifecycle()
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    // A new session starts again from the login page, with new ViewModels. The same happens when Android restores the
    // app after closing it, because the user is no longer signed in.
    JamvelloTheme(isDark) {
        CompositionLocalProvider(LocalHasDeveloperOptions provides container.hasDeveloperOptions) {
            key(session) { SessionContent(container, session, snackbar) }
        }
    }
}

@Composable
private fun SessionContent(container: AppContainer, session: AppSession, snackbar: SnackbarHostState) {
    val navController = rememberNavController()
    val route = navController.currentBackStackEntryAsState().value?.destination?.route
    val tab = tabFor(route)

    Box(Modifier.fillMaxSize().background(ChartColors.OpenWater), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                AppNavHost(navController, container, session)
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
            if (tab != null) MainNavigationBar(tab, onSelect = navController::open)
        }
    }
    if (tab != null) SensorSampling(container)
}

private val AppSession.serverName: String
    @Composable get() = server?.toString() ?: stringResource(Res.string.server_sample_data)

/** Runs [action], first asking to use the local network if this address is on it. */
private fun ServerAddress?.whenReachable(
    withLocalNetwork: ((Boolean) -> Unit) -> Unit,
    onRefused: () -> Unit,
    action: () -> Unit,
) {
    if (this == null || !isOnLocalNetwork) {
        action()
    } else {
        withLocalNetwork { isGranted -> if (isGranted) action() else onRefused() }
    }
}

/** Samples the sensors while the user is logged in and the app is visible. */
@Composable
private fun SensorSampling(container: AppContainer) {
    val viewModel = viewModel { SensorViewModel(container.sensorSampler) }
    val permission = rememberLocationPermission()
    LaunchedEffect(permission.isGranted) { viewModel.onLocationPermission(permission.isGranted) }
    viewModel.status.collectAsStateWithLifecycle()
}

@Composable
private fun AppNavHost(navController: NavHostController, container: AppContainer, session: AppSession) {
    NavHost(navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            val viewModel = viewModel { LoginViewModel(session.auth) }
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val withLocalNetwork = rememberLocalNetworkPermission()
            LaunchedEffect(state.step) {
                if (state.step == LoginStep.DONE) {
                    navController.navigate(Routes.NEARBY) { popUpTo(Routes.LOGIN) { inclusive = true } }
                }
            }
            if (state.step == LoginStep.CREATE_PROFILE) {
                CreateProfileScreen(state, viewModel::createProfile, onBack = viewModel::startOver)
            } else {
                LoginScreen(
                    state = state,
                    serverName = session.serverName,
                    hasDeveloperOptions = container.hasDeveloperOptions,
                    onLogIn = { email, password ->
                        val refused = { viewModel.showError(LoginError.LocalNetworkRefused) }
                        session.server.whenReachable(withLocalNetwork, refused) { viewModel.logIn(email, password) }
                    },
                    onOpenServer = { navController.navigate(Routes.SERVER) { launchSingleTop = true } },
                )
            }
        }
        if (container.hasDeveloperOptions) serverPage(navController, container)
        mainTabs(navController, container, session)
        youPages(navController, container, session)
    }
}

/** For developers only: without developer options this page is not in the app's navigation at all. */
private fun NavGraphBuilder.serverPage(navController: NavHostController, container: AppContainer) {
    composable(Routes.SERVER) {
        val viewModel = viewModel { ServerViewModel(container) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val withLocalNetwork = rememberLocalNetworkPermission()
        ServerScreen(
            state = state,
            onConnect = { text ->
                viewModel.parse(text)?.let { address ->
                    address.whenReachable(withLocalNetwork, viewModel::onLocalNetworkRefused) {
                        viewModel.connect(address)
                    }
                }
            },
            onUseSampleData = viewModel::useSampleData,
            onBack = { navController.popBackStack() },
        )
    }
}

private fun NavGraphBuilder.mainTabs(
    navController: NavHostController,
    container: AppContainer,
    session: AppSession,
) {
    composable(Routes.NEARBY) {
        val viewModel = viewModel { NearbyViewModel(session.music, session.player, session.privacy, container.messages) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val permission = rememberLocationPermission()
        NearbyScreen(
            state = state,
            showLocationNotice = state.canFindNeighbours && !permission.isGranted,
            onAllowLocation = permission.request,
            onSelect = viewModel::select,
            onListenAlong = {
                viewModel.listenAlong(it)
                navController.open(MainTab.LISTENING)
            },
            onToggleVisibility = viewModel::toggleVisibility,
            onSuggested = { neighbour, song ->
                container.messages.show(Message.SongSuggested(song.title, neighbour.name))
            },
        )
    }
    composable(Routes.EXPLORE) {
        val viewModel = viewModel { ExploreViewModel(session.music, session.player) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        ExploreScreen(
            state = state,
            onSearch = viewModel::search,
            onRetry = viewModel::retry,
            onPlay = {
                viewModel.play(it)
                navController.open(MainTab.LISTENING)
            },
        )
    }
    composable(Routes.LISTENING) {
        val viewModel = viewModel { ListeningViewModel(session.music, session.player, session.privacy, container.messages) }
        val testSoundSongIds by session.library.testSoundSongIds.collectAsStateWithLifecycle()
        val state by viewModel.playerState.collectAsStateWithLifecycle()
        val savedSongIds by viewModel.savedSongIds.collectAsStateWithLifecycle()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        if (state.queue.isEmpty()) {
            NothingPlayingScreen(onExplore = { navController.open(MainTab.EXPLORE) })
            return@composable
        }
        ListeningScreen(
            state = state,
            isSaved = state.current.id in savedSongIds,
            isTestSound = state.current.id in testSoundSongIds,
            neighboursCanAdd = settings.neighboursCanAdd,
            onClose = { navController.open(MainTab.NEARBY) },
            onTogglePlaying = viewModel::togglePlaying,
            onNext = viewModel::next,
            onPrevious = viewModel::previous,
            onSeek = viewModel::seekTo,
            onToggleSaved = viewModel::toggleSaved,
            onNeighboursCanAdd = viewModel::setNeighboursCanAdd,
            onPlayFromQueue = viewModel::playFromQueue,
        )
    }
    composable(Routes.YOU) {
        val viewModel = viewModel { YouViewModel(session.music, session.privacy, container.messages) }
        LaunchedEffect(Unit) { viewModel.refresh() }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        YouScreen(
            state = state,
            onOpenPlaylists = { navController.navigate(Routes.PLAYLISTS) { launchSingleTop = true } },
            onOpenFriends = { navController.navigate(Routes.FRIENDS) { launchSingleTop = true } },
            onOpenSettings = { navController.navigate(Routes.PROFILE_SETTINGS) { launchSingleTop = true } },
            onSharingChange = viewModel::setSharing,
            onHideNearHomeChange = viewModel::setHidesNearHome,
        )
    }
}

private fun NavGraphBuilder.youPages(
    navController: NavHostController,
    container: AppContainer,
    session: AppSession,
) {
    composable(Routes.PLAYLISTS) {
        val viewModel = viewModel { PlaylistsViewModel(session.music, container.messages) }
        LaunchedEffect(Unit) { viewModel.refresh() }
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        PlaylistsScreen(
            load = playlists,
            onRetry = viewModel::refresh,
            onCreate = viewModel::create,
            onOpen = { navController.navigate(Routes.playlist(it.id)) { launchSingleTop = true } },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.PLAYLIST) { entry ->
        val id = entry.arguments?.read { getString("id") }.orEmpty()
        val viewModel = viewModel { PlaylistViewModel(id, session.music, session.player, container.messages) }
        LaunchedEffect(Unit) { viewModel.refresh() }
        val songsToAdd by viewModel.songsToAdd.collectAsStateWithLifecycle()
        val playlist by viewModel.playlist.collectAsStateWithLifecycle()
        PlaylistScreen(
            load = playlist,
            songsToAdd = songsToAdd,
            onRetry = viewModel::refresh,
            onStartAdding = viewModel::startAdding,
            onStopAdding = viewModel::stopAdding,
            onAdd = viewModel::add,
            onRemove = viewModel::remove,
            onDelete = { viewModel.delete(onDeleted = { navController.popBackStack() }) },
            onPlay = {
                viewModel.play(it)
                navController.open(MainTab.LISTENING)
            },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.FRIENDS) {
        val viewModel = viewModel { FriendsViewModel(session.music, container.messages) }
        LaunchedEffect(Unit) { viewModel.refresh() }
        val friends by viewModel.friends.collectAsStateWithLifecycle()
        FriendsScreen(
            load = friends,
            hasLocationFeatures = viewModel.hasLocationFeatures,
            onRetry = viewModel::refresh,
            onAnswer = viewModel::answer,
            onOpen = { navController.navigate(Routes.friend(it.id)) { launchSingleTop = true } },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.FRIEND) { entry ->
        val id = entry.arguments?.read { getString("id") }.orEmpty()
        val viewModel = viewModel { FriendProfileViewModel(id, session.music, session.player, container.messages) }
        LaunchedEffect(Unit) { viewModel.refresh() }
        val friends by viewModel.friends.collectAsStateWithLifecycle()
        FriendProfileScreen(
            load = friends.map(viewModel::find),
            hasLocationFeatures = viewModel.hasLocationFeatures,
            onRetry = viewModel::refresh,
            onRemove = { viewModel.remove(onRemoved = { navController.popBackStack() }) },
            onListenAlong = {
                viewModel.listenAlong(it)
                navController.open(MainTab.LISTENING)
            },
            onOpenPlaylist = { navController.navigate(Routes.playlist(it.id)) { launchSingleTop = true } },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.PROFILE_SETTINGS) {
        val viewModel = viewModel { ProfileSettingsViewModel(session.music, session.privacy, container.messages) }
        val themeMode by container.theme.mode.collectAsStateWithLifecycle()
        val playsTestSounds by container.testSounds.isOn.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        ProfileSettingsScreen(
            userName = viewModel.userName,
            themeMode = themeMode,
            defaultLevel = settings.defaultLevel,
            hasDeveloperOptions = container.hasDeveloperOptions,
            playsTestSounds = playsTestSounds,
            serverName = session.serverName,
            onSelectTheme = container.theme::set,
            onSelectLevel = viewModel::setDefaultLevel,
            onTestSounds = container.testSounds::set,
            onOpenServer = { navController.navigate(Routes.SERVER) { launchSingleTop = true } },
            onLogOut = { scope.launch { container.logOut() } },
            onBack = { navController.popBackStack() },
        )
    }
}
