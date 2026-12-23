import logging
from contextlib import asynccontextmanager
from pathlib import Path
from uuid import uuid4

from alembic.script import ScriptDirectory
from fastapi import APIRouter, FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy import inspect, text

from app.auth import FirebaseVerifier
from app.config import Config
from app.db import make_engine
from app.errors import Error, fail, install_handlers
from app.listening import MemoryListening, RedisListening
from app.media import GCSMedia
from app.routers import catalog, friends, playlists, routing, users


def create_app(config: Config | None = None):
    config = config or Config()
    revision = ScriptDirectory(
        str(Path(__file__).resolve().parents[1] / "migrations")
    ).get_current_head()

    @asynccontextmanager
    async def lifespan(app):
        app.state.engine = make_engine(config.database_url)
        app.state.listening = (
            RedisListening(config.redis_url, config.listening_ttl_seconds, config.redis_key_prefix)
            if config.redis_url
            else MemoryListening(config.listening_ttl_seconds)
        )
        app.state.verifier = None
        app.state.media = GCSMedia(config) if config.gcs_bucket else None
        if config.auth_mode == "firebase" and config.firebase_project_id:
            app.state.verifier = FirebaseVerifier(config.firebase_project_id)
        if config.auth_mode == "dev":
            logging.getLogger("jamvello").warning("DEV AUTH enabled: fixed local tokens accepted")
        try:
            yield
        finally:
            app.state.engine.dispose()
            app.state.listening.close()
            if app.state.verifier:
                app.state.verifier.close()
            if app.state.media:
                app.state.media.close()

    app = FastAPI(
        title="JamVello Cloud API",
        version="1.0.0",
        lifespan=lifespan,
        description=(
            "Cloud profiles, catalog, playlists, friendships and authorized playback. "
            "Jam registry pending."
        ),
    )
    app.state.config = config
    install_handlers(app)
    app.add_middleware(
        CORSMiddleware,
        allow_origins=config.cors_origins,
        allow_methods=["GET", "PUT", "POST", "PATCH", "DELETE"],
        allow_headers=["Authorization", "Content-Type"],
        expose_headers=["X-Request-ID"],
    )

    @app.middleware("http")
    async def request_metadata(request: Request, call_next):
        request.state.request_id = str(uuid4())
        response = await call_next(request)
        response.headers["X-Request-ID"] = request.state.request_id
        response.headers["Cache-Control"] = "no-store"
        return response

    @app.get("/healthz", tags=["Health"])
    def health():
        return {"status": "ok"}

    @app.get("/readyz", tags=["Health"], responses={503: {"model": Error}})
    def ready(request: Request):
        with request.app.state.engine.connect() as connection:
            if not inspect(connection).has_table("alembic_version"):
                fail(503, "DATABASE_NOT_MIGRATED", "Run alembic upgrade head")
            current = connection.scalar(text("SELECT version_num FROM alembic_version"))
            if current != revision:
                fail(503, "DATABASE_NOT_MIGRATED", "Run alembic upgrade head")
            connection.execute(text("SELECT 1"))
        request.app.state.listening.ping()
        if config.auth_mode == "firebase" and request.app.state.verifier is None:
            fail(
                503, "AUTH_NOT_CONFIGURED", "Configure Firebase project and application credentials"
            )
        if request.app.state.verifier:
            request.app.state.verifier.ready()
        return {"status": "ready"}

    api = APIRouter(
        prefix="/api/v1",
        responses={status: {"model": Error} for status in (400, 401, 403, 404, 409, 422, 503)},
    )
    for router in (users.router, catalog.router, playlists.router, friends.router, routing.router):
        api.include_router(router)
    app.include_router(api)
    return app


app = create_app()
