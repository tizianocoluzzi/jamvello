package com.jamvello.data

data class Song(val id: String, val title: String, val artist: String, val durationSeconds: Int)

/** Someone close by who is playing music. */
data class Neighbour(
    val id: String,
    val name: String,
    val distanceMeters: Int,
    val song: Song,
    val startedMinutesAgo: Int,
)

data class District(
    val name: String,
    val whereabouts: String,
    val sound: String,
    val peoplePlaying: Int,
    val topSong: Song,
)

data class Playlist(
    val id: String,
    val name: String,
    val songs: List<Song>,
    val isSharedWithFriends: Boolean = false,
)

data class Friend(
    val id: String,
    val name: String,
    /** Null when the friend is not playing anything. */
    val song: Song? = null,
    /** Null when the friend is out of earshot. */
    val distanceMeters: Int? = null,
    val hidesMusic: Boolean = false,
    val sharedPlaylists: List<Playlist> = emptyList(),
)

data class QueuedSong(val song: Song, val addedBy: String? = null)

data class PlayerState(
    val queue: List<QueuedSong>,
    val index: Int = 0,
    val positionSeconds: Int = 0,
    val isPlaying: Boolean = true,
    val listeners: List<String> = emptyList(),
    val neighboursCanAdd: Boolean = true,
    val savedSongIds: Set<String> = emptySet(),
) {
    val current: Song get() = queue[index].song
    val next: QueuedSong? get() = queue.getOrNull(index + 1)
}

enum class PrivacyLevel { EVERYONE, FRIENDS, PRIVATE }

data class PrivacySettings(
    /** Used whenever the user starts sharing. */
    val defaultLevel: PrivacyLevel = PrivacyLevel.EVERYONE,
    /** Who can see the user right now. */
    val currentLevel: PrivacyLevel = defaultLevel,
    val hidesNearHome: Boolean = true,
) {
    val isSharing: Boolean get() = currentLevel != PrivacyLevel.PRIVATE
}
