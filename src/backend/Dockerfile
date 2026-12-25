FROM ghcr.io/astral-sh/uv:0.12.19 AS uv
FROM python:3.13-slim AS base
COPY --from=uv /uv /usr/local/bin/uv
WORKDIR /app
COPY pyproject.toml uv.lock ./
RUN uv sync --frozen --no-dev
COPY app ./app
COPY migrations ./migrations
COPY alembic.ini ./
COPY scripts ./scripts
RUN useradd --uid 10001 --create-home app

FROM base AS test
RUN uv sync --frozen --group dev
COPY tests ./tests
COPY openapi.json ./
ENV PYTHONDONTWRITEBYTECODE=1
USER app
CMD [".venv/bin/pytest", "-q", "--integration", "-p", "no:cacheprovider"]

FROM base AS runtime
USER app
EXPOSE 8000
CMD [".venv/bin/uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
