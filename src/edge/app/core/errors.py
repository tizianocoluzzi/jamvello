import logging

from fastapi import Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import BaseModel
from starlette.exceptions import HTTPException


class ErrorDetail(BaseModel):
    code: str
    message: str
    request_id: str


class Error(BaseModel):
    error: ErrorDetail


class APIError(Exception):
    def __init__(self, status: int, code: str, message: str):
        self.status = status
        self.code = code
        self.message = message


def fail(status: int, code: str, message: str):
    raise APIError(status, code, message)


def install_handlers(app):
    def build_response(request: Request, status: int, code: str, message: str) -> JSONResponse:
        request_id = getattr(request.state, "request_id", "unknown")
        headers = {"WWW-Authenticate": "Bearer"} if status == 401 else {}
        return JSONResponse(
            status_code=status,
            content={"error": {"code": code, "message": message, "request_id": request_id}},
            headers=headers,
        )

    @app.exception_handler(APIError)
    async def api_error(request: Request, exc: APIError):
        return build_response(request, exc.status, exc.code, exc.message)

    @app.exception_handler(RequestValidationError)
    async def validation_error(request: Request, exc: RequestValidationError):
        malformed = any(err["type"] == "json_invalid" for err in exc.errors())
        return build_response(
            request,
            400 if malformed else 422,
            "MALFORMED_JSON" if malformed else "VALIDATION_ERROR",
            "Malformed JSON" if malformed else "Request does not match the API schema",
        )

    @app.exception_handler(HTTPException)
    async def http_error(request: Request, exc: HTTPException):
        return build_response(request, exc.status_code, "HTTP_ERROR", str(exc.detail))

    @app.exception_handler(Exception)
    async def unexpected_error(request: Request, exc: Exception):
        request_id = getattr(request.state, "request_id", "unknown")
        logging.getLogger("jamvello.edge").error(
            "Unhandled %s; request_id=%s", type(exc).__name__, request_id
        )
        response = build_response(request, 500, "INTERNAL_ERROR", "An unexpected error occurred")
        response.headers["X-Request-ID"] = request_id
        response.headers["Cache-Control"] = "no-store"
        return response
