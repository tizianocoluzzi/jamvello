import asyncio
import json
import time
from contextlib import suppress
from uuid import uuid4

from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from pydantic import ValidationError

from app.core.auth import AuthUser, extract_bearer_token, resolve_authenticated_user
from app.core.errors import APIError
from app.jams.schemas import WSCommand, WSEvent

router = APIRouter()


async def _forward_pubsub(websocket: WebSocket, pubsub, user_id: str) -> None:
    """Relay events from Redis Pub/Sub and auto-close when room ends or user leaves."""
    while True:
        message = await pubsub.get_message(ignore_subscribe_messages=True, timeout=0.5)
        if not message or message.get("type") != "message":
            continue
        data = message.get("data")
        if not isinstance(data, str):
            continue

        await websocket.send_text(data)
        with suppress(json.JSONDecodeError):
            parsed = json.loads(data)
            ev_type = parsed.get("type")
            if ev_type == "room.closed":
                await websocket.close(code=1000, reason="ROOM_CLOSED")
                return
            if ev_type == "error":
                code = parsed.get("payload", {}).get("error", {}).get("code")
                if code == "EPOCH_CONFLICT":
                    await websocket.close(code=4409, reason="EPOCH_CONFLICT")
                    return
            if ev_type == "room.updated":
                members = parsed.get("payload", {}).get("members", [])
                if not any(m.get("user_id") == user_id for m in members):
                    await websocket.close(code=4403, reason="LEFT_ROOM")
                    return


async def _heartbeat_watchdog(
    websocket: WebSocket,
    user: AuthUser,
    activity: dict[str, float],
    ping_interval: float,
    pong_timeout: float,
) -> None:
    """Detect half-open zombie mobile sockets via Ping/Pong and enforce JWT expiry."""
    loop = asyncio.get_running_loop()
    while True:
        await asyncio.sleep(ping_interval)

        if user.token_expires_at is not None and time.time() >= user.token_expires_at:
            with suppress(Exception):
                await websocket.close(code=4401, reason="TOKEN_EXPIRED")
            return

        ping_sent_at = loop.time()
        try:
            await websocket.send_text(json.dumps({"type": "ping"}))
        except Exception:
            return

        await asyncio.sleep(pong_timeout)
        if activity["last_seen"] < ping_sent_at:
            with suppress(Exception):
                await websocket.close(code=4408, reason="PING_TIMEOUT")
            return


@router.websocket("/jams/{jam_id}/ws")
async def jam_websocket(websocket: WebSocket, jam_id: str):
    app = websocket.app
    token = extract_bearer_token(websocket.headers.get("authorization"))

    try:
        user = await resolve_authenticated_user(app, token)
    except APIError as exc:
        await websocket.close(code=4401, reason=exc.code)
        return

    try:
        snapshot = await app.state.jams.get_jam(jam_id)
    except APIError as exc:
        await websocket.close(code=4404, reason=exc.code)
        return

    if not any(m.user_id == user.user_id for m in snapshot.members):
        await websocket.close(code=4403, reason="NOT_A_MEMBER")
        return

    await websocket.accept()

    # Subscribe BEFORE sending the initial snapshot so no concurrent event is missed.
    pubsub = app.state.redis.client.pubsub()
    channel = app.state.jams.events_channel(jam_id)
    await pubsub.subscribe(channel)

    loop = asyncio.get_running_loop()
    activity = {"last_seen": loop.time()}
    config = app.state.config

    listener_task = asyncio.create_task(_forward_pubsub(websocket, pubsub, user.user_id))
    watchdog_task = asyncio.create_task(
        _heartbeat_watchdog(
            websocket,
            user,
            activity,
            config.ws_ping_interval_seconds,
            config.ws_pong_timeout_seconds,
        )
    )

    try:
        initial = WSEvent(
            type="snapshot",
            op_id=None,
            epoch=snapshot.epoch,
            version=snapshot.version,
            payload=snapshot.model_dump(mode="json"),
        )
        await websocket.send_text(initial.model_dump_json())

        while True:
            raw_text = await websocket.receive_text()
            activity["last_seen"] = loop.time()
            request_id = str(uuid4())

            try:
                data = json.loads(raw_text)
            except json.JSONDecodeError:
                current = await app.state.jams.get_jam(jam_id)
                err = app.state.jams.build_error_event(
                    None,
                    current.epoch,
                    current.version,
                    "MALFORMED_JSON",
                    "Malformed JSON",
                    request_id,
                )
                await websocket.send_text(err.model_dump_json())
                continue

            if isinstance(data, dict) and data.get("type") == "ping":
                await websocket.send_text(json.dumps({"type": "pong"}))
                continue
            if isinstance(data, dict) and data.get("type") == "pong":
                continue

            try:
                command = WSCommand.model_validate(data)
            except ValidationError:
                current = await app.state.jams.get_jam(jam_id)
                op_id = data.get("op_id") if isinstance(data, dict) else None
                err = app.state.jams.build_error_event(
                    op_id if isinstance(op_id, str) else None,
                    current.epoch,
                    current.version,
                    "VALIDATION_ERROR",
                    "Command does not match WSCommand schema",
                    request_id,
                )
                await websocket.send_text(err.model_dump_json())
                continue

            try:
                outcome, event = await app.state.jams.apply_ws_command(
                    jam_id, user, command, request_id
                )
            except APIError as exc:
                err = app.state.jams.build_error_event(
                    command.op_id,
                    command.epoch,
                    command.version,
                    exc.code,
                    exc.message,
                    request_id,
                )
                await websocket.send_text(err.model_dump_json())
                continue

            if outcome == "DIRECT":
                await websocket.send_text(event.model_dump_json())
    except (WebSocketDisconnect, RuntimeError):
        pass
    finally:
        for task in (listener_task, watchdog_task):
            task.cancel()
            with suppress(asyncio.CancelledError):
                await task
        with suppress(Exception):
            await pubsub.unsubscribe(channel)
            await pubsub.aclose()
