package com.jamvello.data

import com.jamvello.data.remote.ApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update

/** Sample content from the mockup, used when no server is set. */
object SampleData {
    val mareaBassa = Song("marea-bassa", "Marea bassa", "Nilo Farina", 226)
    val tetti = Song("tetti", "Tetti", "Ada Conti", 198)
    val glasshouse = Song("glasshouse", "Glasshouse", "Paper Ferns", 241)
    val slowTram = Song("slow-tram", "Slow tram", "Linea 19", 312)
    val nottePiena = Song("notte-piena", "Notte piena", "Mara Vento", 205)
    val salt = Song("salt", "Salt", "Low Tide Club", 187)
    val songs = listOf(mareaBassa, tetti, glasshouse, slowTram, nottePiena, salt)

    val neighbours = listOf(
        Neighbour("davide", "Davide", 54, tetti, startedMinutesAgo = 3),
        Neighbour("giulia", "Giulia", 41, mareaBassa, startedMinutesAgo = 1),
        Neighbour("amina", "Amina", 29, glasshouse, startedMinutesAgo = 2),
        Neighbour("sara", "Sara", 34, slowTram, startedMinutesAgo = 4),
        Neighbour("teo", "Teo", 30, slowTram, startedMinutesAgo = 4),
        Neighbour("luca", "Luca", 34, nottePiena, startedMinutesAgo = 2),
    )

    val districts = listOf(
        District("San Lorenzo", "You are here", "Loud with indie and afrobeat.", 6, glasshouse),
        District("Pigneto", "1.5 km south-east", "Dub and trip hop until late.", 23, slowTram),
        District("Testaccio", "3.5 km south-west", "Mostly Roman songwriters.", 41, tetti),
        District("Ostia", "25 km south-west", "Slow summer records.", 12, mareaBassa),
    )

    val playlists = listOf(
        Playlist("low-tide", "Low tide", listOf(mareaBassa, salt, nottePiena), isSharedWithFriends = true),
        Playlist("last-tram", "Last tram home", listOf(slowTram, nottePiena, tetti, glasshouse), isSharedWithFriends = true),
        Playlist("rooftops", "Rooftops", listOf(tetti, mareaBassa)),
        Playlist("greenhouse", "Greenhouse", listOf(glasshouse, salt, slowTram)),
        Playlist("night-study", "Night study", listOf(nottePiena, glasshouse, salt, mareaBassa)),
        Playlist("salt-water", "Salt water", listOf(salt, mareaBassa)),
        Playlist("sunday", "Slow Sunday", listOf(mareaBassa, slowTram, tetti)),
        Playlist("walking", "Walking to Sapienza", emptyList()),
    )

    val player = PlayerState(
        queue = listOf(
            QueuedSong(mareaBassa),
            QueuedSong(tetti, addedBy = "Teo"),
            QueuedSong(salt, addedBy = "Sara"),
            QueuedSong(glasshouse),
        ),
        positionSeconds = 94,
        listeners = listOf("Sara", "Teo"),
    )

    val friends = listOf(
        Friend(
            "amina", "Amina", glasshouse, 29,
            sharedPlaylists = listOf(Playlist("amina-plants", "Music for plants", listOf(glasshouse, salt))),
        ),
        Friend(
            "sara", "Sara", slowTram, 34,
            sharedPlaylists = listOf(
                Playlist("sara-line-19", "Line 19", listOf(slowTram, tetti, nottePiena)),
                Playlist("sara-after-class", "After class", listOf(mareaBassa, glasshouse)),
            ),
        ),
        Friend("giulia", "Giulia", mareaBassa, 41),
        Friend(
            "bianca", "Bianca", salt,
            sharedPlaylists = listOf(Playlist("bianca-dots", "Dots", listOf(salt, slowTram, mareaBassa))),
        ),
        Friend("carlo", "Carlo", nottePiena),
        Friend("dario", "Dario", tetti),
        Friend("emma", "Emma", hidesMusic = true),
        Friend("fabio", "Fabio"),
        Friend("irene", "Irene"),
        Friend("marta", "Marta", hidesMusic = true),
        Friend("nico", "Nico"),
        Friend("paola", "Paola"),
        Friend("rocco", "Rocco"),
        Friend("viola", "Viola"),
    )
}

/** Accepts any filled-in form. Nothing is sent or stored. */
class FakeAuthRepository : AuthRepository {
    override suspend fun logIn(email: String, password: String) = true
    override suspend fun createProfile(username: String, displayName: String) = Unit
    override suspend fun logOut() = Unit
}

class FakeMusicRepository : MusicRepository {
    override val userName = "Elena Ricci"
    override val districtName = "San Lorenzo"
    override val hasLocationFeatures = true
    override val neighbours = flowOf(SampleData.neighbours)
    override val districts = flowOf(SampleData.districts)

    private val _playlists = MutableStateFlow(Load.Ready(SampleData.playlists))
    override val playlists: StateFlow<Load<List<Playlist>>> = _playlists.asStateFlow()
    private val _friends = MutableStateFlow(
        Load.Ready(FriendList(SampleData.friends, listOf(FriendRequest("request-leo", "Leo", "leo")))),
    )
    override val friends: StateFlow<Load<FriendList>> = _friends.asStateFlow()
    private val _savedSongIds = MutableStateFlow(emptySet<String>())
    override val savedSongIds = _savedSongIds.asStateFlow()
    private var createdPlaylists = 0

    override suspend fun refreshPlaylists() = Unit
    override suspend fun refreshFriends() = Unit

    override suspend fun searchSongs(query: String) = SampleData.songs.filter {
        it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
    }

    override suspend fun playlist(id: String): Playlist {
        val shared = _friends.value.value.friends.flatMap { it.sharedPlaylists.orEmpty() }
        return _playlists.value.value.find { it.id == id }
            ?: shared.find { it.id == id }?.copy(isMine = false)
            ?: throw ApiException("NOT_FOUND", message = "Playlist not found")
    }

    override suspend fun createPlaylist(name: String) =
        changePlaylists { listOf(Playlist("new-${createdPlaylists++}", name, emptyList())) + it }

    override suspend fun deletePlaylist(id: String) = changePlaylists { all -> all.filter { it.id != id } }

    override suspend fun addSong(playlistId: String, song: Song) = changeSongs(playlistId) { it + song }

    override suspend fun removeSong(playlist: Playlist, index: Int) =
        changeSongs(playlist.id) { songs -> songs.filterIndexed { i, _ -> i != index } }

    override suspend fun setSaved(song: Song, isSaved: Boolean) =
        _savedSongIds.update { if (isSaved) it + song.id else it - song.id }

    override suspend fun answerRequest(request: FriendRequest, accept: Boolean) = changeFriends { list ->
        val accepted = if (accept) listOf(Friend(request.friendshipId, request.name)) else emptyList()
        FriendList(list.friends + accepted, list.requests - request)
    }

    override suspend fun removeFriend(friend: Friend) = changeFriends { it.copy(friends = it.friends - friend) }

    private fun changePlaylists(change: (List<Playlist>) -> List<Playlist>) =
        _playlists.update { Load.Ready(change(it.value)) }

    private fun changeSongs(playlistId: String, change: (List<Song>) -> List<Song>) = changePlaylists { all ->
        all.map {
            if (it.id != playlistId) return@map it
            val songs = change(it.songs)
            it.copy(songs = songs, songCount = songs.size)
        }
    }

    private fun changeFriends(change: (FriendList) -> FriendList) = _friends.update { Load.Ready(change(it.value)) }
}

/** Holds the player's state only: no audio is played, so the position does not advance. */
class SilentPlayerRepository(initialState: PlayerState = PlayerState()) : PlayerRepository {
    private val _state = MutableStateFlow(initialState)
    override val state = _state.asStateFlow()

    override fun play(songs: List<Song>, startIndex: Int) = _state.update { it.playing(songs, startIndex) }
    override fun playFromQueue(index: Int) = _state.update { it.jumpedTo(index) }
    override fun togglePlaying() = _state.update { it.copy(isPlaying = !it.isPlaying) }
    override fun next() = playFromQueue(state.value.index + 1)
    override fun previous() =
        if (state.value.shouldRestartOnPrevious) seekTo(0) else playFromQueue(state.value.index - 1)

    override fun seekTo(positionSeconds: Int) = _state.update {
        it.copy(positionSeconds = positionSeconds.coerceIn(0, it.current.durationSeconds))
    }

    override fun close() = Unit
}

class FakePrivacyRepository : PrivacyRepository {
    private val _settings = MutableStateFlow(PrivacySettings())
    override val settings = _settings.asStateFlow()

    override suspend fun setDefaultLevel(level: PrivacyLevel) =
        _settings.update { it.copy(defaultLevel = level, currentLevel = level) }

    override suspend fun setSharing(isSharing: Boolean) = _settings.update {
        it.copy(currentLevel = it.levelWhen(isSharing))
    }

    override suspend fun setNeighboursCanAdd(allowed: Boolean) =
        _settings.update { it.copy(neighboursCanAdd = allowed) }

    override fun setHidesNearHome(hides: Boolean) = _settings.update { it.copy(hidesNearHome = hides) }
}
