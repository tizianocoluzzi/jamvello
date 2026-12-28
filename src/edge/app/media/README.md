# `app/media`

Edge media caching & authorized audio delivery (to be implemented):
- Validation of short-lived Cloud-issued playback grants (scope, `song_id`, `asset_version`, expiry) before cache lookup.
- HTTP `200`/`206`/`416` byte-range serving for seekable `audio/mp4` (AAC-LC) assets.
- Authorized origin fetch on cache miss and cache hit/miss latency metrics.
