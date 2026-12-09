"""Helpers shared by the worker and API tests."""
import hashlib
import json
import shutil
import uuid
from pathlib import Path

from app.config import Settings

SAMPLES = Path(__file__).resolve().parents[3] / "samples" / "documents"
PDF = "application/pdf"
DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
TXT = "text/plain"


# Complete test configuration: Settings has no defaults for environment-specific values.
BASE = dict(postgres_host="unused", postgres_port=5432, ai_db_name="unused", ai_db_user="unused",
            ai_db_password="test-only", embedding_provider="fake", embedding_model="fake-test-model",
            embedding_dimensions=768, kafka_bootstrap_servers="unused:9092",
            document_storage_path="/nonexistent", jwt_issuer="identity-service",
            llm_provider="fake", llm_model="fake-chat-model",
            jwt_jwks_uri="http://unused/.well-known/jwks.json")


def make_settings(**overrides) -> Settings:
    return Settings(**(BASE | overrides))


def settings_for(conninfo: str, storage: Path, **overrides) -> Settings:
    params = dict(p.split("=", 1) for p in conninfo.split())
    values = dict(postgres_host=params["host"], postgres_port=int(params["port"]),
                  ai_db_name=params["dbname"], ai_db_user=params["user"], ai_db_password=params["password"],
                  embedding_provider="fake", embedding_model="fake-test-model",
                  document_storage_path=str(storage), worker_max_attempts=2,
                  worker_retry_backoff_seconds=0.01)
    values.update(overrides)
    return make_settings(**values)


def store_sample(storage: Path, sample: str) -> tuple[str, str]:
    """Copies a sample into the storage layout; returns (storageKey, sha256)."""
    key = f"2026/12/{uuid.uuid4()}"
    target = storage / key
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy(SAMPLES / sample, target)
    return key, hashlib.sha256(target.read_bytes()).hexdigest()


def envelope(event_type: str, payload: dict, event_id: uuid.UUID | None = None) -> dict:
    return {"eventId": str(event_id or uuid.uuid4()), "eventType": event_type, "eventVersion": 1,
            "occurredAt": "2026-12-09T10:00:00Z", "producer": "document-service",
            "correlationId": "test-correlation", "payload": payload}


def processing_requested(storage: Path, sample: str, content_type: str, document_id: uuid.UUID | None = None,
                         version: int = 1, visibility: str = "PUBLIC", department: str | None = None,
                         title: str = "Titre", category: str = "reglements") -> dict:
    key, sha = store_sample(storage, sample)
    return envelope("DocumentProcessingRequested", {
        "documentId": str(document_id or uuid.uuid4()), "versionNumber": version, "storageKey": key,
        "contentType": content_type, "sha256": sha, "filename": Path(sample).name, "title": title,
        "categoryCode": category, "visibility": visibility, "departmentCode": department,
        "reason": "UPLOAD", "requestedBy": str(uuid.uuid4())})


def as_bytes(event: dict) -> bytes:
    return json.dumps(event).encode()


class RecordingChatModel:
    """Builds a LangChain chat model that records the messages it receives and replies with
    ``reply`` (or raises ``error``)."""

    @staticmethod
    def create(reply: str = "", error: Exception | None = None):
        from langchain_core.language_models import BaseChatModel
        from langchain_core.messages import AIMessage
        from langchain_core.outputs import ChatGeneration, ChatResult

        class _Model(BaseChatModel):
            calls: list = []

            @property
            def _llm_type(self) -> str:
                return "recording"

            def _generate(self, messages, stop=None, run_manager=None, **kwargs):
                self.calls.append(messages)
                if error is not None:
                    raise error
                return ChatResult(generations=[ChatGeneration(message=AIMessage(reply))])
        return _Model(calls=[])
