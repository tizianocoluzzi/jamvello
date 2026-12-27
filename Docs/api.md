# JamVello API v1.0, as used by the mobile app

What the app calls, what comes back, and what works today. The work to connect the app is in [api_integration_plan.md](api_integration_plan.md).

**Sources**
- [Team notes, 23 December 2026](../src/notes/JamVello_Team_Project_Summary.pdf), pages 2 to 15: the agreed proposal, covering Cloud and Edge.
- [openapi.json](../src/backend/openapi.json) and the [backend README](../src/backend/README.md): what the Cloud service really does. If they disagree with this file, they win.

The team still has to approve the contract before it is frozen.

## 1. Services

| Service | Owner | Handles | State on 25 December 2026 |
|---|---|---|---|
| Cloud API | Chrision | Profiles, settings, catalog, playlists, friends, playback permission, routing | In `src/backend`, runs locally |
| Edge, or its Cloud fallback | Aldo | Presence, nearby people, Jams, WebSocket | Not in the repository |
| Media (Google Cloud Storage or Edge cache) | Chrision, Aldo | Audio bytes | Needs a bucket and registered tracks |
| Firebase | Chrision | Sign-in | Needs a project |

The app gets the Edge address from the Cloud (`POST /edge/discover`). It must not be hard-coded.

**State labels used below**
- **Works**: in the backend. The calls marked ✓ were also tried on a local copy on 25 December 2026.
- **Needs setup**: in the backend, but returns 503 until it is configured.
- **Not built**: only in the notes.

## 2. Common rules

- Base path `/api/v1`. HTTPS, except local development. JSON in `snake_case`.
- Every product request carries `Authorization: Bearer <Firebase ID token>`. With `AUTH_MODE=dev` the backend accepts only `dev-chrision`, `dev-tiziano` and `dev-aldo`.
- Success returns the resource itself, with no wrapper. `204` has no body.
- IDs are opaque strings. Times are ISO 8601 in UTC. Durations and positions are integer **milliseconds**.
- Response keys are always present; `| null` means the value can be null. Ignore keys you do not know.
- Requests with unknown keys are rejected with 422.
- `PATCH` sends only the changed fields, at least one. `null` is allowed only to clear `status`, `avatar_key` and a playlist's `description`.
- Lists return `Page<T> = {items: T[], next_cursor: string | null}`. Query: `cursor`, `limit` (default 20, maximum 100). Keep the same filters while following a cursor. Order is by ID, so the app sorts for display.

### Errors

```json
{"error": {"code": "NOT_FOUND", "message": "Resource not found", "request_id": "b63bdcf6-..."}}
```

Decide by `code`, not by `message`. Log `request_id`; it matches the `X-Request-ID` header and helps find the request on the server.

| Status | Codes in the backend | What the app does |
|---|---|---|
| 400 | `MALFORMED_JSON` | Bug in the app: log it |
| 401 | `UNAUTHENTICATED` | Refresh the token, retry once, then go to Login |
| 403 | `FORBIDDEN`, `DISCOVERY_DISABLED`, `PROFILE_NOT_VISIBLE`, `PLAYBACK_FORBIDDEN` | Explain what is not allowed; do not retry |
| 404 | `NOT_FOUND`, `TRACK_UNAVAILABLE` | Show as unavailable. A hidden profile looks the same as a missing one |
| 404 | `PROFILE_REQUIRED` | Open profile creation |
| 404 | `HTTP_ERROR` | The endpoint does not exist on this server |
| 409 | `CONFLICT`, `REQUEST_RESOLVED`, `PLAYLIST_FULL` | Reload, then let the user try again |
| 422 | `VALIDATION_ERROR`, `INVALID_CURSOR`, `INVALID_POSITION`, `INVALID_ORDER`, `INVALID_FRIEND`, `AVATAR_NOT_APPROVED` | Show it next to the field, or log it as a bug |
| 429 | In the notes only | Wait, then retry |
| 500 | `INTERNAL_ERROR` | Show an error with a Retry button |
| 503 | `AUTH_UNAVAILABLE`, `DATABASE_UNAVAILABLE`, `LISTENING_UNAVAILABLE`, `MEDIA_UNAVAILABLE` | Temporary: retry safe requests with increasing waits |
| 503 | `AUTH_NOT_CONFIGURED`, `MEDIA_NOT_CONFIGURED`, `MEDIA_SIGNING_NOT_CONFIGURED`, `INVALID_MEDIA`, `LIVE_SERVICE_NOT_CONFIGURED`, `REGISTRY_NOT_CONFIGURED` | Server not set up: show unavailable, do not keep retrying |

The Edge adds `LOCATION_REQUIRED` (409), `VERSION_CONFLICT` and `EPOCH_CONFLICT`.

**In the app on 27 December 2026.** The last column above is the target. Today:

- `PROFILE_REQUIRED` at login opens profile creation.
- `GET`, `PUT` and `DELETE` are repeated up to twice after a network error or one of the four temporary 503 codes.
- These codes have their own text: `UNAUTHENTICATED`, `NOT_FOUND`, `PLAYLIST_FULL`, `VALIDATION_ERROR`, `CONFLICT`, and `TRACK_UNAVAILABLE`, `MEDIA_NOT_CONFIGURED` and `MEDIA_SIGNING_NOT_CONFIGURED`, which share one. For any other code the app shows the server's `message`.
- Not built: refreshing the token after a 401, and logging `request_id`.

How an error reaches the screen is in the [mobile plan](mobile_plan.md#errors).

## 3. Sign-in and profile

Firebase signs the user in; there is no password endpoint. Then:

1. `GET /users/me`. If it returns 200, open Nearby.
2. If it returns 404 `PROFILE_REQUIRED`, ask for a username and display name and send `PUT /users/me`.

```
User       = {user_id, username, display_name, avatar_url | null, status | null}
Settings   = {discovery_enabled: bool, profile_visibility, default_jam_visibility,
              queue_policy, share_listening_with_friends: bool, collect_listening_statistics: bool}
NowListening = {song: Song, state: PLAYING|PAUSED, position_ms, updated_at}
Me         = {profile: User, settings: Settings, currently_listening: NowListening | null,
              statistics: UserStats | null, friends: Page<FriendView>}
ProfileView = {profile: User, relationship, currently_listening: NowListening | null}

profile_visibility      PRIVATE | PUBLIC | FRIENDS_ONLY
default_jam_visibility  PRIVATE | NEARBY_PUBLIC | FRIENDS_ONLY | GLOBAL_PUBLIC
queue_policy            HOST_ONLY | PARTICIPANTS
relationship            SELF | FRIEND | PENDING_INCOMING | PENDING_OUTGOING | NONE
```

| Request | Body | Success | State |
|---|---|---|---|
| `GET /users/me` | | 200 `Me` | Works ✓ |
| `PUT /users/me` | `username`, `display_name`, `avatar_key?`, `status?` | 201 `Me`; 200 if it already exists, unchanged | Works ✓ |
| `PATCH /users/me` | Any of the above | 200 `Me` | Works |
| `GET /users/{user_id}` | | 200 `ProfileView` | Works ✓ |
| `GET /users/me/settings` | | 200 `Settings` | Works |
| `PATCH /users/me/settings` | Any setting | 200 `Settings` | Works ✓ |
| `PUT /users/me/listening` | `song_id`, `state`, `position_ms` | 200 `NowListening` | Works ✓ |
| `DELETE /users/me/listening` | | 204 | Works |

- `username`: 3 to 30 lowercase letters, digits or `_`, and unique. `display_name`: 1 to 80 characters. `status`: up to 200. `avatar_key` must be null for now.
- A new profile starts **private with everything off**: `PRIVATE`, `HOST_ONLY`, all three booleans false.
- `PRIVATE` hides the profile even from friends, without ending the friendship.
- Send `PUT /users/me/listening` when the song or state changes and about every 30 s. It expires after 75 s. Send `DELETE` on stop and sign-out.
- `statistics` is always null for now. Later: `UserStats = {window_days, listening_ms, play_count, unique_songs}`.

## 4. Catalog

```
Song         = {song_id, title, artist_id, artist, album_id | null, album | null,
                genres: string[], duration_ms, album_cover_url | null}
AlbumSummary = {album_id, title, artist_id, artist, cover_url | null, song_count}
AlbumDetail  = {album: AlbumSummary, songs: Song[]}
Artist       = {artist_id, name, image_url | null}
```

| Request | Query | Success | State |
|---|---|---|---|
| `GET /songs` | `q`, `genre`, page | `Page<Song>` | Works ✓ |
| `GET /songs/{song_id}` | | `Song` | Works ✓ (404 case) |
| `GET /albums` | `q`, page | `Page<AlbumSummary>` | Works |
| `GET /albums/{album_id}` | | `AlbumDetail`, in track order | Works |
| `GET /artists` | `q`, page | `Page<Artist>` | Works |
| `GET /artists/{artist_id}` | | `Artist` | Works |
| `GET /artists/{artist_id}/albums` | page | `Page<AlbumSummary>` | Works |
| `GET /artists/{artist_id}/songs` | page | `Page<Song>` | Works |
| `GET /songs/{song_id}/waveform` | | `{song_id, sample_count, peaks: number[]}`, peaks 0 to 1 | Not built (P1) |

`q` on songs searches title, artist and album. The catalog works before the profile is created. Example, `GET /songs?limit=1`:

```json
{"items": [{"song_id": "s42", "title": "Night Drive", "artist_id": "a12", "artist": "Demo Artist",
  "album_id": "al5", "album": "City Lights", "genres": ["electronic", "ambient"],
  "duration_ms": 228000, "album_cover_url": null}],
 "next_cursor": "eyJzY29wZSI6..."}
```

The local backend has three songs, `s42` to `s44`, with no covers and no audio.

## 5. Playlists

```
Playlist       = {playlist_id, owner_id, name, description | null, visibility, item_count, updated_at}
PlaylistItem   = {item_id, song: Song, position}
PlaylistDetail = {playlist: Playlist, items: PlaylistItem[]}
```

| Request | Body | Success | State |
|---|---|---|---|
| `GET /playlists` | | `Page<Playlist>`, **only the user's own** | Works ✓ |
| `POST /playlists` | `name`, `description?`, `visibility?` (default `PRIVATE`) | 201 `PlaylistDetail` | Works ✓ |
| `GET /playlists/{id}` | | `PlaylistDetail`, if visible to the user | Works |
| `PATCH /playlists/{id}` | `name?`, `description?`, `visibility?`, `item_ids?` | `PlaylistDetail` | Works |
| `DELETE /playlists/{id}` | | 204 | Works |
| `POST /playlists/{id}/items` | `song_id` | 201 `PlaylistItem` | Works |
| `DELETE /playlists/{id}/items/{item_id}` | | 204 | Works |

- The same song can appear twice, so remove and reorder by `item_id`, never by `song_id`.
- `item_ids` is the complete new order. Maximum 500 items. Only the owner can edit.
- `GET /playlists` has no songs in it, so covers need the detail of each playlist.

## 6. Friends

```
Friendship = {friendship_id, requester_id, recipient_id, status: PENDING|ACCEPTED|DECLINED, updated_at}
FriendView = {friendship: Friendship, profile: User, currently_listening: NowListening | null}
```

| Request | Body or query | Success | State |
|---|---|---|---|
| `GET /friends` | `status` (default `ACCEPTED`), page | `Page<FriendView>` | Works ✓ |
| `POST /friends/requests` | `target_user_id` | 201 `Friendship`; 200 if one already exists | Works ✓ |
| `PATCH /friends/requests/{friendship_id}` | `status`: `ACCEPTED` or `DECLINED` | 200 `Friendship`, recipient only | Works ✓ |
| `DELETE /friends/{friendship_id}` | | 204 | Works |

- Both profiles must be visible to each other to send a request, so a new `PRIVATE` user cannot add anyone (403 `PROFILE_NOT_VISIBLE`).
- `status=PENDING` returns both directions. A request is incoming when `recipient_id` is the user.
- After a refusal, a new request returns the old `DECLINED` one with 200. Check `status`; do not assume success means pending.
- `currently_listening: null` covers not playing, not sharing and offline. The app cannot tell them apart.

## 7. Playing music

1. Ask the Cloud for permission: `GET /songs/{song_id}/playback?edge_id=...` (`edge_id` optional). **Needs setup** ✓: 503 `MEDIA_NOT_CONFIGURED` locally.
2. Give `url` and `mime_type` to Media3, which downloads the audio directly with HTTP range requests.

```
PlaybackGrant = {song_id, asset_version, protocol: "HTTPS_PROGRESSIVE", source: EDGE|CLOUD,
                 url, fallback_url | null, expires_at, mime_type: "audio/mp4", codec: "aac-lc",
                 content_length, range_supported}
```

| Event | What the app does |
|---|---|
| Seek | `seekTo(position_ms)`; Media3 requests the range |
| Network or Edge failure | Retry a few times, switch to `fallback_url`, return to the same position and play/pause state |
| No fallback, grant expired, or 401/403 from the media host | Ask for a new grant and retry once, then show an error |

- The URL works like a password and lasts 10 minutes at most. Do not log, store or share it.
- **Never send the Firebase token to the media host.**
- Today the backend always answers with `source: CLOUD` and `fallback_url: null`.

## 8. Finding the Edge and people nearby

```
EdgeAssignment = {edge_id | null, edge_url | null, fallback_url, expires_at}
RoomRoute      = {jam_id, service_url, fallback_url, epoch, expires_at}
NearbyListener = {user: User, distance_bucket, current_song_id | null}
NearbyJam      = {jam: JamSummary, distance_bucket}
Nearby         = {listeners: NearbyListener[], jams: NearbyJam[], radius_m}

distance_bucket  UNDER_500M | 500M_TO_1KM | 1KM_TO_3KM
```

| Request | Service | Body or query | Success | State |
|---|---|---|---|---|
| `POST /edge/discover` | Cloud | `region`, or `lat` and `lon` | `EdgeAssignment` | Needs setup ✓ |
| `GET /jams/{jam_id}/route` | Cloud | | `RoomRoute` | Always 503 ✓ |
| `PUT /presence/me` | Edge | `lat`, `lon`, `observed_at`, `current_song_id?` | `{expires_at}`, about 60 s | Not built |
| `DELETE /presence/me` | Edge | | 204 | Not built |
| `GET /nearby` | Edge | `radius_m`, maximum 3000 | `Nearby` | Not built |

- `edge_url` and `fallback_url` already end in `/api/v1`. Use `edge_url`, or `fallback_url` when it is null or stops answering. Ask again after `expires_at`.
- Sending `lat`/`lon` requires `discovery_enabled` (403 `DISCOVERY_DISABLED` otherwise).
- `/nearby` uses the last position sent. If it is missing or old: 409 `LOCATION_REQUIRED`. If discovery is off: 403.
- Exact distances and coordinates of other people are never returned.

## 9. Jams

A Jam is a shared listening room. All of this is on the Edge and is **not built** yet.

```
JamSummary    = {jam_id, name, host_id, visibility, participant_count, current_song_id | null}
Member        = {user_id, role: HOST|PARTICIPANT}
QueueItem     = {item_id, song_id, added_by}
PlaybackState = {song_id | null, state: IDLE|PLAYING|PAUSED, position_ms, updated_at}
RoomSnapshot  = {jam: JamSummary, epoch, version, queue_policy, members: Member[],
                 queue: QueueItem[], playback: PlaybackState}
```

| Request | Body | Success |
|---|---|---|
| `POST /jams` | `name`, `visibility`, `queue_policy`, `initial_song_ids?` | 201 `RoomSnapshot` |
| `GET /jams/{id}` | | `RoomSnapshot` |
| `PATCH /jams/{id}` | `expected_version`, `name?`, `visibility?`, `queue_policy?` | `RoomSnapshot`, host only |
| `POST /jams/{id}/join` | `invite_token?` (P1) | `RoomSnapshot` |
| `POST /jams/{id}/leave` | | 204; the host must end the room instead |
| `DELETE /jams/{id}` | | 204, host only |
| `POST /jams/{id}/invites` (P1) | `user_id` | 201 `Invite` |

### WebSocket `/jams/{id}/ws`

The Firebase token goes in the connection request's header. Audio never travels here.

```json
{"type": "queue.add", "op_id": "op-123", "epoch": 1, "version": 1, "payload": {"song_id": "s43"}}
```

| Command | Payload | Who |
|---|---|---|
| `queue.add` | `{song_id}` | Host, or anyone in the room if `PARTICIPANTS` |
| `queue.remove` | `{item_id}` | Same |
| `queue.reorder` | `{item_ids}`, complete order | Same |
| `playback.play` | `{item_id?}` | Host |
| `playback.pause`, `playback.next` | `{}` | Host |
| `playback.seek` | `{position_ms}` | Host |

Events have the same outer fields: `snapshot` (on connection), `queue.updated`, `playback.updated`, `room.updated`, `room.closed`, `error`. Except for the last two, the payload is a full `RoomSnapshot`.

- Replace the whole room state with each snapshot. Ignore one with an older `epoch`, or the same `epoch` and an older `version`.
- `op_id` identifies the action. After a reconnection, resend unanswered commands with the **same** `op_id`; the server does not apply them twice.
- On `VERSION_CONFLICT` or `EPOCH_CONFLICT`, take the new snapshot before trying again.
- The first version shares the queue. It does not promise that phones play in perfect sync.

## 10. Later (not built)

Messages (`/conversations`), listening statistics (`POST /listening-events`), public Jams (`GET /jams/public`), and photo-to-music (`POST /recommendations/mood`). Models are on page 10 of the notes.

## 11. What the app shows that the API does not provide

The interface was built before the contract, so these need a decision. The proposals are used by the [integration plan](api_integration_plan.md) until the team decides otherwise.

| # | In the app today | In the API | Proposal |
|---|---|---|---|
| 1 | "41 m" next to each person | Three distance ranges | Show "Under 500 m", "500 m to 1 km", "1 to 3 km" |
| 2 | Home shows the song started most recently nearby | `/nearby` has the song but not when it started | Ask Aldo to add an optional `song_started_at`. Until then, show the closest listener |
| 3 | District names, and Explore's districts with their sound | Nothing | Explore shows songs, albums and artists. Nearby's title becomes "Nearby" |
| 4 | Adding friends (not in the app yet) | No way to search users; a request needs a `user_id` | Add friends from Nearby. Ask Chrision for a search by exact username |
| 5 | A friend's shared playlists | `/playlists` lists only the user's own | Ask Chrision for `GET /users/{id}/playlists`. Hide the section until then |
| 6 | "Emma keeps their music private" | Same null as "not playing" | Say "Not sharing any music right now" for both |
| 7 | One privacy level: Everyone, Friends, Private | Several settings | Mapping below |
| 8 | "Hide me near home" | Nothing | The app stops sending presence near a home position kept only on the phone |
| 9 | Heart button | No saved songs | A private playlist named "Saved songs" |
| 10 | "Suggest a song" to a neighbour | Only `queue.add` in a Jam | Show it when that person hosts a Jam that allows it; join, then add |
| 11 | "Listen along" | Joining a Jam; a listener has no Jam ID | Find the Jam whose `host_id` is that person. Without one, just play the same song |
| 12 | Loudness graph | Waveform is P1 | Keep the current drawing until it exists |

**Proposed privacy mapping**

| App level | `discovery_enabled` | `profile_visibility` | `share_listening_with_friends` | `default_jam_visibility` |
|---|---|---|---|---|
| Everyone nearby | true | `PUBLIC` | true | `NEARBY_PUBLIC` |
| Friends only | false | `FRIENDS_ONLY` | true | `FRIENDS_ONLY` |
| Private | false | `FRIENDS_ONLY` | false | `PRIVATE` |

- *Private* keeps the profile visible to friends, because `PRIVATE` would remove the user from their friends' lists.
- With discovery off the user also **cannot see** who is nearby. Nearby must explain this and offer to turn it on.
- The server stores only what applies now. The *default* level stays on the phone.
- New users start private on the server, while the app starts at *Everyone nearby*. Ask during profile creation instead of choosing for them.
- "Neighbours can add songs" is `queue_policy`: `PARTICIPANTS` when on, `HOST_ONLY` when off.
