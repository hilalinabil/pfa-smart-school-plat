"""Uniform error body, same shape as the API Gateway and the Spring services:
``{timestamp, status, error, message, path, requestId, fieldErrors?}``."""
from datetime import UTC, datetime
from http import HTTPStatus

from fastapi import Request
from fastapi.responses import JSONResponse


class ApiError(Exception):
    def __init__(self, status: int, message: str, headers: dict[str, str] | None = None):
        self.status = status
        self.message = message
        self.headers = headers


def error_response(request: Request, status: int, message: str, field_errors=None,
                   headers: dict[str, str] | None = None) -> JSONResponse:
    body = {
        "timestamp": datetime.now(UTC).isoformat(timespec="milliseconds").replace("+00:00", "Z"),
        "status": status,
        "error": HTTPStatus(status).phrase,
        "message": message,
        "path": request.url.path,
        "requestId": getattr(request.state, "request_id", None),
    }
    if field_errors:
        body["fieldErrors"] = field_errors
    return JSONResponse(body, status_code=status, headers=headers)
