"""Applies document.events to ai_db (contracts/events/document.events.md, "How the Ingestion Worker
applies these events"). One call = one event; the caller retries on :class:`TemporaryFailure`.
"""
import logging
import time
from pathlib import Path
from typing import Any
from uuid import UUID

import psycopg
from langchain_core.embeddings import Embeddings

from app.config import Settings
from app.db.connection import connect
from app.embeddings.factory import EmbeddingConfigurationError
from app.ingestion import store
from app.ingestion.errors import IngestionError
from app.ingestion.pipeline import PreparedDocument, prepare_document
from app.worker import metrics, outbox
from app.worker.envelope import Envelope, MalformedEvent, require, require_uuid

log = logging.getLogger(__name__)

VISIBILITIES = {"PUBLIC", "RESTRICTED"}
HANDLED = {"DocumentProcessingRequested", "DocumentAccessChanged", "DocumentMetadataUpdated", "DocumentDeleted"}


class TemporaryFailure(Exception):
    """Worth retrying (model runtime or database briefly unavailable, file not visible yet)."""


def _access(payload: dict[str, Any]) -> tuple[str, str | None]:
    visibility = require(payload, "visibility", str)
    if visibility not in VISIBILITIES:
        raise MalformedEvent("Invalid visibility")
    department = payload.get("departmentCode")
    if department is not None and not isinstance(department, str):
        raise MalformedEvent("Invalid departmentCode")
    return visibility, department


class EventHandler:
    def __init__(self, settings: Settings, embeddings: Embeddings):
        self.settings = settings
        self.conninfo = settings.database_url()
        self.embeddings = embeddings
        self.storage_root = Path(settings.document_storage_path)

    # ------------------------------------------------------------------ entry points

    def handle(self, envelope: Envelope) -> str:
        """Returns the outcome (for logs and metrics). Raises MalformedEvent or TemporaryFailure."""
        if envelope.event_type not in HANDLED:
            return "ignored"
        if self._already_processed(envelope.event_id):
            return "duplicate"
        match envelope.event_type:
            case "DocumentProcessingRequested":
                return self._index(envelope)
            case "DocumentAccessChanged":
                document_id = require_uuid(envelope.payload, "documentId")
                visibility, department = _access(envelope.payload)
                return self._in_transaction(envelope, lambda conn: (
                    store.update_access(conn, document_id, visibility, department), "access-updated")[1])
            case "DocumentMetadataUpdated":
                document_id = require_uuid(envelope.payload, "documentId")
                title = require(envelope.payload, "title", str)
                category = require(envelope.payload, "categoryCode", str)
                return self._in_transaction(envelope, lambda conn: (
                    store.update_metadata(conn, document_id, title, category), "metadata-updated")[1])
            case "DocumentDeleted":
                document_id = require_uuid(envelope.payload, "documentId")
                return self._in_transaction(envelope, lambda conn: (
                    store.delete_document(conn, document_id), "deleted")[1])
        raise AssertionError(envelope.event_type)

    def give_up(self, envelope: Envelope, error: Exception) -> None:
        """Retries exhausted on a temporary failure. For an indexing request, tell document-service
        (FAILED, retryable) so staff can resubmit later; other events go to the dead-letter topic."""
        if envelope.event_type != "DocumentProcessingRequested":
            raise error
        facts = self._facts(envelope.payload)
        self._finish(envelope, facts, None, IngestionError(
            "The indexing service is temporarily unavailable; resubmit the document later",
            retryable=True))

    # ------------------------------------------------------------------ indexing

    def _facts(self, payload: dict[str, Any]) -> store.DocumentFacts:
        version = require(payload, "versionNumber", int)
        if version < 1:
            raise MalformedEvent("Invalid versionNumber")
        visibility, department = _access(payload)
        return store.DocumentFacts(
            document_id=require_uuid(payload, "documentId"), version_number=version,
            title=require(payload, "title", str), filename=require(payload, "filename", str),
            category_code=require(payload, "categoryCode", str), visibility=visibility,
            department_code=department, sha256=require(payload, "sha256", str))

    def _index(self, envelope: Envelope) -> str:
        payload = envelope.payload
        facts = self._facts(payload)
        storage_key = require(payload, "storageKey", str)
        content_type = require(payload, "contentType", str)

        if self._newer_version_indexed(facts):
            self._in_transaction(envelope, lambda conn: None)
            return "stale"

        started = time.monotonic()
        try:
            prepared = prepare_document(self.storage_root, storage_key, content_type, facts.sha256,
                                        self.embeddings, self.settings.chunk_size, self.settings.chunk_overlap)
        except IngestionError as e:
            if e.retryable:
                raise TemporaryFailure(e.reason) from e
            return self._finish(envelope, facts, None, e)
        except EmbeddingConfigurationError:
            raise                                      # wrong configuration: stop, do not mark FAILED
        except Exception as e:                         # model runtime unreachable, timeouts, ...
            raise TemporaryFailure(f"Embedding failed: {type(e).__name__}") from e
        outcome = self._finish(envelope, facts, prepared, None)
        metrics.DURATION.observe(time.monotonic() - started)
        return outcome

    def _finish(self, envelope: Envelope, facts: store.DocumentFacts,
                prepared: PreparedDocument | None, failure: IngestionError | None) -> str:
        def apply(conn: psycopg.Connection) -> str:
            current = store.indexed_version(conn, facts.document_id)       # row lock
            if current is not None and current > facts.version_number:
                return "stale"                         # a newer version won the race
            key = str(facts.document_id)
            if failure is None:
                store.replace_document(conn, facts, prepared, self.settings.embedding_model)
                outbox.append(conn, outbox.RESULTS_TOPIC, key, "DocumentIndexed", {
                    "documentId": key, "versionNumber": facts.version_number,
                    "chunkCount": len(prepared.chunks)}, envelope.correlation_id)
                metrics.DOCUMENTS.labels("indexed").inc()
                metrics.CHUNKS.inc(len(prepared.chunks))
                log.info("Indexed document %s v%d: %d chunks", key, facts.version_number, len(prepared.chunks))
                return "indexed"
            outbox.append(conn, outbox.RESULTS_TOPIC, key, "DocumentProcessingFailed", {
                "documentId": key, "versionNumber": facts.version_number,
                "reason": failure.reason[:1000], "retryable": failure.retryable}, envelope.correlation_id)
            metrics.DOCUMENTS.labels("failed").inc()
            log.warning("Indexing failed for document %s v%d: %s", key, facts.version_number, failure.reason)
            return "failed"
        return self._in_transaction(envelope, apply)

    # ------------------------------------------------------------------ helpers

    def _already_processed(self, event_id: UUID) -> bool:
        try:
            with psycopg.connect(self.conninfo) as conn:
                return conn.execute("SELECT 1 FROM processed_event WHERE event_id = %s",
                                    (event_id,)).fetchone() is not None
        except psycopg.OperationalError as e:
            raise TemporaryFailure("Database unavailable") from e

    def _newer_version_indexed(self, facts: store.DocumentFacts) -> bool:
        try:
            with psycopg.connect(self.conninfo) as conn:
                row = conn.execute("SELECT version_number FROM indexed_document WHERE document_id = %s",
                                   (facts.document_id,)).fetchone()
        except psycopg.OperationalError as e:
            raise TemporaryFailure("Database unavailable") from e
        return row is not None and row[0] > facts.version_number

    def _in_transaction(self, envelope: Envelope, work) -> str:
        """Runs ``work`` and records the event as processed, in one transaction."""
        try:
            with connect(self.conninfo) as conn:
                inserted = conn.execute("""
                    INSERT INTO processed_event (event_id, event_type, processed_at) VALUES (%s, %s, now())
                    ON CONFLICT (event_id) DO NOTHING""", (envelope.event_id, envelope.event_type)).rowcount
                if not inserted:
                    conn.rollback()
                    return "duplicate"                 # another delivery got here first
                outcome = work(conn)
                return outcome or "skipped"
        except psycopg.OperationalError as e:
            raise TemporaryFailure("Database unavailable") from e
