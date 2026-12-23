package com.jamvello.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface MusicRepository {
    val userName: String
    val districtName: String
    val neighbours: Flow<List<Neighbour>>
    val districts: Flow<List<District>>
    val playlists: Flow<List<Playlist>>
    val friends: Flow<List<Friend>>
    val songs: List<Song>
}

interface PlayerRepository {
    val state: StateFlow<PlayerState>
    fun play(songs: List<Song>, startIndex: Int = 0)
    fun playFromQueue(index: Int)
    fun togglePlaying()
    fun next()
    fun previous()
    fun seekTo(positionSeconds: Int)
    fun toggleSaved()
    fun setNeighboursCanAdd(allowed: Boolean)
}

interface PrivacyRepository {
    val settings: StateFlow<PrivacySettings>
    fun setDefaultLevel(level: PrivacyLevel)
    fun setSharing(isSharing: Boolean)
    fun setHidesNearHome(hides: Boolean)
}
