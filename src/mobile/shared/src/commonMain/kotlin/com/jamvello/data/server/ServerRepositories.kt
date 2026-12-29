package com.jamvello.data.server

import com.jamvello.data.AuthRepository
import com.jamvello.data.District
import com.jamvello.data.Friend
import com.jamvello.data.FriendList
import com.jamvello.data.FriendRequest
import com.jamvello.data.KeyValueStore
import com.jamvello.data.MusicRepository
import com.jamvello.data.Neighbour
import com.jamvello.data.PlayerRepository
import com.jamvello.data.PlayerState
import com.jamvello.data.Playlist
import com.jamvello.data.PrivacyLevel
import com.jamvello.data.PrivacyRepository
import com.jamvello.data.PrivacySettings
import com.jamvello.data.Refreshable
import com.jamvello.data.Song
import com.jamvello.data.remote.ApiException
import com.jamvello.data.remote.CloudApi
import com.jamvello.data.remote.FriendshipStatusDto
import com.jamvello.data.remote.JamVisibilityDto
import com.jamvello.data.remote.ListeningInputDto
import com.jamvello.data.remote.ListeningStateDto
import com.jamvello.data.remote.MeDto
import com.jamvello.data.remote.PlaylistCreateDto
import com.jamvello.data.remote.PlaylistDto
import com.jamvello.data.remote.ProfileCreateDto
import com.jamvello.data.remote.QueuePolicyDto
import com.jamvello.data.remote.SettingsDto
import com.jamvello.data.remote.SettingsPatchDto
import com.jamvello.data.remote.SongDto
import com.jamvello.data.remote.VisibilityDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val SAVED_SONGS = "Saved songs"
private const val LISTENING_HEARTBEAT_MS = 30_000L
private const val SETTLE_MS = 500L
private const val NORMAL_STEP_SECONDS = 2
private val DEV_NAME = Regex("[a-z0-9_-]+")

/**
 * Signs in to a server running with `AUTH_MODE=dev`, which knows fixed tokens such as `dev-tiziano`. The name is the
 * part of the email before "@". The password is never sent. Firebase will replace this.
 */
class DevAuthRepository(
    private val api: CloudApi,
    private val onSignedIn: (MeDto) -> Unit,
    private val onSigningOut: suspend () -> Unit,
) : AuthRepository {

    override suspend fun logIn(email: String, password: String): Boolean {
        val name = email.trim().substringBefore('@').lowercase()
        if (!DEV_NAME.matches(name)) throw ApiException("UNAUTHENTICATED", message = "Not a development account")
        api.token = "dev-$name"
        return try {
            onSignedIn(api.me())
            true
        } catch (e: ApiException) {
            if (e.code != ApiException.PROFILE_REQUIRED) throw e
            false
        }
    }

    override suspend fun createProfile(username: String, displayName: String) =
        onSignedIn(api.createProfile(ProfileCreateDto(username, displayName)))

    override suspend fun logOut() {
        onSigningOut()
        try {
            api.clearListening()
        } finally {
            api.token = null
        }
    }
}

class ServerMusicRepository(private val api: CloudApi) : MusicRepository {
    private var me: MeDto? = null
    private val myId: String? get() = me?.profile?.userId

    override val userName: String get() = me?.profile?.displayName.orEmpty()
    override val districtName = "Nearby"
    override val hasLocationFeatures = false
    override val neighbours = flowOf(emptyList<Neighbour>())
    override val districts = flowOf(emptyList<District>())

    private val playlistLoader = Refreshable {
        val all = api.playlists().sortedByDescending { it.updatedAt }
        loadSavedSongs(all)
        all.map { it.toModel() }
    }
    override val playlists = playlistLoader.state

    private val friendLoader = Refreshable {
        val friends = api.friends().map {
            Friend(
                id = it.profile.userId,
                name = it.profile.displayName,
                song = it.currentlyListening?.song?.toModel(),
                sharedPlaylists = null,
                friendshipId = it.friendship.friendshipId,
            )
        }
        val requests = api.friends(FriendshipStatusDto.PENDING)
            .filter { it.friendship.recipientId == myId }
            .map { FriendRequest(it.friendship.friendshipId, it.profile.displayName, it.profile.username) }
        FriendList(friends.sortedBy { it.name.lowercase() }, requests)
    }
    override val friends = friendLoader.state

    private val _savedSongIds = MutableStateFlow(emptySet<String>())
    override val savedSongIds = _savedSongIds.asStateFlow()
    private val savedSongsLock = Mutex()

    fun onSignedIn(me: MeDto) {
        this.me = me
    }

    override suspend fun refreshPlaylists() = playlistLoader.refresh()
    override suspend fun refreshFriends() = friendLoader.refresh()

    override suspend fun searchSongs(query: String): List<Song> =
        api.songs(query.trim().ifEmpty { null }).map { it.toModel() }

    override suspend fun playlist(id: String): Playlist {
        val detail = api.playlist(id)
        val items = detail.items.sortedBy { it.position }
        return detail.playlist.toModel().copy(songs = items.map { it.song.toModel() }, itemIds = items.map { it.itemId })
    }

    override suspend fun createPlaylist(name: String) {
        api.createPlaylist(PlaylistCreateDto(name))
        refreshPlaylists()
    }

    override suspend fun deletePlaylist(id: String) {
        api.deletePlaylist(id)
        refreshPlaylists()
    }

    override suspend fun addSong(playlistId: String, song: Song) {
        api.addSong(playlistId, song.id)
        refreshPlaylists()
    }

    override suspend fun removeSong(playlist: Playlist, index: Int) {
        api.removeItem(playlist.id, playlist.itemIds[index])
        refreshPlaylists()
    }

    /** The API has no saved songs, so they are kept in a private playlist. */
    override suspend fun setSaved(song: Song, isSaved: Boolean) = savedSongsLock.withLock {
        val saved = api.playlists().find { it.name == SAVED_SONGS }
        if (isSaved) {
            val id = saved?.playlistId ?: api.createPlaylist(PlaylistCreateDto(SAVED_SONGS)).playlist.playlistId
            if (api.playlist(id).items.none { it.song.songId == song.id }) api.addSong(id, song.id)
        } else if (saved != null) {
            api.playlist(saved.playlistId).items
                .filter { it.song.songId == song.id }
                .forEach { api.removeItem(saved.playlistId, it.itemId) }
        }
        _savedSongIds.update { if (isSaved) it + song.id else it - song.id }
    }

    private suspend fun loadSavedSongs(all: List<PlaylistDto>) {
        val saved = all.find { it.name == SAVED_SONGS }
        _savedSongIds.value = saved?.let { api.playlist(it.playlistId).items.map { item -> item.song.songId }.toSet() }
            .orEmpty()
    }

    override suspend fun answerRequest(request: FriendRequest, accept: Boolean) {
        val status = if (accept) FriendshipStatusDto.ACCEPTED else FriendshipStatusDto.DECLINED
        api.answerFriendRequest(request.friendshipId, status)
        refreshFriends()
    }

    override suspend fun removeFriend(friend: Friend) {
        api.removeFriend(friend.friendshipId)
        refreshFriends()
    }

    private fun PlaylistDto.toModel() = Playlist(
        id = playlistId,
        name = name,
        songs = emptyList(),
        isSharedWithFriends = visibility != VisibilityDto.PRIVATE,
        songCount = itemCount,
        isMine = ownerId == myId,
    )
}

fun SongDto.toModel() = Song(songId, title, artist, (durationMs / 1000).toInt())

/**
 * The server stores what applies now, as several settings. The default level is only known to the phone, which uses it
 * when the user starts sharing again.
 */
class ServerPrivacyRepository(private val api: CloudApi, private val store: KeyValueStore) : PrivacyRepository {
    private val _settings = MutableStateFlow(PrivacySettings(PrivacyLevel.PRIVATE))
    override val settings = _settings.asStateFlow()
    private var defaultLevelKey = ""

    fun onSignedIn(me: MeDto) {
        defaultLevelKey = "default-privacy-${me.profile.userId}"
        val current = me.settings.toLevel()
        val default = store.get(defaultLevelKey)?.let { name -> PrivacyLevel.entries.find { it.name == name } }
        _settings.value = PrivacySettings(
            defaultLevel = default ?: current,
            currentLevel = current,
            neighboursCanAdd = me.settings.queuePolicy == QueuePolicyDto.PARTICIPANTS,
        )
    }

    override suspend fun setDefaultLevel(level: PrivacyLevel) {
        apply(level)
        store.set(defaultLevelKey, level.name)
        _settings.update { it.copy(defaultLevel = level) }
    }

    override suspend fun setSharing(isSharing: Boolean) = apply(settings.value.levelWhen(isSharing))

    override suspend fun setNeighboursCanAdd(allowed: Boolean) {
        val policy = if (allowed) QueuePolicyDto.PARTICIPANTS else QueuePolicyDto.HOST_ONLY
        val saved = api.updateSettings(SettingsPatchDto(queuePolicy = policy))
        _settings.update { it.copy(neighboursCanAdd = saved.queuePolicy == QueuePolicyDto.PARTICIPANTS) }
    }

    /** Positions are not sent to a server yet, so there is nothing to hide. */
    override fun setHidesNearHome(hides: Boolean) = _settings.update { it.copy(hidesNearHome = hides) }

    private suspend fun apply(level: PrivacyLevel) {
        val saved = api.updateSettings(level.toSettings())
        _settings.update { it.copy(currentLevel = saved.toLevel()) }
    }
}

/** "Private" keeps the profile visible to friends: hiding it would remove the user from their friends' lists. */
internal fun PrivacyLevel.toSettings() = when (this) {
    PrivacyLevel.EVERYONE -> SettingsPatchDto(true, VisibilityDto.PUBLIC, JamVisibilityDto.NEARBY_PUBLIC, null, true)
    PrivacyLevel.FRIENDS ->
        SettingsPatchDto(false, VisibilityDto.FRIENDS_ONLY, JamVisibilityDto.FRIENDS_ONLY, null, true)
    PrivacyLevel.PRIVATE -> SettingsPatchDto(false, VisibilityDto.FRIENDS_ONLY, JamVisibilityDto.PRIVATE, null, false)
}

internal fun SettingsDto.toLevel() = when {
    !shareListeningWithFriends || profileVisibility == VisibilityDto.PRIVATE -> PrivacyLevel.PRIVATE
    discoveryEnabled && profileVisibility == VisibilityDto.PUBLIC -> PrivacyLevel.EVERYONE
    else -> PrivacyLevel.FRIENDS
}

/**
 * Tells the server what is playing, on every change and every 30 s while playing, until cancelled. The server forgets
 * it after 75 s without news, so a failed report only needs to wait for the next one.
 */
suspend fun reportListening(api: CloudApi, player: PlayerRepository): Unit = player.state.changes().collectLatest {
    // Someone skipping through songs would otherwise cause a request for each.
    delay(SETTLE_MS)
    while (true) {
        val state = player.state.value
        try {
            api.reportListening(
                ListeningInputDto(
                    songId = state.current.id,
                    state = if (state.isPlaying) ListeningStateDto.PLAYING else ListeningStateDto.PAUSED,
                    positionMs = state.positionSeconds * 1000L,
                ),
            )
        } catch (_: ApiException) {
            // The next report replaces this one.
        }
        if (!state.isPlaying) break
        delay(LISTENING_HEARTBEAT_MS)
    }
}

/** Leaves out the position moving forward by itself. */
private fun Flow<PlayerState>.changes(): Flow<Unit> = flow {
    var last: PlayerState? = null
    collect { state ->
        val old = last
        last = state
        if (state.queue.isEmpty()) return@collect
        val isSamePlayback = old != null && old.queue == state.queue && old.index == state.index &&
            old.isPlaying == state.isPlaying && state.positionSeconds - old.positionSeconds in 0..NORMAL_STEP_SECONDS
        if (!isSamePlayback) emit(Unit)
    }
}
