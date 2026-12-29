package com.jamvello.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The models of the JamVello Cloud API v1.0, described in Docs/api.md. */
@Serializable
data class PageDto<T>(val items: List<T>, @SerialName("next_cursor") val nextCursor: String?)

@Serializable
data class ErrorDto(val error: Detail) {
    @Serializable
    data class Detail(val code: String, val message: String, @SerialName("request_id") val requestId: String)
}

@Serializable
data class HealthDto(val status: String)

enum class VisibilityDto { PRIVATE, PUBLIC, FRIENDS_ONLY }
enum class JamVisibilityDto { PRIVATE, NEARBY_PUBLIC, FRIENDS_ONLY, GLOBAL_PUBLIC }
enum class QueuePolicyDto { HOST_ONLY, PARTICIPANTS }
enum class ListeningStateDto { PLAYING, PAUSED }
enum class FriendshipStatusDto { PENDING, ACCEPTED, DECLINED }
enum class RelationshipDto { SELF, FRIEND, PENDING_INCOMING, PENDING_OUTGOING, NONE }

@Serializable
data class UserDto(
    @SerialName("user_id") val userId: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String?,
    val status: String?,
)

@Serializable
data class SettingsDto(
    @SerialName("discovery_enabled") val discoveryEnabled: Boolean,
    @SerialName("profile_visibility") val profileVisibility: VisibilityDto,
    @SerialName("default_jam_visibility") val defaultJamVisibility: JamVisibilityDto,
    @SerialName("queue_policy") val queuePolicy: QueuePolicyDto,
    @SerialName("share_listening_with_friends") val shareListeningWithFriends: Boolean,
    @SerialName("collect_listening_statistics") val collectListeningStatistics: Boolean,
)

/** Only the values that are set are sent. */
@Serializable
data class SettingsPatchDto(
    @SerialName("discovery_enabled") val discoveryEnabled: Boolean? = null,
    @SerialName("profile_visibility") val profileVisibility: VisibilityDto? = null,
    @SerialName("default_jam_visibility") val defaultJamVisibility: JamVisibilityDto? = null,
    @SerialName("queue_policy") val queuePolicy: QueuePolicyDto? = null,
    @SerialName("share_listening_with_friends") val shareListeningWithFriends: Boolean? = null,
    @SerialName("collect_listening_statistics") val collectListeningStatistics: Boolean? = null,
)

@Serializable
data class ProfileCreateDto(val username: String, @SerialName("display_name") val displayName: String)

@Serializable
data class SongDto(
    @SerialName("song_id") val songId: String,
    val title: String,
    @SerialName("artist_id") val artistId: String,
    val artist: String,
    @SerialName("album_id") val albumId: String?,
    val album: String?,
    val genres: List<String>,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("album_cover_url") val albumCoverUrl: String?,
)

@Serializable
data class AlbumSummaryDto(
    @SerialName("album_id") val albumId: String,
    val title: String,
    @SerialName("artist_id") val artistId: String,
    val artist: String,
    @SerialName("cover_url") val coverUrl: String?,
    @SerialName("song_count") val songCount: Int,
)

@Serializable
data class AlbumDetailDto(val album: AlbumSummaryDto, val songs: List<SongDto>)

@Serializable
data class ArtistDto(
    @SerialName("artist_id") val artistId: String,
    val name: String,
    @SerialName("image_url") val imageUrl: String?,
)

@Serializable
data class PlaybackGrantDto(
    @SerialName("song_id") val songId: String,
    @SerialName("asset_version") val assetVersion: String,
    val protocol: String,
    val source: String,
    val url: String,
    @SerialName("fallback_url") val fallbackUrl: String?,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("mime_type") val mimeType: String,
    val codec: String,
    @SerialName("content_length") val contentLength: Long,
    @SerialName("range_supported") val rangeSupported: Boolean,
)

@Serializable
data class ListeningInputDto(
    @SerialName("song_id") val songId: String,
    val state: ListeningStateDto,
    @SerialName("position_ms") val positionMs: Long,
)

@Serializable
data class NowListeningDto(
    val song: SongDto,
    val state: ListeningStateDto,
    @SerialName("position_ms") val positionMs: Long,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class UserStatsDto(
    @SerialName("window_days") val windowDays: Int,
    @SerialName("listening_ms") val listeningMs: Long,
    @SerialName("play_count") val playCount: Int,
    @SerialName("unique_songs") val uniqueSongs: Int,
)

@Serializable
data class FriendshipDto(
    @SerialName("friendship_id") val friendshipId: String,
    @SerialName("requester_id") val requesterId: String,
    @SerialName("recipient_id") val recipientId: String,
    val status: FriendshipStatusDto,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class FriendViewDto(
    val friendship: FriendshipDto,
    val profile: UserDto,
    @SerialName("currently_listening") val currentlyListening: NowListeningDto?,
)

@Serializable
data class FriendRequestDto(@SerialName("target_user_id") val targetUserId: String)

@Serializable
data class FriendDecisionDto(val status: FriendshipStatusDto)

@Serializable
data class MeDto(
    val profile: UserDto,
    val settings: SettingsDto,
    @SerialName("currently_listening") val currentlyListening: NowListeningDto?,
    val statistics: UserStatsDto?,
    val friends: PageDto<FriendViewDto>,
)

@Serializable
data class ProfileViewDto(
    val profile: UserDto,
    val relationship: RelationshipDto,
    @SerialName("currently_listening") val currentlyListening: NowListeningDto?,
)

@Serializable
data class PlaylistDto(
    @SerialName("playlist_id") val playlistId: String,
    @SerialName("owner_id") val ownerId: String,
    val name: String,
    val description: String?,
    val visibility: VisibilityDto,
    @SerialName("item_count") val itemCount: Int,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class PlaylistItemDto(@SerialName("item_id") val itemId: String, val song: SongDto, val position: Int)

@Serializable
data class PlaylistDetailDto(val playlist: PlaylistDto, val items: List<PlaylistItemDto>)

@Serializable
data class PlaylistCreateDto(
    val name: String,
    val description: String? = null,
    val visibility: VisibilityDto? = null,
)

@Serializable
data class AddSongDto(@SerialName("song_id") val songId: String)

@Serializable
data class EdgeDiscoverDto(val region: String? = null, val lat: Double? = null, val lon: Double? = null)

@Serializable
data class EdgeAssignmentDto(
    @SerialName("edge_id") val edgeId: String?,
    @SerialName("edge_url") val edgeUrl: String?,
    @SerialName("fallback_url") val fallbackUrl: String,
    @SerialName("expires_at") val expiresAt: String,
)

@Serializable
data class RoomRouteDto(
    @SerialName("jam_id") val jamId: String,
    @SerialName("service_url") val serviceUrl: String,
    @SerialName("fallback_url") val fallbackUrl: String,
    val epoch: Int,
    @SerialName("expires_at") val expiresAt: String,
)
