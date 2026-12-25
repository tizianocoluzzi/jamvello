from fastapi import APIRouter, Request, Response
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError

from app import models as m
from app import schemas as s
from app.auth import Identity
from app.dependencies import DB, CurrentUser
from app.errors import fail
from app.services import (
    apply_profile,
    friendship,
    listening,
    me_dto,
    require,
    song_dto,
    visible,
)

router = APIRouter(prefix="/users", tags=["Profiles"])


@router.put("/me", response_model=s.Me, responses={201: {"model": s.Me}})
def put_me(body: s.ProfileCreate, request: Request, response: Response, uid: Identity, db: DB):
    me = db.scalar(select(m.User).where(m.User.firebase_uid == uid))
    if me is None:
        me = m.User(firebase_uid=uid)
        apply_profile(me, body)
        db.add(me)
        try:
            db.commit()
            response.status_code = 201
        except IntegrityError:
            db.rollback()
            me = db.scalar(select(m.User).where(m.User.firebase_uid == uid))
            if me is None:
                raise
    # Existing PUT is an idempotent bootstrap; PATCH is the explicit update operation.
    return me_dto(request, db, me)


@router.get("/me", response_model=s.Me)
def get_me(request: Request, db: DB, me: CurrentUser):
    return me_dto(request, db, me)


@router.patch("/me", response_model=s.Me)
def patch_me(body: s.ProfilePatch, request: Request, db: DB, me: CurrentUser):
    apply_profile(me, body)
    db.commit()
    return me_dto(request, db, me)


@router.get("/me/settings", response_model=s.Settings, tags=["Settings"])
def get_settings(me: CurrentUser):
    return me


@router.patch("/me/settings", response_model=s.Settings, tags=["Settings"])
def patch_settings(body: s.SettingsPatch, db: DB, me: CurrentUser):
    for key, value in body.model_dump(exclude_unset=True).items():
        setattr(me, key, value)
    db.commit()
    return me


@router.put("/me/listening", response_model=s.NowListening, tags=["Listening"])
def put_listening(body: s.ListeningInput, request: Request, db: DB, me: CurrentUser):
    song = require(db, m.Song, body.song_id)
    if body.position_ms > song.duration_ms:
        fail(422, "INVALID_POSITION", "position_ms exceeds the song duration")
    value = body.model_dump() | {"updated_at": m.now()}
    request.app.state.listening.put(me.user_id, value)
    return s.NowListening(
        song=song_dto(song),
        state=body.state,
        position_ms=body.position_ms,
        updated_at=value["updated_at"],
    )


@router.delete("/me/listening", status_code=204)
def delete_listening(request: Request, me: CurrentUser):
    request.app.state.listening.delete(me.user_id)
    return Response(status_code=204)


@router.get("/{user_id}", response_model=s.ProfileView)
def get_profile(user_id: str, request: Request, db: DB, me: CurrentUser):
    user = require(db, m.User, user_id)
    if not visible(db, me.user_id, user_id, user.profile_visibility):
        fail(404, "NOT_FOUND", "Profile not found")
    relation = friendship(db, me.user_id, user_id)
    relationship = "NONE"
    if user_id == me.user_id:
        relationship = "SELF"
    elif relation and relation.status == "ACCEPTED":
        relationship = "FRIEND"
    elif relation and relation.status == "PENDING":
        relationship = (
            "PENDING_OUTGOING" if relation.requester_id == me.user_id else "PENDING_INCOMING"
        )
    return s.ProfileView(
        profile=s.User.model_validate(user),
        relationship=relationship,
        currently_listening=listening(request, db, user, me),
    )
