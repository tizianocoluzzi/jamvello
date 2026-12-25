# JamVello Cloud API

Chrision's FastAPI service, following the [team notes](../notes/JamVello_Team_Project_Summary.pdf). API version `1.0.0`, base `/api/v1`; [OpenAPI](openapi.json) is the complete endpoint/DTO reference. The contract still needs team agreement.

## Run

From the repository root; Python 3.13+ and uv:

```sh
cd src/backend
cp .env.example .env  # first setup only; preserve an existing .env
uv sync --frozen --python 3.13
uv run alembic upgrade head
uv run python -m app.seed
uv run uvicorn app.main:app --reload
```

Open http://127.0.0.1:8000/docs. In **Authorize**, enter `dev-tiziano`. Local identities are `dev-chrision`, `dev-tiziano`, `dev-aldo`; they only work with `AUTH_MODE=dev`. Seed data contains artists `a12`/`a13`, album `al5`, songs `s42`–`s44`, with no approved audio. Seeding is repeatable. SQLite saves durable data to `jamvello.db`; local listening state expires after 75 seconds and is lost on restart.

For PostgreSQL and Redis: `docker compose up --build`. It applies migrations and seeds a local development stack on port 8000. To run the API on the host instead, start `docker compose up -d db redis` and set `DATABASE_URL=postgresql+psycopg://jamvello:local-only@localhost:5432/jamvello` and `REDIS_URL=redis://localhost:6379/0`. Run migrations against the chosen database. Switching databases does not transfer existing data.

## Tiziano: connect the app

Use `http://10.0.2.2:8000/api/v1/` in the standard Android emulator. For a USB-connected phone, run `adb reverse tcp:8000 tcp:8000` and use `http://127.0.0.1:8000/api/v1/`. Allow HTTP only in debug builds; deployed connections use HTTPS. [Android networking reference](https://developer.android.com/develop/ui/views/layout/webapps/access-local-server).

```sh
curl -X PUT http://127.0.0.1:8000/api/v1/users/me \
  -H 'Authorization: Bearer dev-tiziano' -H 'Content-Type: application/json' \
  -d '{"username":"tiziano","display_name":"Tiziano"}'
curl 'http://127.0.0.1:8000/api/v1/songs?q=night' -H 'Authorization: Bearer dev-tiziano'
curl -X POST http://127.0.0.1:8000/api/v1/playlists \
  -H 'Authorization: Bearer dev-tiziano' -H 'Content-Type: application/json' \
  -d '{"name":"Evening"}'
```

POST `{"song_id":"s42"}` to `/playlists/{playlist_id}/items` using the returned playlist ID. For playback, GET `/songs/s42/playback`, then give `url` and `mime_type` to Media3. The player fetches audio directly; never attach the Firebase token to GCS requests. Refresh the grant on expiry/403. Edge hints currently return a Cloud grant with `fallback_url:null`.

Client rules:

- All product routes require a Bearer token. Catalog access works before profile creation; other features require PUT `/users/me`. This returns 201 once, then the existing profile with 200. PATCH edits it. Application user IDs differ from Firebase UIDs.
- Required nullable response keys stay present. Success returns the resource directly; pages use `{items,next_cursor}`; 204 has no body. Keep filters unchanged while following a cursor (default 20, max 100). Ignore additive response fields.
- Requests reject unknown fields. PATCH sends only changed fields; null clears only status, avatar_key or playlist description. Usernames are lowercase letters/digits/underscore, 3–30 characters; names are nonblank, max 80.
- Store playlist **item IDs**, since duplicate songs are allowed. PATCH `item_ids` with the complete order; only owners edit. Lists contain your own playlists; shared detail is visibility-controlled. Maximum 500 items.
- Profiles start PRIVATE, discovery/sharing/statistics off. Both profiles must be visible to exchange friend requests; start PUBLIC and optionally switch to FRIENDS_ONLY after acceptance. Only recipients accept/decline. DELETE `/friends/{id}` takes a friendship ID. PRIVATE hides a profile even from friends without deleting the relationship.
- PUT `/users/me/listening` on track/state changes and about every 30 seconds; DELETE on stop/logout. Positions/durations are milliseconds. Friends see fresh activity only with accepted friendship, profile access and sharing enabled. Statistics remain null; non-null avatar keys await approved assets.
- Errors use `{error:{code,message,request_id}}`, matching `X-Request-ID`. Handle 401 authentication, 403 permission, 404 missing/hidden/profile-required, 409 conflict, 422 validation and 503 unavailable. Malformed JSON is 400.

## Firebase and GCS

Set `AUTH_MODE=firebase`, `FIREBASE_PROJECT_ID`, and `GCS_BUCKET` in `.env`. Configure service-account ADC locally, outside the repository:

```sh
export GOOGLE_APPLICATION_CREDENTIALS=/absolute/path/outside/repo/service-account.json
```

Google SDKs read this exported variable, not `.env`. Android signs in through Firebase and sends its ID token. The backend calls Admin `verify_id_token(..., check_revoked=True)`. Its identity needs Firebase user lookup permission. Standard gcloud user ADC has extra Firebase requirements; follow the [Admin SDK setup](https://firebase.google.com/docs/admin/setup#test_with_gcloud_end_user_credentials).

GCS signing uses service-account ADC, or `GCS_SIGNING_SERVICE_ACCOUNT` to impersonate a signer. The signer needs object-read permission on the private bucket; impersonation additionally needs IAM Credentials API and Service Account Token Creator permission on that signer. See [Google's signing setup](https://docs.cloud.google.com/storage/docs/access-control/signing-urls-with-helpers). Keep bucket access private, enable public-access prevention, and never store tokens or signed URLs in logs. `APP_ENV=production` requires Firebase, PostgreSQL, Redis and HTTPS service routes. `/readyz` checks migrations, listening storage and credential availability, not live Firebase/GCS connectivity.

### Register authorized audio

Prepare AAC-LC in a non-fragmented M4A with the index first (`ffmpeg -i input.wav -c:a aac -profile:a aac_low -movflags +faststart track.m4a`). Upload it to the private bucket as `audio/mp4`, without content encoding. Use a new object/version for changed audio. Registration reads the exact GCS generation, validates format/index placement, updates the catalog duration and records your distribution-rights reference. It does not infer a licence; approval means the track can be played by **all authenticated users**.

```sh
uv run python -m scripts.media register --song-id s42 --object-name tracks/s42-v1.m4a \
  --rights-reference 'Your actual licence or ownership reference' --approve-distribution
# Optional: --rights-expires-at 2027-01-31T23:59:59Z
```

To revoke later: `uv run python -m scripts.media disable --song-id s42`.

Registration is an operator command, capped at 100 MiB per track. The API checks approval, availability, rights expiry and storage metadata before issuing a generation-pinned signed GET URL. Grants last at most `PLAYBACK_TTL_SECONDS` (default/max 600) and never exceed rights expiry. Range headers are not signed, allowing seeking. Disabling a track stops new grants; existing URLs remain usable until expiry or storage revocation. No Python endpoint relays audio.

## Checks

```sh
uv run pytest -q
uv run ruff check .
uv run ruff format --check .
uv run python -m scripts.export_openapi
docker compose -p jamvello-backend-check -f compose.test.yaml up --build --abort-on-container-exit --exit-code-from tests
docker compose -p jamvello-backend-check -f compose.test.yaml down
```

The Docker suite uses disposable PostgreSQL/Redis services, isolated schemas and Redis key prefixes, with no published ports or application volume. It runs API permissions, migrations, persistence, concurrent mutations and cross-instance listening/expiry checks. Default tests use SQLite and skip integration/live-cloud cases. Firebase/GCS calls are mocked there; the 1-second AAC fixture is a generated 440 Hz tone, not a catalog song. Starlette currently emits an httpx TestClient deprecation warning.

For real end-to-end verification, run the API in Firebase mode, register a short authorized track, then set `JAMVELLO_LIVE_API_URL` (including `/api/v1`), `JAMVELLO_LIVE_SONG_ID` and `JAMVELLO_LIVE_TOKEN_FILE` (a local file outside the repo containing a dedicated test user's Firebase ID token). Run `uv run pytest --live-cloud tests/test_live_cloud.py -q`. It bootstraps the user, creates/deletes a temporary playlist and checks GCS 200/206/416 responses and exact range bytes. Optional `JAMVELLO_TEST_EXPIRY=1` also checks expiry; run that API with `PLAYBACK_TTL_SECONDS=5` and a very short track. Live tests require your project, credentials and approved object; no real Cloud verification is implied by mocked tests.

## System boundary and remaining work

`Android → Firebase sign-in → Cloud JSON API → PostgreSQL / Cloud Redis`.
`Android → authorized GCS URL → audio bytes`.
`Android → Aldo's Edge (or the same live service deployed in Cloud) → nearby/Jams/WebSocket`.

Profiles/settings, catalog, playlists, friendships and listening are implemented. Cloud playback is implemented but requires configuration and registered assets. `/edge/discover` gives a static configured assignment (`FALLBACK_URL`, optional `EDGE_ID`/`EDGE_URL`/`EDGE_REGION`), not health-aware/geographic routing. GPS requires discovery consent and is not stored here.

`/jams/{id}/route` still returns `503 REGISTRY_NOT_CONFIGURED`. With Aldo, agree service identities, trusted routes, snapshot/ACL fields, consent revocation, checkpoint durability and epoch/ownership rules before implementing internal register/checkpoint/claim and fallback deployment. Changing Cloud consent does not yet revoke Edge presence. Blocking, avatar uploads, messages, waveform, statistics, recommendations and deployment remain unfinished. Catalog/collection filtering is currently in memory; indexed SQL pagination is needed before scaling. See the original notes for the full plan.
