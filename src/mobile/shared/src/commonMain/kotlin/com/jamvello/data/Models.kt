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
    /** Empty in lists that only know [songCount]. */
    val songs: List<Song>,
    val isSharedWithFriends: Boolean = false,
    val songCount: Int = songs.size,
    /** False for a friend's playlist, which can only be played. */
    val isMine: Boolean = true,
    /** The server's name for each entry of [songs]. */
    val itemIds: List<String> = emptyList(),
)

data class Friend(
    val id: String,
    val name: String,
    /** Null when the friend is not playing anything, or not sharing it. */
    val song: Song? = null,
    /** Null when the friend is out of earshot. */
    val distanceMeters: Int? = null,
    val hidesMusic: Boolean = false,
    /** Null when the server can't list them. */
    val sharedPlaylists: List<Playlist>? = emptyList(),
    val friendshipId: String = id,
)

/** Someone who asked to become a friend. */
data class FriendRequest(val friendshipId: String, val name: String, val username: String)

data class FriendList(val friends: List<Friend>, val requests: List<FriendRequest> = emptyList())

data class QueuedSong(val song: Song, val addedBy: String? = null)

data class PlayerState(
    /** Empty until something is played. */
    val queue: List<QueuedSong> = emptyList(),
    val index: Int = 0,
    val positionSeconds: Int = 0,
    val isPlaying: Boolean = true,
    val listeners: List<String> = emptyList(),
) {
    val current: Song get() = queue[index].song
    val next: QueuedSong? get() = queue.getOrNull(index + 1)

    /** Otherwise "previous" goes to the song before. */
    val shouldRestartOnPrevious: Boolean get() = positionSeconds > 3 || index == 0
}

/** Keeps the queue and position when the only song asked for is already the current one. */
fun PlayerState.playing(songs: List<Song>, startIndex: Int): PlayerState {
    val isAlreadyCurrent = songs.size == 1 && songs[0] == queue.getOrNull(index)?.song
    return when {
        isAlreadyCurrent -> copy(isPlaying = true)
        startIndex !in songs.indices -> this
        else -> copy(queue = songs.map(::QueuedSong), index = startIndex, positionSeconds = 0, isPlaying = true)
    }
}

/** The same state when [newIndex] is already playing, or isn't in the queue. */
fun PlayerState.jumpedTo(newIndex: Int): PlayerState =
    if (newIndex !in queue.indices || newIndex == index) this
    else copy(index = newIndex, positionSeconds = 0, isPlaying = true)

enum class PrivacyLevel { EVERYONE, FRIENDS, PRIVATE }

data class PrivacySettings(
    /** Used whenever the user starts sharing. */
    val defaultLevel: PrivacyLevel = PrivacyLevel.EVERYONE,
    /** Who can see the user right now. */
    val currentLevel: PrivacyLevel = defaultLevel,
    val hidesNearHome: Boolean = true,
    val neighboursCanAdd: Boolean = true,
) {
    val isSharing: Boolean get() = currentLevel != PrivacyLevel.PRIVATE

    /** Starting to share uses the default level, or friends only when the default is private. */
    fun levelWhen(isSharing: Boolean): PrivacyLevel = when {
        !isSharing -> PrivacyLevel.PRIVATE
        defaultLevel == PrivacyLevel.PRIVATE -> PrivacyLevel.FRIENDS
        else -> defaultLevel
    }
}
