package com.jamvello

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.jamvello.sensors.SensorViewModel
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
import com.jamvello.ui.login.LoginScreen
import com.jamvello.ui.login.LoginViewModel
import com.jamvello.ui.nearby.NearbyScreen
import com.jamvello.ui.nearby.NearbyViewModel
import com.jamvello.ui.playlist.PlaylistScreen
import com.jamvello.ui.playlist.PlaylistViewModel
import com.jamvello.ui.playlist.PlaylistsScreen
import com.jamvello.ui.playlist.PlaylistsViewModel
import com.jamvello.ui.profile.ProfileSettingsScreen
import com.jamvello.ui.profile.ProfileSettingsViewModel
import com.jamvello.ui.theme.ChartColors
import com.jamvello.ui.theme.JamvelloTheme
import com.jamvello.ui.you.YouScreen
import com.jamvello.ui.you.YouViewModel
import kotlinx.coroutines.launch

private object Routes {
    const val LOGIN = "login"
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
    null, Routes.LOGIN -> null
    else -> MainTab.entries.find { it.route == route } ?: MainTab.YOU
}

/** Every tab sits directly above Nearby, so Back always returns to the home page. */
private fun NavHostController.open(tab: MainTab) = navigate(tab.route) {
    popUpTo(Routes.NEARBY)
    launchSingleTop = true
}

@Composable
fun App(container: AppContainer = remember { AppContainer() }) {
    JamvelloTheme {
        val navController = rememberNavController()
        val route = navController.currentBackStackEntryAsState().value?.destination?.route
        val tab = tabFor(route)
        val snackbar = remember { SnackbarHostState() }

        Box(Modifier.fillMaxSize().background(ChartColors.OpenWater), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    AppNavHost(navController, container, snackbar)
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                }
                if (tab != null) MainNavigationBar(tab, onSelect = navController::open)
            }
        }
        if (tab != null) SensorSampling(container)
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
private fun AppNavHost(navController: NavHostController, container: AppContainer, snackbar: SnackbarHostState) {
    NavHost(navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            val viewModel = viewModel { LoginViewModel() }
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(state.isLoggedIn) {
                if (state.isLoggedIn) {
                    navController.navigate(Routes.NEARBY) { popUpTo(Routes.LOGIN) { inclusive = true } }
                }
            }
            LoginScreen(state, viewModel::logIn)
        }
        mainTabs(navController, container, snackbar)
        youPages(navController, container)
    }
}

private fun NavGraphBuilder.mainTabs(
    navController: NavHostController,
    container: AppContainer,
    snackbar: SnackbarHostState,
) {
    composable(Routes.NEARBY) {
        val viewModel = viewModel { NearbyViewModel(container.music, container.player, container.privacy) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val permission = rememberLocationPermission()
        val scope = rememberCoroutineScope()
        NearbyScreen(
            state = state,
            showLocationNotice = !permission.isGranted,
            onAllowLocation = permission.request,
            onSelect = viewModel::select,
            onListenAlong = {
                viewModel.listenAlong(it)
                navController.open(MainTab.LISTENING)
            },
            onToggleVisibility = viewModel::toggleVisibility,
            onSuggested = { neighbour, song ->
                scope.launch { snackbar.showSnackbar("${song.title} suggested to ${neighbour.name}") }
            },
        )
    }
    composable(Routes.EXPLORE) {
        val viewModel = viewModel { ExploreViewModel(container.music, container.player) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        ExploreScreen(
            state = state,
            onSearch = viewModel::search,
            onPlay = {
                viewModel.play(it)
                navController.open(MainTab.LISTENING)
            },
        )
    }
    composable(Routes.LISTENING) {
        val viewModel = viewModel { ListeningViewModel(container.player) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        ListeningScreen(
            state = state,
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
        val viewModel = viewModel { YouViewModel(container.music, container.privacy) }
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

private fun NavGraphBuilder.youPages(navController: NavHostController, container: AppContainer) {
    composable(Routes.PLAYLISTS) {
        val viewModel = viewModel { PlaylistsViewModel(container.music) }
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        PlaylistsScreen(
            playlists = playlists,
            onOpen = { navController.navigate(Routes.playlist(it.id)) { launchSingleTop = true } },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.PLAYLIST) { entry ->
        val id = entry.arguments?.read { getString("id") }.orEmpty()
        val viewModel = viewModel { PlaylistViewModel(id, container.music, container.player) }
        val playlist by viewModel.playlist.collectAsStateWithLifecycle()
        PlaylistScreen(
            playlist = playlist,
            onPlay = {
                viewModel.play(it)
                navController.open(MainTab.LISTENING)
            },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.FRIENDS) {
        val viewModel = viewModel { FriendsViewModel(container.music) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        FriendsScreen(
            state = state,
            onOpen = { navController.navigate(Routes.friend(it.id)) { launchSingleTop = true } },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.FRIEND) { entry ->
        val id = entry.arguments?.read { getString("id") }.orEmpty()
        val viewModel = viewModel { FriendProfileViewModel(id, container.music, container.player) }
        val friend by viewModel.friend.collectAsStateWithLifecycle()
        FriendProfileScreen(
            friend = friend,
            onListenAlong = {
                viewModel.listenAlong(it)
                navController.open(MainTab.LISTENING)
            },
            onOpenPlaylist = { navController.navigate(Routes.playlist(it.id)) { launchSingleTop = true } },
            onBack = { navController.popBackStack() },
        )
    }
    composable(Routes.PROFILE_SETTINGS) {
        val viewModel = viewModel { ProfileSettingsViewModel(container.music, container.privacy) }
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        ProfileSettingsScreen(
            userName = viewModel.userName,
            defaultLevel = settings.defaultLevel,
            onSelectLevel = viewModel::setDefaultLevel,
            onBack = { navController.popBackStack() },
        )
    }
}
