"""End-to-end client simulator against the live Edge stack (Nginx -> FastAPI -> Redis).

Run inside the test container or any Python environment with httpx + websockets:
    EDGE_HTTP_URL=http://127.0.0.1:8082 EDGE_WS_URL=ws://127.0.0.1:8082 \
        python tests/simulate_client.py
"""

import asyncio
import json
import os
from datetime import UTC, datetime

import httpx
import websockets

HTTP_BASE = os.getenv("EDGE_HTTP_URL", "http://127.0.0.1:8082")
WS_BASE = os.getenv("EDGE_WS_URL", "ws://127.0.0.1:8082")


async def main():
    async with httpx.AsyncClient(base_url=HTTP_BASE, timeout=5.0) as http:
        health = (await http.get("/healthz")).json()
        ready = (await http.get("/readyz")).json()
        print(f"[1] Health={health} | Ready={ready}")

        now = datetime.now(UTC).isoformat().replace("+00:00", "Z")
        await http.put(
            "/api/v1/presence/me",
            headers={"Authorization": "Bearer dev-1"},
            json={"lat": 41.9033, "lon": 12.5145, "observed_at": now, "current_song_id": "s42"},
        )
        await http.put(
            "/api/v1/presence/me",
            headers={"Authorization": "Bearer dev-2"},
            json={"lat": 41.9045, "lon": 12.5160, "observed_at": now, "current_song_id": "s43"},
        )
        nearby = (
            await http.get(
                "/api/v1/nearby?radius_m=3000",
                headers={"Authorization": "Bearer dev-1"},
            )
        ).json()
        print(f"[2] Nearby for dev-1: {nearby}")

        jam = (
            await http.post(
                "/api/v1/jams",
                headers={"Authorization": "Bearer dev-1"},
                json={
                    "name": "Live Edge Demo Jam",
                    "visibility": "NEARBY_PUBLIC",
                    "queue_policy": "PARTICIPANTS",
                    "initial_song_ids": ["s42"],
                },
            )
        ).json()
        jam_id = jam["jam"]["jam_id"]
        joined = (
            await http.post(
                f"/api/v1/jams/{jam_id}/join",
                headers={"Authorization": "Bearer dev-2"},
            )
        ).json()
        print(
            f"[3] Jam {jam_id} ready at version={joined['version']} "
            f"with {len(joined['members'])} members"
        )

    ws_url = f"{WS_BASE}/api/v1/jams/{jam_id}/ws"
    host_headers = {"Authorization": "Bearer dev-1"}
    guest_headers = {"Authorization": "Bearer dev-2"}
    async with (
        websockets.connect(ws_url, additional_headers=host_headers) as ws_host,
        websockets.connect(ws_url, additional_headers=guest_headers) as ws_guest,
    ):
        snap_h = json.loads(await ws_host.recv())
        snap_g = json.loads(await ws_guest.recv())
        print(
            f"[4] Both connected via Nginx WS | "
            f"initial versions: dev-1={snap_h['version']}, dev-2={snap_g['version']}"
        )

        await ws_guest.send(
            json.dumps(
                {
                    "type": "queue.add",
                    "op_id": "sim-op-1",
                    "epoch": snap_g["epoch"],
                    "version": snap_g["version"],
                    "payload": {"song_id": "s43"},
                }
            )
        )
        ev_g = json.loads(await ws_guest.recv())
        ev_h = json.loads(await ws_host.recv())
        songs_h = [item["song_id"] for item in ev_h["payload"]["queue"]]
        songs_g = [item["song_id"] for item in ev_g["payload"]["queue"]]
        print(
            f"[5] Broadcast received! dev-1 sees {songs_h} (v{ev_h['version']}), "
            f"dev-2 sees {songs_g} (v{ev_g['version']})"
        )
        assert songs_h == ["s42", "s43"] and songs_g == ["s42", "s43"]
        print("[OK] Full Nginx -> FastAPI -> Redis REST + WebSocket simulation succeeded!")


if __name__ == "__main__":
    asyncio.run(main())
