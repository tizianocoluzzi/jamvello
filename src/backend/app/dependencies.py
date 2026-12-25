from typing import Annotated

from fastapi import Depends, Query, Request
from sqlalchemy import select, text
from sqlalchemy.orm import Session

from app import models as m
from app.auth import Identity
from app.db import session_for
from app.errors import fail


def get_db(request: Request):
    with session_for(request.app.state.engine) as session:
        if session.bind.dialect.name == "sqlite" and request.method in {
            "POST",
            "PUT",
            "PATCH",
            "DELETE",
        }:
            # SQLite has no SELECT FOR UPDATE; serialize local writes before reading shared state.
            session.execute(text("BEGIN IMMEDIATE"))
        yield session


DB = Annotated[Session, Depends(get_db)]


def get_me(uid: Identity, db: DB):
    user = db.scalar(select(m.User).where(m.User.firebase_uid == uid))
    if user is None:
        fail(404, "PROFILE_REQUIRED", "Create your profile with PUT /api/v1/users/me")
    return user


CurrentUser = Annotated[m.User, Depends(get_me)]


class Pagination:
    def __init__(
        self,
        cursor: Annotated[str | None, Query(max_length=1000)] = None,
        limit: Annotated[int, Query(ge=1, le=100)] = 20,
    ):
        self.cursor, self.limit = cursor, limit


Paging = Annotated[Pagination, Depends()]
