import os
from pathlib import Path
from uuid import uuid4

import pytest
from alembic import command
from alembic.config import Config as AlembicConfig
from fastapi.testclient import TestClient
from redis import Redis
from sqlalchemy.engine import make_url
from sqlalchemy.schema import CreateSchema, DropSchema

from app.config import Config
from app.db import make_engine, session_for
from app.main import create_app
from app.seed import seed

ROOT = Path(__file__).resolve().parents[1]


def pytest_addoption(parser):
    parser.addoption("--integration", action="store_true", help="Run against PostgreSQL and Redis")
    parser.addoption("--live-cloud", action="store_true", help="Run opt-in Firebase/GCS checks")


def pytest_collection_modifyitems(config, items):
    for item in items:
        for marker, option in (("integration", "--integration"), ("live_cloud", "--live-cloud")):
            if marker in item.keywords and not config.getoption(option):
                item.add_marker(pytest.mark.skip(reason=f"Requires {option}"))


@pytest.fixture
def settings(tmp_path, monkeypatch, request):
    url = f"sqlite:///{tmp_path / 'test.db'}"
    schema = f"test_{uuid4().hex}"
    admin = None
    redis_url = None
    if request.config.getoption("--integration"):
        database_url = os.environ.get("TEST_DATABASE_URL")
        redis_url = os.environ.get("TEST_REDIS_URL")
        if not database_url or not redis_url:
            pytest.fail("--integration requires TEST_DATABASE_URL and TEST_REDIS_URL")
        parsed = make_url(database_url)
        if parsed.drivername != "postgresql+psycopg" or parsed.database != "jamvello_test":
            pytest.fail("Use the isolated jamvello_test PostgreSQL database")
        admin = make_engine(database_url)
        with admin.begin() as connection:
            connection.execute(CreateSchema(schema))
        url = parsed.update_query_dict({"options": f"-csearch_path={schema}"}).render_as_string(
            hide_password=False
        )
    monkeypatch.setenv("DATABASE_URL", url)
    monkeypatch.setenv("APP_ENV", "test")
    monkeypatch.setenv("AUTH_MODE", "dev")
    config = Config(
        _env_file=None,
        database_url=url,
        auth_mode="dev",
        app_env="test",
        redis_url=redis_url,
        redis_key_prefix=schema,
        firebase_project_id=None,
        gcs_bucket=None,
    )
    try:
        command.upgrade(AlembicConfig(str(ROOT / "alembic.ini")), "head")
        engine = make_engine(url)
        with session_for(engine) as db:
            seed(db)
        engine.dispose()
        yield config
    finally:
        if admin:
            with admin.begin() as connection:
                connection.execute(DropSchema(schema, cascade=True))
            admin.dispose()
        if redis_url:
            with Redis.from_url(redis_url) as redis:
                keys = list(redis.scan_iter(match=f"{schema}:*"))
                if keys:
                    redis.delete(*keys)


@pytest.fixture
def client(settings):
    with TestClient(create_app(settings)) as client:
        yield client


def headers(name="chrision"):
    return {"Authorization": f"Bearer dev-{name}"}


def register(client, name="chrision", public=True):
    result = client.put(
        "/api/v1/users/me",
        headers=headers(name),
        json={"username": name, "display_name": name.title()},
    )
    assert result.status_code in (200, 201), result.text
    if public:
        result = client.patch(
            "/api/v1/users/me/settings",
            headers=headers(name),
            json={"profile_visibility": "PUBLIC"},
        )
        assert result.status_code == 200, result.text
    return client.get("/api/v1/users/me", headers=headers(name)).json()["profile"]["user_id"]
