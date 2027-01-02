# `app/presence`

Spatial proximity & discovery module (to be implemented):
- Consented GPS heartbeat ingestion and explicit opt-out/removal (`PUT`/`DELETE /presence/me`).
- Expiring presence storage (e.g., Redis GEO + TTL expiry) to purge stale user locations automatically.
- Radius discovery (`<= 3 km`) with visibility filtering and privacy-preserving distance buckets (`UNDER_500M`, `500M_TO_1KM`, `1KM_TO_3KM`).
