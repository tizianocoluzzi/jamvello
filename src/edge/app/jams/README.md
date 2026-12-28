# `app/jams`

Live Jam room state & mutation engine (to be implemented):
- Room lifecycle (create, snapshot read, host settings update, join/leave, end room).
- Server-side permission & ACL enforcement (`JamVisibility`, `QueuePolicy`, host vs. participant roles).
- Serialized, race-free queue and playback mutations with `epoch`/`version` concurrency control and `op_id` idempotency deduplication.
