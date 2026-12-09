"""Event envelope (contracts/events/README.md), read tolerantly."""
import json
from dataclasses import dataclass
from datetime import UTC, datetime
from typing import Any
from uuid import UUID, uuid4

PRODUCER = "ingestion-worker"
EVENT_VERSION = 1


class MalformedEvent(ValueError):
    """The message cannot be understood: it goes to the dead-letter topic."""


@dataclass(frozen=True)
class Envelope:
    event_id: UUID
    event_type: str
    payload: dict[str, Any]
    correlation_id: str | None


def parse_envelope(raw: bytes | None) -> Envelope:
    try:
        data = json.loads(raw or b"")
        if not isinstance(data, dict):
            raise MalformedEvent("Envelope is not a JSON object")
        payload = data.get("payload")
        if not isinstance(payload, dict) or not isinstance(data.get("eventType"), str):
            raise MalformedEvent("Envelope without eventType or payload")
        return Envelope(UUID(str(data["eventId"])), data["eventType"], payload, data.get("correlationId"))
    except (json.JSONDecodeError, UnicodeDecodeError, KeyError, ValueError) as e:
        if isinstance(e, MalformedEvent):
            raise
        raise MalformedEvent(f"Unreadable envelope: {type(e).__name__}") from e


def new_envelope(event_type: str, payload: dict[str, Any], correlation_id: str | None) -> dict[str, Any]:
    return {
        "eventId": str(uuid4()),
        "eventType": event_type,
        "eventVersion": EVENT_VERSION,
        "occurredAt": datetime.now(UTC).isoformat(timespec="milliseconds").replace("+00:00", "Z"),
        "producer": PRODUCER,
        "correlationId": correlation_id,
        "payload": payload,
    }


def require(payload: dict[str, Any], field: str, kind: type) -> Any:
    value = payload.get(field)
    if not isinstance(value, kind) or isinstance(value, bool) and kind is int:
        raise MalformedEvent(f"Missing or invalid field {field}")
    return value


def require_uuid(payload: dict[str, Any], field: str) -> UUID:
    try:
        return UUID(require(payload, field, str))
    except ValueError as e:
        raise MalformedEvent(f"Invalid UUID in {field}") from e
