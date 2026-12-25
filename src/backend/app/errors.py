import logging

from fastapi import Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import BaseModel
from sqlalchemy.exc import IntegrityError, OperationalError
from starlette.exceptions import HTTPException


class ErrorDetail(BaseModel):
    code: str
    message: str
    request_id: str


class Error(BaseModel):
    error: ErrorDetail


class APIError(Exception):
    def __init__(self, status: int, code: str, message: str):
        self.status, self.code, self.message = status, code, message


def fail(status: int, code: str, message: str):
    raise APIError(status, code, message)


def install_handlers(app):
    def response(request, status, code, message):
        headers = {"WWW-Authenticate": "Bearer"} if status == 401 else {}
        return JSONResponse(
            status_code=status,
            content={
                "error": {"code": code, "message": message, "request_id": request.state.request_id}
            },
            headers=headers,
        )

    @app.exception_handler(APIError)
    async def api_error(request: Request, exc: APIError):
        return response(request, exc.status, exc.code, exc.message)

    @app.exception_handler(RequestValidationError)
    async def validation(request: Request, exc: RequestValidationError):
        malformed = any(e["type"] == "json_invalid" for e in exc.errors())
        return response(
            request,
            400 if malformed else 422,
            "MALFORMED_JSON" if malformed else "VALIDATION_ERROR",
            "Malformed JSON" if malformed else "Request does not match the API schema",
        )

    @app.exception_handler(HTTPException)
    async def http_error(request: Request, exc: HTTPException):
        return response(request, exc.status_code, "HTTP_ERROR", str(exc.detail))

    @app.exception_handler(IntegrityError)
    async def conflict(request: Request, exc: IntegrityError):
        return response(request, 409, "CONFLICT", "A unique value or relationship already exists")

    @app.exception_handler(OperationalError)
    async def unavailable(request: Request, exc: OperationalError):
        return response(request, 503, "DATABASE_UNAVAILABLE", "Database is unavailable")

    @app.exception_handler(Exception)
    async def unexpected(request: Request, exc: Exception):
        logging.getLogger("jamvello").error(
            "Unhandled %s; request_id=%s", type(exc).__name__, request.state.request_id
        )
        result = response(request, 500, "INTERNAL_ERROR", "An unexpected error occurred")
        result.headers["X-Request-ID"] = request.state.request_id
        result.headers["Cache-Control"] = "no-store"
        return result
