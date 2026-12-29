package com.jamvello.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Suspending functions throw [com.jamvello.data.remote.ApiException] when the server refuses or can't be reached. */
interface AuthRepository {
    /** False when the account exists but has no profile yet. */
    suspend fun logIn(email: String, password: String): Boolean
    suspend fun createProfile(username: String, displayName: String)
    suspend fun logOut()
}

interface MusicRepository {
    val userName: String
    val districtName: String

    /** Whether nearby people, distances, districts and places are known. The Cloud API alone does not have them. */
    val hasLocationFeatures: Boolean
    val neighbours: Flow<List<Neighbour>>
    val districts: Flow<List<District>>
    val playlists: StateFlow<Load<List<Playlist>>>
    val friends: StateFlow<Load<FriendList>>
    val savedSongIds: StateFlow<Set<String>>

    suspend fun refreshPlaylists()
    suspend fun refreshFriends()

    /** Everything when [query] is blank. */
    suspend fun searchSongs(query: String): List<Song>

    suspend fun playlist(id: String): Playlist
    suspend fun createPlaylist(name: String)
    suspend fun deletePlaylist(id: String)
    suspend fun addSong(playlistId: String, song: Song)

    /** Removes by position, because a playlist can hold the same song twice. */
    suspend fun removeSong(playlist: Playlist, index: Int)
    suspend fun setSaved(song: Song, isSaved: Boolean)

    suspend fun answerRequest(request: FriendRequest, accept: Boolean)
    suspend fun removeFriend(friend: Friend)
}

interface PlayerRepository {
    val state: StateFlow<PlayerState>
    fun play(songs: List<Song>, startIndex: Int = 0)
    fun playFromQueue(index: Int)
    fun togglePlaying()
    fun next()

    /** Restarts the song, or goes to the one before when it has just started. */
    fun previous()
    fun seekTo(positionSeconds: Int)

    /** Stops for good. */
    fun close()
}

interface PrivacyRepository {
    val settings: StateFlow<PrivacySettings>
    suspend fun setDefaultLevel(level: PrivacyLevel)
    suspend fun setSharing(isSharing: Boolean)
    suspend fun setNeighboursCanAdd(allowed: Boolean)
    fun setHidesNearHome(hides: Boolean)
}
