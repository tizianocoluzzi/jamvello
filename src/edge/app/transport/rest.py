from typing import Annotated

from fastapi import APIRouter, Query, Request, Response

from app.core.auth import CurrentUser
from app.jams.schemas import JamCreate, JamPatch, RoomSnapshot
from app.presence.schemas import NearbyResponse, PresenceInput, PresenceResponse

router = APIRouter()


@router.put("/presence/me", response_model=PresenceResponse, tags=["Presence"])
async def put_presence(body: PresenceInput, request: Request, me: CurrentUser):
    return await request.app.state.presence.put_presence(me, body)


@router.delete("/presence/me", status_code=204, tags=["Presence"])
async def delete_presence(request: Request, me: CurrentUser):
    await request.app.state.presence.delete_presence(me.user_id)
    return Response(status_code=204)


@router.get("/nearby", response_model=NearbyResponse, tags=["Presence"])
async def get_nearby(
    request: Request,
    me: CurrentUser,
    radius_m: Annotated[int, Query(ge=50, le=3000)] = 3000,
):
    return await request.app.state.presence.find_nearby(me.user_id, radius_m)


@router.post("/jams", response_model=RoomSnapshot, status_code=201, tags=["Jams"])
async def create_jam(body: JamCreate, request: Request, me: CurrentUser):
    return await request.app.state.jams.create_jam(me, body)


@router.get("/jams/{jam_id}", response_model=RoomSnapshot, tags=["Jams"])
async def get_jam(jam_id: str, request: Request, me: CurrentUser):
    return await request.app.state.jams.get_jam(jam_id, viewer=me)


@router.patch("/jams/{jam_id}", response_model=RoomSnapshot, tags=["Jams"])
async def patch_jam(jam_id: str, body: JamPatch, request: Request, me: CurrentUser):
    return await request.app.state.jams.patch_jam(jam_id, me, body)


@router.delete("/jams/{jam_id}", status_code=204, tags=["Jams"])
async def delete_jam(jam_id: str, request: Request, me: CurrentUser):
    await request.app.state.jams.delete_jam(jam_id, me)
    return Response(status_code=204)


@router.post("/jams/{jam_id}/join", response_model=RoomSnapshot, tags=["Jams"])
async def join_jam(jam_id: str, request: Request, me: CurrentUser):
    return await request.app.state.jams.join_jam(jam_id, me)


@router.post("/jams/{jam_id}/leave", status_code=204, tags=["Jams"])
async def leave_jam(jam_id: str, request: Request, me: CurrentUser):
    await request.app.state.jams.leave_jam(jam_id, me)
    return Response(status_code=204)
