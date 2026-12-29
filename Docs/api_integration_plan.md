# API integration plan, mobile

How the app moves from sample data to the API described in [api.md](api.md), and how to test it with a local simulation while the Edge, Firebase and audio storage are missing.

Status, 27 December 2026: partly built. Sections 1 to 8 are the plan of 25 December 2026, so section 2 describes the app before this work.

- **In the code:** `CloudApi` and its DTOs, choosing a server in the app (debug builds only), development sign-in and profile creation, playlists, song search, the friends list, answering friend requests (sending one is not in the app), privacy settings, the Media3 player and listening updates. Errors reach the screen as [typed failures](mobile_plan.md#errors).
- **Not in the code:** the simulator, Firebase sign-in and token refresh, presence and nearby people, Jams and their WebSocket, Edge calls (`CloudApi` has the two routing calls, but nothing uses them), and offline storage with Room.
- **Different from the plan:** `MusicRepository` was not split, and the app switches between sample data and one server address instead of the four modes in section 5. Only debug builds can choose a server; a release build always uses sample data. See [developer options](mobile_plan.md#developer-options).

## 1. Scope

**In:** sign-in, all the Cloud endpoints the screens need, playback, presence and nearby, Jams with the WebSocket, failure handling, and the local simulation.

**Out for now:** the P1/P2 features in [api.md, section 10](api.md#10-later-not-built), precise synchronised playback, photo-to-music, notifications, iOS networking.

## 2. Starting point

- Every screen has a ViewModel that reads from repository interfaces. Only fake versions exist, chosen in `AppContainer`.
- GPS and MEMS are sampled after login. Nothing is sent.
- The manifest has no `INTERNET` permission, and there is no HTTP library, audio player or storage.

## 3. Structure

```
Screen ── ViewModel ── Repository ─┬─ CloudApi ───── Cloud
                                   ├─ LiveApi ────── Edge, or its fallback
                                   ├─ JamSocket ──── Edge, or its fallback
                                   └─ AudioPlayer ── media URL
```

New code in `shared/src/commonMain/kotlin/com/jamvello/data/`:

| Package | Contains |
|---|---|
| `remote/dto` | One serializable class per model in `api.md` |
| `remote` | `CloudApi`, `LiveApi`, `JamSocket`, error handling, `EdgeRouter` |
| `auth` | `AuthRepository` and `TokenProvider` interfaces |
| `repository` | Real repositories, and the conversion from DTOs to the app's models |

Android only (`androidMain`): Firebase sign-in and the Media3 player, each behind an interface from `commonMain`.

**Libraries**

| Need | Choice | Why |
|---|---|---|
| HTTP and WebSocket | Ktor client, OkHttp engine | Works in `commonMain`, so the current structure stays |
| JSON | kotlinx.serialization | Same reason |
| Audio | Media3 ExoPlayer | Named in the team contract |
| Images | Coil 3 | Covers and avatars from URLs, multiplatform |
| Sign-in | Firebase Authentication | Named in the team contract |
| Settings on the phone | DataStore | Default privacy, home position |
| Offline metadata | Room | Named in the notes; last step |

Pick the newest stable versions that work with Kotlin 2.5.0 when each step starts.

### Repositories

`MusicRepository` covers too much and gives its songs synchronously, which a network cannot do. It is split:

| Repository | Endpoints | Used by |
|---|---|---|
| `AuthRepository` | Firebase | Login |
| `ProfileRepository` | `/users/me`, `/users/{id}` | You, Friend profile, profile creation |
| `PrivacyRepository` (exists) | `/users/me/settings` | Nearby, You, Profile settings |
| `CatalogRepository` | `/songs`, `/albums`, `/artists` | Explore, song picker |
| `PlaylistRepository` | `/playlists` | Playlists, Saved songs |
| `FriendRepository` | `/friends` | Friends |
| `NearbyRepository` | `/edge/discover`, `/presence/me`, `/nearby` | Nearby, Friends |
| `JamRepository` | `/jams`, WebSocket | Listening, Nearby |
| `PlayerRepository` (exists) | `/songs/{id}/playback`, `/users/me/listening` | Listening, everywhere music starts |

### Model changes

- `Song`: add `artistId`, `albumId`, `coverUrl`; duration in milliseconds.
- `Neighbour`: `distanceMeters` becomes a range; `song` can be missing; `startedMinutesAgo` becomes optional.
- `Friend`: add the friendship ID, which is needed to remove someone. Its distance comes from finding the same user in `/nearby`.
- `Playlist`: a summary without songs, plus a detail whose rows have an `itemId`.
- The drawn islands remain as covers when `coverUrl` is null.

### ViewModels

Each screen that loads data has four states: loading, content (possibly empty), error with Retry, and content that could not be refreshed. Actions that can fail (create, add, accept, change privacy) show progress and report failure. If a change is shown before the server answers, it is undone on failure.

## 4. Rules for calls

**Token.** Added to Cloud and Edge requests only, never to media or image hosts. On 401: refresh once, retry once, then Login.

**Retries**

| Request | Automatic retry |
|---|---|
| `GET` | Up to 2, after 0.5 s and 1.5 s, on network errors and temporary 503s |
| `PUT`, `DELETE` | Same: repeating them is safe. A 404 on a repeated `DELETE` counts as done |
| `POST`, `PATCH` | None. The user decides. Repeating "add song" would add it twice |
| Jam commands | Resend with the same `op_id` |

**Timeouts.** 5 s to connect, 10 s per request. These are starting values.

**PATCH bodies.** Build them from only the changed keys. A normal serialized class cannot distinguish "leave unchanged" from "set to null".

**Search.** Wait 300 ms after typing, cancel the previous search, load the next page near the end of the list.

**Presence.** GPS stays at 1 Hz or 0.2 Hz as required, but positions are *sent* less often: every 30 s, or after moving 50 m, and never more than once every 5 s. Only while the app is visible and discovery is on. `DELETE /presence/me` on opt-out, on sign-out and when the app leaves the screen. Inside 200 m of home, nothing is sent and any active presence is deleted. The nearby list refreshes every 15 s while Nearby is open.

**Edge failure.** After the retries fail, use `fallback_url` for new calls, reconnect the WebSocket and wait for its snapshot. For an open Jam, ask `/jams/{id}/route` for the current address. Show "Reconnecting" meanwhile.

**Privacy.** No tokens, media URLs or coordinates in logs, including HTTP logging in debug builds.

## 5. Simulation

A small server, written in Kotlin with Ktor, that behaves like the services in `api.md`. The app talks to it over real HTTP and WebSocket, so the same networking code runs in tests and in production. Mocking inside the HTTP client was rejected because it cannot serve audio to Media3 or drop a real connection.

### Where it runs

New Gradle module `src/mobile/simulator`, a plain JVM library started in three ways:

| Use | How | Good for |
|---|---|---|
| Automatic tests | Started inside the test | Fast checks without a phone |
| Inside the debug app | `debugImplementation` in `androidApp`, on the phone's own `127.0.0.1` | Trying the app without a computer or network |
| On the computer | `./gradlew :simulator:run`, with `adb reverse` | Two phones or emulators in one Jam |

Release builds do not contain it. `shared` has no debug/release variants, so the choice is made in `androidApp/src/debug` and `androidApp/src/release`.

To check first: Ktor's server running on Android at `minSdk` 24. If it does not work there, drop the second use and keep the other two.

### Fake endpoints

| Port | Plays the part of | Endpoints |
|---|---|---|
| 8100 | Cloud and media | Everything in `api.md`, sections 3 to 7, `/edge/discover`, `/jams/{id}/route`, and `/media/...` |
| 8101 | Edge | `/presence/me`, `/nearby`, `/jams...`, WebSocket |
| 8102 | Fallback | Same as 8101, sharing its rooms |

They enforce the rules the app depends on: tokens, permissions, visibility, unknown request keys, page cursors, expiry, `epoch`, `version` and repeated `op_id`. Data is in memory and resets on restart.

**Sign-in.** A `DevAuthRepository` replaces Firebase in debug builds: the part of the email before `@` becomes the token, so `tiziano@example.com` gives `dev-tiziano`. Any password works. A name other than the three known ones is refused, which tests the login error.

**Data**
- The catalog of the local backend (`s42` to `s44`, `a12`, `a13`, `al5`), so IDs match, plus the mockup's six songs.
- The mockup's neighbours and friends, including one who is not playing, one pending request in each direction, and an empty playlist.
- Enough songs to need a second page.
- Two generated 30-second tones as audio (AAC in M4A, index first), with range requests answered by 200, 206 and 416. Simulated songs last 30 s, so duration and audio agree. No licensed music is needed.

**Activity.** Simulated people change songs, move between distance ranges, join the user's Jam and add songs. Randomness uses a fixed seed. Tests advance the clock by hand, so nothing waits 60 s for an expiry.

### Causing problems on purpose

Control endpoints, outside `/api/v1`, used by tests and from a debug-only page in the app:

| Request | Effect |
|---|---|
| `POST /sim/reset` | Back to the initial data |
| `POST /sim/delay` `{ms}` | Slow every response |
| `POST /sim/fail` `{method, path, status, code, times}` | The next matching calls fail |
| `POST /sim/expire` `{what}` | Expire the token, presence, listening state or media URL |
| `POST /sim/edge` `{running}` | Stop or start 8101; stopping it moves its rooms to 8102 and increases `epoch` |
| `POST /sim/clock` `{advance_s}` | Move time forward |

### Choosing the server

| Mode | Cloud | Edge | Sign-in |
|---|---|---|---|
| `sample` | None: today's fake repositories | None | Any input |
| `simulator` | Simulator | Simulator | Dev |
| `backend` | Chrision's service on the computer | Simulator | Dev |
| `production` | Deployed | Deployed | Firebase |

Debug builds default to `simulator`; release builds allow only `production`. Interface tests keep using `sample`, which is fast and does not depend on a server.

For `backend`, set `FALLBACK_URL=http://127.0.0.1:8102/api/v1` in the backend's `.env`, so `/edge/discover` sends the app to the simulator. Edge calls then use the simulator's own users, so the user IDs of the two services do not match: use this mode for Cloud features, and `simulator` for Nearby and Jams.

A phone or emulator reaches the computer after this command, once per port:

```bash
adb reverse tcp:8000 tcp:8000
```

Using `127.0.0.1` everywhere lets the debug build allow plain HTTP for that address alone.

### Keeping the simulation honest

A fake that differs from the real service gives false confidence. So **one set of contract tests runs against both** the simulator and the local backend, selected by a base URL. They check status codes, error codes and response keys. A difference is a bug in the simulator, unless the backend disagrees with the agreed contract.

The example payloads in the notes are also kept as test files and must be readable by the app's DTOs, including unknown keys, nulls and empty lists. The Edge has no real version to compare with, so its simulation follows the notes and must be checked again when Aldo's service exists.

## 6. Tests

| Kind | Checks |
|---|---|
| DTOs, host | Every example payload is read correctly; `PATCH` contains only changed keys |
| Contract, host | Simulator and local backend give the same answers |
| Repositories, host, with simulator | Paging, 401 refresh, retries, no repeated `POST`, privacy mapping, home area, presence frequency |
| Jam, host, with simulator | Old snapshots ignored, repeated `op_id` applied once, conflict, reconnection after the Edge stops |
| Player, on device | Starts, seeks, survives an expired URL, uses the fallback at the same position |
| Interface, on device | Existing tests, plus loading, error and empty states |
| Sensors, on device | Existing sampling tests still give the same rates while presence is being sent |

**Main scenario, on device, in `simulator` mode:** sign in, create the profile, search and play a song, turn discovery on, see people nearby, join a Jam, add a song, stop the Edge, reconnect and find the same queue. This is the team's demo, minus the real services.

## 7. Steps

| # | Step | Done when | Waits for |
|---|---|---|---|
| 1 | Settle the open points in section 8 | Decisions written in `api.md` | Team |
| 2 | DTOs, HTTP client, errors, server modes, `INTERNET` permission, debug-only plain HTTP | Example payloads read; `/healthz` answered on a phone | |
| 3 | Simulator: Cloud part, control endpoints, contract tests | Same tests pass on simulator and local backend | |
| 4 | Dev sign-in, profile creation page, sign-out, token refresh | New and returning users reach Nearby | |
| 5 | Playlists, loading and error states, creating and editing | Works in `simulator` and `backend` modes | |
| 6 | Catalog in Explore and the song picker; Friends and requests; privacy settings | Same | 1 for privacy |
| 7 | Media3 player, grants, listening updates, Saved songs | Tone plays, seeks and survives an expired URL | |
| 8 | Simulator: Edge part. Edge routing, presence, Nearby | People appear and change; opting out removes presence | 1 for distances |
| 9 | Jams: join, create, queue, WebSocket, fallback | Main scenario passes | |
| 10 | Firebase sign-in | Real account works with the backend in Firebase mode | Chrision |
| 11 | Real audio and real Edge | Main scenario passes without the simulator | Chrision, Aldo |
| 12 | Offline metadata with Room; measurements of latency and battery | Lists open without network; results recorded | |

Step 5 comes first among the features because it is the smallest one that uses everything: reading, writing, paging and errors. Step 1 blocks only the parts marked, so steps 2 to 5 can start now.

New screens: profile creation, album and artist pages, friend requests, create/join/leave Jam, a sign-out button, and the debug-only simulator page. The mockup has none of these.

## 8. Decisions needed

**Team**
1. Approve the v1.0 contract, so it can be frozen.
2. Which Jam visibilities are in the first version, and does "Listen along" share only the queue? The notes propose the queue only.

**Chrision**
3. Firebase project and its Android configuration file, with email and password enabled.
4. Search users by username, and list a friend's visible playlists. Both are missing.
5. One registered track, to test real playback.

**Aldo**
6. Optional `song_started_at` in `NearbyListener`; without it, Home cannot show the most recently played song.
7. Whether someone with discovery off can still look at who is nearby. The notes say no.
8. When the Edge will be available, and whether it accepts the dev tokens locally.

**Tiziano**
9. The proposals in [api.md, section 11](api.md#11-what-the-app-shows-that-the-api-does-not-provide): distance ranges instead of metres, Explore without districts, and the privacy mapping.
10. How the Nearby map works with real people. Its coastline is drawn for six fixed neighbours, and the API gives a distance range but **no direction**, so positions on the map can only be decorative. Proposal: closer ranges nearer the centre, each person always in the same place.
