# `app/cloud_sync`

Edge <-> Cloud coordination & failover client (to be implemented):
- Service-authenticated calls to Cloud control plane (`/internal/jams/register`, `/checkpoint`, `/claim`).
- Epoch/ownership enforcement to prevent split-brain writes during Edge outage and Cloud fallback recovery.
- Consent/profile/friendship policy synchronization or caching from Cloud.
