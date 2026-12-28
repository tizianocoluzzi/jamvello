# `app/core`

Shared Edge service foundation (to be implemented):
- Environment/runtime configuration (Edge ID, Cloud base URL, Redis URL, TTLs, auth mode).
- Firebase ID token & local dev token verification matching `src/backend`.
- Unified error contract (`{error: {code, message, request_id}}`) and `/healthz` + `/readyz` probes.
