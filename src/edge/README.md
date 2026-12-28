# JamVello Edge Service (`src/edge`)

Architectural blueprint and modular layout for the **JamVello Edge** computing tier.

The Edge service handles **latency-sensitive, geographically local, high-churn, and cacheable** workloads—proximity discovery, live shared listening sessions (Jams), and authorized audio caching—while delegating global identity, catalog metadata, music rights, friendships, and durable recovery to the Cloud backend ([`src/backend/`](../backend/README.md)).


---

## 1. Role in the Mobile–Edge–Cloud Architecture

```text
┌────────────────────────┐            5–15 ms (Local/Edge)            ┌────────────────────────────────────────┐
│    Android Client      │                                            │           Edge Node (Docker)           │
│  (Kotlin + Compose +   │ ── REST (HTTPS/JSON) ────────────────────▶ │  ┌──────────────────────────────────┐  │
│   Media3 + GPS/MEMS)   │ ◀── WS (wss:// Live Jam Control) ────────▶ │  │    Nginx (TLS + Media Cache)     │  │
│                        │ ◀── HTTP Range GET (206 Audio Bytes) ────▶ │  └────────┬────────────────┬────────┘  │
└───────────┬────────────┘                                            │           │ /api/v1/*      │ /media/*  │
            │                                                         │           ▼                ▼           │
            │  REST (Auth, Catalog,                                   │  ┌────────────────┐  ┌──────────────┐  │
            │  Profiles, Friends,                                     │  │ Live Service   │  │ Local Audio  │  │
            │  /edge/discover,                                        │  │ (FastAPI)      │  │ Disk/RAM     │  │
            │  /songs/{id}/playback)                                  │  │                │  │ Cache        │  │
            │  + GCS Fallback Media                                   │  └───────┬────────┘  └──────┬───────┘  │
            │                                                         │          │                  │          │
            ▼                                                         │          ▼                  │          │
┌──────────────────────────────────────────┐                          │  ┌────────────────┐         │          │
│      Google Cloud (Control Plane)        │ ◀── /internal/jams/* ─── │  │    Redis 7     │         │          │
│  • FastAPI Cloud API + Firebase Auth     │     (register,           │  │ GEO + State +  │         │          │
│  • PostgreSQL (Durable DB + Registry)    │      checkpoint, claim)  │  │ Lua + Pub/Sub  │         │          │
│  • GCS Private Bucket (Origin Audio)     │ ◀── Origin Miss Fetch ───┴──┴────────────────┴─────────┘          │
│  • Cloud Fallback (Same Edge Image)      │                                                                   │
└──────────────────────────────────────────┘
```

### Key Architectural Principles
1. **Three strictly separated traffic planes**:
   - **Discrete Control Plane (HTTPS REST/JSON):** Consented GPS heartbeats, nearby discovery, Jam create/join/leave/end.
   - **Live Session Plane (WebSockets `wss://`):** JSON-only real-time Jam commands and full `RoomSnapshot` updates.
   - **Binary Media Plane (HTTPS Byte-Range `200`/`206`/`416`):** Seekable `audio/mp4` (AAC-LC) bytes served directly by Nginx/cache to Android Media3—**never** relayed over WebSockets or through Python.
2. **Single-Image Cloud Fallback:** This exact Edge container image is also deployed in GCP behind `FALLBACK_URL`. If an Edge node goes down, Android seamlessly reconnects to the Cloud fallback running the identical API contract.
3. **Privacy by Design:** Raw `(lat, lon)` coordinates stay ephemeral in Edge Redis RAM with short TTLs (e.g., 60 s) and are never stored in Cloud PostgreSQL. Only coarse distance buckets leave the Edge.

---

## 2. Modular Folder Structure

Domain logic is decoupled from the network transport and Cloud sync layers so each concern can be developed, tested, and evolved independently:

```text
src/edge/
├── README.md                  # This architectural & module specification
├── app/
│   ├── core/                  # Config, Firebase/dev JWT verification, unified errors, /healthz & /readyz
│   ├── presence/              # Consented GPS heartbeats, TTL pruning, Redis GEO radius queries & bucketing
│   ├── jams/                  # Authoritative Jam room state, ACL enforcement, atomic Redis Lua mutations
│   ├── transport/             # REST routers & WebSocket manager (auth upgrade, ping/pong, Redis Pub/Sub fan-out)
│   ├── media/                 # Local grant verification endpoint (for Nginx auth_request), cache & origin config
│   └── cloud_sync/            # Service-authenticated client for Cloud /internal/jams/{register,checkpoint,claim}
├── infra/                     # Dockerfile (Edge + Cloud Fallback), compose.yaml (App + Redis + Nginx), Nginx config
└── tests/                     # Unit, spatial, race-condition, media-range, failover & latency benchmark suites
```

### Module Responsibilities & Data Flow

| Module | Owns | Depends On |
| :--- | :--- | :--- |
| [`app/core/`](app/core/README.md) | Environment settings (`EDGE_ID`, `CLOUD_URL`, `REDIS_URL`, `AUTH_MODE`), Firebase ID token verification (plus `dev-*` tokens in dev mode), Cloud-compatible `{error: {code, message, request_id}}` responses, `/healthz` and `/readyz`. | External SDKs (Firebase Admin, Pydantic Settings) |
| [`app/presence/`](app/presence/README.md) | Storing ephemeral user locations (`GEOADD`), enforcing TTL expiration so stale users vanish, running `<= 3 km` radius searches (`GEOSEARCH`), filtering visibility, and mapping exact distances to `UNDER_500M` / `500M_TO_1KM` / `1KM_TO_3KM`. | `core`, Redis |
| [`app/jams/`](app/jams/README.md) | Jam lifecycle (create, read snapshot, host PATCH, join/leave, host DELETE), server-side ACLs (`PRIVATE`, `NEARBY_PUBLIC`, `FRIENDS_ONLY`, `HOST_ONLY`, `PARTICIPANTS`), and atomic mutation scripts enforcing `epoch`, `version`, and `op_id` deduplication. | `core`, `presence`, `cloud_sync`, Redis |
| [`app/transport/`](app/transport/README.md) | Exposing `/api/v1` REST routes and `WS /api/v1/jams/{id}/ws`. Handles WS token verification on upgrade, ping/pong liveness, token expiry disconnects (`4401`), and Redis Pub/Sub broadcasting to all connected sockets in a room. | `core`, `presence`, `jams` |
| [`app/media/`](app/media/README.md) | Verifying short-lived Cloud-issued media grants (scope, `song_id`, `asset_version`, expiry) without calling Cloud per request; exposing hit/miss telemetry; configuring Nginx `auth_request` + byte-range caching against GCS origin. | `core` |
| [`app/cloud_sync/`](app/cloud_sync/README.md) | Registering new Jams in Cloud, pushing state checkpoints, claiming room ownership (bumping `epoch`) during Cloud fallback, and handling `409 EPOCH_CONFLICT` fencing if an isolated Edge node comes back online. | `core`, HTTP client |
| [`infra/`](infra/README.md) | Multi-stage `Dockerfile`, local & edge `compose.yaml` (Live Service + Redis 7 + Nginx), Nginx caching/proxy rules, and optional WAN-emulation (`tc netem`) scripts for realistic Edge vs. Cloud benchmarks. | — |
| [`tests/`](tests/README.md) | Automated verification of spatial lookups, concurrent queue edits, duplicate `op_id` handling, permission denials, `200`/`206`/`416` range serving, expired-grant rejection, and Edge → Cloud failover. | All modules |

---

## 3. Proposed Edge API Surface (`/api/v1`)

Aligned with [`JamVello_Team_Project_Summary.pdf`](../notes/JamVello_Team_Project_Summary.pdf) (API v1.0):

### REST & Health Endpoints
| Method & Path | Module | Purpose |
| :--- | :--- | :--- |
| `PUT /api/v1/presence/me` | `presence` | Update consented GPS coordinates & optional `current_song_id` (refreshes TTL, e.g. 60 s). |
| `DELETE /api/v1/presence/me` | `presence` | Immediately remove active presence on opt-out or logout (`204`). |
| `GET /api/v1/nearby?radius_m=3000` | `presence` | Discover authorized nearby listeners and Jams within `<= 3000 m` using distance buckets (`409 LOCATION_REQUIRED` if stale/missing; `403` if opted out). |
| `POST /api/v1/jams` | `jams` | Create a Jam room, initialize `epoch=1, version=1`, register with Cloud (`201 RoomSnapshot`). |
| `GET /api/v1/jams/{id}` | `jams` | Read current authoritative `RoomSnapshot`. |
| `PATCH /api/v1/jams/{id}` | `jams` | Host updates room name, visibility, or `queue_policy` (requires `expected_version`). |
| `DELETE /api/v1/jams/{id}` | `jams` | Host closes the Jam; broadcasts `room.closed` and closes WS sessions (`204`). |
| `POST /api/v1/jams/{id}/join` | `jams` | Join room after server-side visibility/proximity/invite check (`200 RoomSnapshot`). |
| `POST /api/v1/jams/{id}/leave` | `jams` | Leave active Jam (`204`; host must end room first). |
| `POST /api/v1/jams/{id}/invites` *(P1)* | `jams` | Host issues an explicit invite token for `PRIVATE` rooms. |
| `GET /healthz`, `GET /readyz` | `core` | Unprefixed liveness and readiness probes (checks Redis & auth config). |

### Live Jam WebSocket (`WS /api/v1/jams/{id}/ws`)
- **Auth:** Firebase Bearer token verified during the HTTP Upgrade handshake; membership verified before accepting connection.
- **Client → Edge Commands** (`{type, op_id, epoch, version, payload}`):
  - `queue.add` (`{song_id}`), `queue.remove` (`{item_id}`), `queue.reorder` (`{item_ids[]}`) — authorized queue editors.
  - `playback.play` (`{item_id?}`), `playback.pause` (`{}`), `playback.next` (`{}`), `playback.seek` (`{position_ms}`) — host only.
- **Edge → Client Events** (`{type, op_id, epoch, version, payload}`):
  - `snapshot` (pushed immediately on connect, `op_id: null`).
  - `queue.updated`, `playback.updated`, `room.updated` (full `RoomSnapshot` broadcast on every committed mutation).
  - `room.closed` (`{jam_id}` before closing sockets).
  - `error` (correlated `op_id` + current `epoch`/`version` + `Error` body, e.g., `FORBIDDEN`, `VERSION_CONFLICT`, `EPOCH_CONFLICT`).

### Binary Media Endpoint (Served by Nginx)
- `GET /media/{song_id}/{asset_version}?grant=<signed_token>`
  - Supports standard `200 OK`, `206 Partial Content` (`Range: bytes=...`), and `416 Range Not Satisfiable`.
  - Never accepts Firebase Bearer tokens; validates the short-lived grant locally via Nginx `auth_request` before reading from cache or fetching from GCS origin.

---

## 4. Core Request Flows

### A. GPS Presence & Nearby Discovery
1. Android calls Cloud `POST /api/v1/edge/discover` → receives `{edge_id, edge_url, fallback_url, expires_at}`.
2. Android sends periodic `PUT /api/v1/presence/me` to Edge (cadence adapted via MEMS motion sensors).
3. Edge updates Redis `GEOADD presence:geo <lon> <lat> <user_id>`, refreshes a 60 s TTL metadata key, and updates an expiry sorted set (`ZADD presence:exp <expires_ts> <user_id>`).
4. On `GET /api/v1/nearby?radius_m=3000`, Edge prunes expired entries, queries `GEOSEARCH ... BYRADIUS 3000 m WITHDIST`, filters by visibility/opt-in rules, and returns coarse distance buckets.

### B. Race-Free Live Jam Mutation (WebSocket)
1. Android generates a unique `op_id`, queues it locally as pending, and sends a WS command tagged with its known `epoch` and `version`.
2. Edge verifies socket identity and room permissions (`HOST` vs. `PARTICIPANTS`).
3. Edge runs a **single atomic Redis Lua script**:
   - Checks `op_id` history first → if already applied, returns the current snapshot without re-mutating (effectively-once delivery).
   - Validates `cmd.epoch == state.epoch` and `cmd.version == state.version`.
   - Applies the mutation, increments `version`, records `op_id` (with TTL), and persists the new snapshot.
4. Edge checkpoints the updated snapshot to Cloud (`PUT /internal/jams/{id}/checkpoint`).
5. Edge publishes the full `RoomSnapshot` event to Redis Pub/Sub (`jam:{id}:events`), fanning out to all connected clients in the room.

### C. Authorized Media Cache Hit vs. Miss
1. Android requests a grant from Cloud: `GET /api/v1/songs/{id}/playback?edge_id=edge-01`.
2. Cloud verifies distribution rights and returns a `PlaybackGrant` containing:
   - `url`: Edge media URL with a short-lived signed grant.
   - `fallback_url`: Direct GCS signed URL for the exact same immutable `asset_version`.
3. Android passes `url` to Media3/ExoPlayer, which issues progressive HTTP `Range:` requests to Edge Nginx.
4. Nginx runs `auth_request` against `app/media` to validate the grant signature, `song_id`, `asset_version`, and expiry:
   - **Invalid / expired** → `401`/`403` (cached audio is never leaked).
   - **Cache hit** → Nginx serves the requested byte range directly from local disk/RAM (~5–15 ms RTT).
   - **Cache miss** → Nginx fetches the immutable audio object from private GCS using Edge service credentials, caches it by `(song_id, asset_version)`, and streams the requested range back to Media3.

---

## 5. Resilience & Failover Playbook (Hostile Mobile Networks)

| Scenario | Detection | Client Recovery | Edge / Cloud Safeguard |
| :--- | :--- | :--- | :--- |
| **Wi-Fi ↔ 4G/5G handoff** | Android `NetworkCallback` or WS Ping/Pong timeout (~10–25 s) | Close stale socket, reconnect with jittered backoff | Edge pushes full `snapshot` on connect; client heals any skipped versions in one frame |
| **Packet lost before ACK** | Local pending `op_id` remains unacked across disconnect | Reconnect, read snapshot, safely retry unacked `op_id` | Redis Lua deduplicates `op_id` → zero duplicate queue entries |
| **Simultaneous queue edits** | Server returns `error` with `VERSION_CONFLICT` + latest `version` | Sync to latest snapshot; auto-retry safe ops (`add`) or refresh UI (`reorder`) | Redis Lua serializes all mutations atomically |
| **Edge node crash / outage** | Bounded WS/HTTP retries fail (~3–5 s) | Call Cloud `GET /jams/{id}/route` (or use `fallback_url`) and reconnect WS | Cloud Fallback calls `/internal/jams/{id}/claim` (bumping `epoch`), restores last checkpoint |
| **Zombie Edge wakes up** | Cloud rejects stale checkpoint (`409 EPOCH_CONFLICT`) | Receive `EPOCH_CONFLICT`, re-query `/route`, connect to new `epoch` | Old Edge drops room ownership and closes stray sockets |
| **Edge media down** | Media3 HTTP Range timeout / 5xx | Swap `MediaItem` URI to `PlaybackGrant.fallback_url` + `seekTo` | Direct GCS signed URL serves identical byte ranges |
| **Firebase token expires (1 h)** | Edge closes WS with `4401` (or proactive refresh at ~55 min) | Refresh Firebase ID token, reconnect WS | Edge validates fresh token on upgrade and pushes fresh `snapshot` |


