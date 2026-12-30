import logging
from contextlib import asynccontextmanager
from uuid import uuid4

from fastapi import APIRouter, FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware

from app.core.auth import FirebaseVerifier
from app.core.config import EdgeConfig
from app.core.errors import Error, fail, install_handlers
from app.core.redis_client import EdgeRedis
from app.jams.service import JamService
from app.presence.service import PresenceService
from app.transport import rest, ws


def create_app(config: EdgeConfig | None = None) -> FastAPI:
    config = config or EdgeConfig()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        app.state.redis = EdgeRedis(config.redis_url, prefix=config.redis_key_prefix)
        app.state.presence = PresenceService(app.state.redis, config.presence_ttl_seconds)
        app.state.jams = JamService(app.state.redis, app.state.presence)
        app.state.verifier = None

        if config.auth_mode == "firebase" and config.firebase_project_id:
            app.state.verifier = FirebaseVerifier(config.firebase_project_id)
        if config.auth_mode == "dev":
            logging.getLogger("jamvello.edge").warning(
                "DEV AUTH enabled on Edge (%s): fixed local tokens accepted", config.edge_id
            )
        try:
            yield
        finally:
            await app.state.redis.close()
            if app.state.verifier:
                app.state.verifier.close()

    app = FastAPI(
        title="JamVello Edge Live Service",
        version="1.0.0",
        lifespan=lifespan,
        description=(
            "Edge proximity discovery (Redis GEO), live Jam rooms (REST + WebSockets), "
            "and future authorized media cache."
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
    async def health():
        return {"status": "ok", "edge_id": config.edge_id}

    @app.get("/readyz", tags=["Health"], responses={503: {"model": Error}})
    async def ready(request: Request):
        await request.app.state.redis.ping()
        if config.auth_mode == "firebase" and request.app.state.verifier is None:
            fail(
                503,
                "AUTH_NOT_CONFIGURED",
                "Configure Firebase project and application credentials",
            )
        if request.app.state.verifier:
            request.app.state.verifier.ready()
        return {"status": "ready", "edge_id": config.edge_id}

    api = APIRouter(
        prefix="/api/v1",
        responses={code: {"model": Error} for code in (400, 401, 403, 404, 409, 422, 503)},
    )
    api.include_router(rest.router)
    api.include_router(ws.router)
    app.include_router(api)

    return app


app = create_app()
