# `tests`

Verification & benchmarking suite (to be implemented):
- Spatial proximity unit/integration tests (TTL expiration, distance bucketing, opt-out enforcement).
- Concurrent Jam queue mutation, permission denial, and `op_id` deduplication tests.
- Media cache hit/miss, HTTP Range (`200`/`206`/`416`), and expired-grant rejection tests.
- Failover & recovery benchmarks (Edge -> Cloud fallback recovery time, p95 proximity latency, first-audio latency).
