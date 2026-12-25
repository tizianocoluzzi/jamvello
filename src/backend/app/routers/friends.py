from fastapi import APIRouter, Request, Response
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError

from app import models as m
from app import schemas as s
from app.dependencies import DB, CurrentUser, Paging
from app.errors import fail
from app.services import friend_page, friendship, require, visible

router = APIRouter(prefix="/friends", tags=["Friends"])


@router.get("", response_model=s.Page[s.FriendView])
def get_friends(
    request: Request, db: DB, me: CurrentUser, paging: Paging, status: s.FriendStatus = "ACCEPTED"
):
    return friend_page(request, db, me, status, paging)


@router.post(
    "/requests",
    response_model=s.Friendship,
    status_code=201,
    responses={200: {"model": s.Friendship}},
)
def send_request(body: s.FriendRequest, response: Response, db: DB, me: CurrentUser):
    if body.target_user_id == me.user_id:
        fail(422, "INVALID_FRIEND", "Cannot send a friend request to yourself")
    existing = friendship(db, me.user_id, body.target_user_id)
    if existing:
        response.status_code = 200
        return existing
    other = require(db, m.User, body.target_user_id)
    if not visible(db, me.user_id, other.user_id, other.profile_visibility):
        fail(404, "NOT_FOUND", "Profile not found")
    if not visible(db, other.user_id, me.user_id, me.profile_visibility):
        fail(
            403, "PROFILE_NOT_VISIBLE", "Make your profile visible before sending a friend request"
        )
    low, high = sorted([me.user_id, other.user_id])
    relation = m.Friendship(
        requester_id=me.user_id, recipient_id=other.user_id, pair_low=low, pair_high=high
    )
    db.add(relation)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        existing = friendship(db, me.user_id, body.target_user_id)
        if existing is None:
            raise
        response.status_code = 200
        return existing
    return relation


@router.patch("/requests/{friendship_id}", response_model=s.Friendship)
def decide(friendship_id: str, body: s.FriendDecision, db: DB, me: CurrentUser):
    relation = db.scalar(
        select(m.Friendship).where(m.Friendship.friendship_id == friendship_id).with_for_update()
    )
    if relation is None or me.user_id not in (relation.requester_id, relation.recipient_id):
        fail(404, "NOT_FOUND", "Friend request not found")
    if relation.recipient_id != me.user_id:
        fail(403, "FORBIDDEN", "Only the recipient can accept or decline a request")
    if relation.status == body.status:
        return relation
    if relation.status != "PENDING":
        fail(409, "REQUEST_RESOLVED", "Friend request has already been resolved")
    relation.status, relation.updated_at = body.status, m.now()
    db.commit()
    return relation


@router.delete("/{friendship_id}", status_code=204)
def remove_friend(friendship_id: str, db: DB, me: CurrentUser):
    relation = require(db, m.Friendship, friendship_id)
    if me.user_id not in (relation.requester_id, relation.recipient_id):
        fail(404, "NOT_FOUND", "Friendship not found")
    db.delete(relation)
    db.commit()
    return Response(status_code=204)
