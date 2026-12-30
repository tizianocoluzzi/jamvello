import asyncio
import json
from contextlib import suppress
from uuid import uuid4

from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from pydantic import ValidationError

from app.core.auth import extract_bearer_token, verify_raw_token
from app.core.errors import APIError
from app.jams.schemas import WSCommand, WSEvent

router = APIRouter()


async def _forward_pubsub(websocket: WebSocket, pubsub) -> None:
    """Relay events published on Redis Pub/Sub to this connected WebSocket client."""
    while True:
        message = await pubsub.get_message(ignore_subscribe_messages=True, timeout=1.0)
        if message and message.get("type") == "message":
            data = message.get("data")
            if isinstance(data, str):
                await websocket.send_text(data)


@router.websocket("/jams/{jam_id}/ws")
async def jam_websocket(websocket: WebSocket, jam_id: str):
    app = websocket.app
    token = extract_bearer_token(websocket.headers.get("authorization"))

    try:
        user = verify_raw_token(app, token)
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
    listener_task = asyncio.create_task(_forward_pubsub(websocket, pubsub))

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
            request_id = str(uuid4())
            try:
                data = json.loads(raw_text)
            except json.JSONDecodeError:
                current = await app.state.jams.get_jam(jam_id)
                err = app.state.jams._error_event(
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

            try:
                command = WSCommand.model_validate(data)
            except ValidationError:
                current = await app.state.jams.get_jam(jam_id)
                op_id = data.get("op_id") if isinstance(data, dict) else None
                err = app.state.jams._error_event(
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
                err = app.state.jams._error_event(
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
    except WebSocketDisconnect:
        pass
    finally:
        listener_task.cancel()
        with suppress(asyncio.CancelledError):
            await listener_task
        with suppress(Exception):
            await pubsub.unsubscribe(channel)
            await pubsub.aclose()
