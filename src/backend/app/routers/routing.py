from datetime import UTC, datetime, timedelta

from fastapi import APIRouter, Request

from app import schemas as s
from app.dependencies import CurrentUser
from app.errors import fail

router = APIRouter(tags=["Service routing"])


@router.post(
    "/edge/discover",
    response_model=s.EdgeAssignment,
    description="Static configured assignment for integration; no health/geographic routing yet.",
)
def discover(body: s.EdgeDiscover, request: Request, me: CurrentUser):
    config = request.app.state.config
    if body.lat is not None and not me.discovery_enabled:
        fail(403, "DISCOVERY_DISABLED", "Enable discovery before sending location")
    if not config.fallback_url:
        fail(
            503, "LIVE_SERVICE_NOT_CONFIGURED", "The Cloud fallback live service is not configured"
        )
    # Never store GPS coordinates. Region may select a manually configured development Edge.
    use_edge = config.edge_url and (not config.edge_region or body.region == config.edge_region)
    return s.EdgeAssignment(
        edge_id=config.edge_id if use_edge else None,
        edge_url=config.edge_url if use_edge else None,
        fallback_url=config.fallback_url,
        expires_at=datetime.now(UTC) + timedelta(seconds=60),
    )


@router.get(
    "/jams/{jam_id}/route",
    response_model=s.RoomRoute,
    description="Contract reserved. Authoritative registry and room ACL integration are pending.",
)
def room_route(jam_id: str, me: CurrentUser):
    fail(503, "REGISTRY_NOT_CONFIGURED", "Authoritative Jam routing is not implemented yet")
