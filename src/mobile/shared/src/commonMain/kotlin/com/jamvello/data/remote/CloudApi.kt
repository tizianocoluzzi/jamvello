package com.jamvello.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpMethod.Companion.Delete
import io.ktor.http.HttpMethod.Companion.Get
import io.ktor.http.HttpMethod.Companion.Patch
import io.ktor.http.HttpMethod.Companion.Post
import io.ktor.http.HttpMethod.Companion.Put
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

val ApiJson = Json { ignoreUnknownKeys = true }

private const val PAGE_SIZE = 100
private const val MAX_PAGES = 10
private val RETRY_WAITS_MS = listOf(500L, 1_500L)

/**
 * Requests to the Cloud API. Every function throws [ApiException] when it fails.
 *
 * GET, PUT and DELETE are repeated after temporary failures. POST and PATCH are not: repeating them could add the
 * same song twice.
 */
class CloudApi(val address: ServerAddress, engine: HttpClientEngine? = null) {
    /** Sent with every request once the user has signed in. */
    var token: String? = null

    private val client = if (engine == null) HttpClient { configure() } else HttpClient(engine) { configure() }

    private fun io.ktor.client.HttpClientConfig<*>.configure() {
        install(ContentNegotiation) { json(ApiJson) }
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 10_000
        }
    }

    fun close() = client.close()

    suspend fun health(): HealthDto = execute(Get, listOf("healthz")).read()

    // Profile
    suspend fun me(): MeDto = get("users", "me")
    suspend fun createProfile(profile: ProfileCreateDto): MeDto = send(Put, "users", "me", body = profile)

    /** [changes] holds only the edited keys; null clears `status`. */
    suspend fun updateProfile(changes: JsonObject): MeDto = send(Patch, "users", "me", body = changes)
    suspend fun profile(userId: String): ProfileViewDto = get("users", userId)
    suspend fun settings(): SettingsDto = get("users", "me", "settings")
    suspend fun updateSettings(changes: SettingsPatchDto): SettingsDto =
        send(Patch, "users", "me", "settings", body = changes)

    suspend fun reportListening(listening: ListeningInputDto): NowListeningDto =
        send(Put, "users", "me", "listening", body = listening)

    suspend fun clearListening() = delete("users", "me", "listening")

    // Catalog
    suspend fun songs(query: String? = null, genre: String? = null): List<SongDto> =
        allPages { page("songs", cursor = it, "q" to query, "genre" to genre) }

    suspend fun song(songId: String): SongDto = get("songs", songId)
    suspend fun playback(songId: String, edgeId: String? = null): PlaybackGrantDto =
        execute(Get, api("songs", songId, "playback")) { parameter("edge_id", edgeId) }.read()

    suspend fun albums(query: String? = null): List<AlbumSummaryDto> =
        allPages { page("albums", cursor = it, "q" to query) }

    suspend fun album(albumId: String): AlbumDetailDto = get("albums", albumId)
    suspend fun artists(query: String? = null): List<ArtistDto> =
        allPages { page("artists", cursor = it, "q" to query) }

    suspend fun artist(artistId: String): ArtistDto = get("artists", artistId)
    suspend fun artistAlbums(artistId: String): List<AlbumSummaryDto> =
        allPages { page("artists/$artistId/albums", cursor = it) }

    suspend fun artistSongs(artistId: String): List<SongDto> =
        allPages { page("artists/$artistId/songs", cursor = it) }

    // Playlists
    suspend fun playlists(): List<PlaylistDto> = allPages { page("playlists", cursor = it) }
    suspend fun createPlaylist(playlist: PlaylistCreateDto): PlaylistDetailDto =
        send(Post, "playlists", body = playlist)

    suspend fun playlist(playlistId: String): PlaylistDetailDto = get("playlists", playlistId)

    /** [changes] holds only the edited keys; null clears `description`. */
    suspend fun updatePlaylist(playlistId: String, changes: JsonObject): PlaylistDetailDto =
        send(Patch, "playlists", playlistId, body = changes)

    suspend fun deletePlaylist(playlistId: String) = delete("playlists", playlistId)
    suspend fun addSong(playlistId: String, songId: String): PlaylistItemDto =
        send(Post, "playlists", playlistId, "items", body = AddSongDto(songId))

    suspend fun removeItem(playlistId: String, itemId: String) = delete("playlists", playlistId, "items", itemId)

    // Friends
    suspend fun friends(status: FriendshipStatusDto = FriendshipStatusDto.ACCEPTED): List<FriendViewDto> =
        allPages { page("friends", cursor = it, "status" to status.name) }

    /** Also returns an earlier request to the same person, so check its status. */
    suspend fun requestFriend(userId: String): FriendshipDto =
        send(Post, "friends", "requests", body = FriendRequestDto(userId))

    suspend fun answerFriendRequest(friendshipId: String, status: FriendshipStatusDto): FriendshipDto =
        send(Patch, "friends", "requests", friendshipId, body = FriendDecisionDto(status))

    suspend fun removeFriend(friendshipId: String) = delete("friends", friendshipId)

    // Routing to the Edge
    suspend fun discoverEdge(request: EdgeDiscoverDto): EdgeAssignmentDto =
        send(Post, "edge", "discover", body = request)

    suspend fun jamRoute(jamId: String): RoomRouteDto = get("jams", jamId, "route")

    private fun api(vararg path: String) = listOf("api", "v1") + path

    private suspend inline fun <reified T> get(vararg path: String): T = execute(Get, api(*path)).read()

    private suspend inline fun <reified B : Any, reified T> send(
        method: HttpMethod,
        vararg path: String,
        body: B,
    ): T = execute(method, api(*path)) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }.read()

    private suspend fun delete(vararg path: String) {
        try {
            execute(Delete, api(*path))
        } catch (e: ApiException) {
            // Already gone, possibly because an earlier attempt worked but its answer was lost.
            if (e.code != "NOT_FOUND") throw e
        }
    }

    private suspend inline fun <reified T> page(
        path: String,
        cursor: String?,
        vararg filters: Pair<String, String?>,
    ): PageDto<T> = execute(Get, api(*path.split('/').toTypedArray())) {
        filters.forEach { (name, value) -> parameter(name, value) }
        parameter("limit", PAGE_SIZE)
        parameter("cursor", cursor)
    }.read()

    private suspend inline fun <T> allPages(load: (cursor: String?) -> PageDto<T>): List<T> {
        val items = mutableListOf<T>()
        var cursor: String? = null
        repeat(MAX_PAGES) {
            val page = load(cursor)
            items += page.items
            cursor = page.nextCursor ?: return items
        }
        return items
    }

    private suspend inline fun <reified T> HttpResponse.read(): T = translatingErrors { body<T>() }

    private suspend fun execute(
        method: HttpMethod,
        path: List<String>,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse {
        val waits = if (method == Post || method == Patch) emptyList() else RETRY_WAITS_MS
        for (wait in waits) {
            try {
                return executeOnce(method, path, configure)
            } catch (e: ApiException) {
                if (!e.isTemporary) throw e
                delay(wait)
            }
        }
        return executeOnce(method, path, configure)
    }

    private suspend fun executeOnce(
        method: HttpMethod,
        path: List<String>,
        configure: HttpRequestBuilder.() -> Unit,
    ): HttpResponse = translatingErrors {
        val response = client.request {
            this.method = method
            url {
                takeFrom(address.toString())
                appendPathSegments(path, encodeSlash = true)
            }
            token?.let { bearerAuth(it) }
            configure()
        }
        if (!response.status.isSuccess()) {
            val error = response.body<ErrorDto>().error
            throw ApiException(error.code, response.status.value, error.message)
        }
        response
    }
}

private inline fun <T> translatingErrors(block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    throw e
} catch (e: IOException) {
    throw ApiException(ApiException.NETWORK, message = e.message ?: "Network error", cause = e)
} catch (e: Exception) {
    // Not JSON, or not the JSON we expect: probably another program is listening at this address.
    throw ApiException(ApiException.BAD_RESPONSE, message = e.message ?: "Unexpected answer", cause = e)
}
