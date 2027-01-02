# `app/transport`

Frontend <-> Edge communication adapters (protocol TBD):
- HTTP/REST endpoints for discrete requests (presence, nearby discovery, Jam lifecycle).
- Real-time session channel adapter (e.g., WebSockets, Server-Sent Events, gRPC streams, or MQTT bridge).
- Connection authentication, heartbeats/liveness, event fan-out, and reconnect/resync handling.
