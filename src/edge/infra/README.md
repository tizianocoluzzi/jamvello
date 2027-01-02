# `infra`

Deployment and edge-node infrastructure configuration (to be implemented):
- Container build (`Dockerfile`) reusable for both Edge nodes and Cloud fallback deployment.
- Local/Edge composition (`compose.yaml`) bundling the live service, Redis, and optional reverse-proxy/media cache (e.g., Nginx/Caddy).
- Monitoring/benchmarking hooks for latency, cache hit ratio, and failover recovery time.
