"""EventHandler against a real ai_db (pgvector), without Kafka."""
import json
import uuid

import psycopg
import pytest

from app.db.startup import prepare_database
from app.embeddings.factory import create_embeddings
from app.worker.envelope import MalformedEvent, parse_envelope
from app.worker.handler import EventHandler, TemporaryFailure
from tests.support import DOCX, PDF, TXT, as_bytes, envelope, processing_requested, settings_for


@pytest.fixture
def ctx(conninfo, tmp_path):
    settings = settings_for(conninfo, tmp_path)
    prepare_database(settings)
    return settings, EventHandler(settings, create_embeddings(settings)), tmp_path


def handle(handler, event):
    return handler.handle(parse_envelope(as_bytes(event)))


def rows(conninfo, sql, *args):
    with psycopg.connect(conninfo) as conn:
        return conn.execute(sql, args).fetchall()


def results(conninfo):
    return [json.loads(r[0]) for r in rows(conninfo, "SELECT payload FROM outbox_event ORDER BY created_at")]


def test_indexes_a_document_and_reports_it(ctx, conninfo):
    _, handler, storage = ctx
    event = processing_requested(storage, "reglements/reglement-des-examens.pdf", PDF, title="Règlement")
    assert handle(handler, event) == "indexed"

    document_id = event["payload"]["documentId"]
    chunks = rows(conninfo, "SELECT count(*), min(page_number), bool_and(visibility = 'PUBLIC') "
                            "FROM document_chunk WHERE document_id = %s", document_id)[0]
    assert chunks[0] > 0 and chunks[1] == 1 and chunks[2] is True
    [result] = results(conninfo)
    assert result["eventType"] == "DocumentIndexed"
    assert result["producer"] == "ingestion-worker"
    assert result["correlationId"] == "test-correlation"
    assert result["payload"] == {"documentId": document_id, "versionNumber": 1, "chunkCount": chunks[0]}
    assert rows(conninfo, "SELECT embedding_model FROM indexed_document")[0][0] == "fake-test-model"


def test_each_event_is_applied_once(ctx, conninfo):
    _, handler, storage = ctx
    event = processing_requested(storage, "inscription-procedures/demande-de-releve-de-notes.txt", TXT)
    assert handle(handler, event) == "indexed"
    assert handle(handler, event) == "duplicate"
    assert len(results(conninfo)) == 1


def test_scanned_pdf_is_reported_as_failed(ctx, conninfo):
    _, handler, storage = ctx
    event = processing_requested(storage, "formulaires/attestation-scannee.pdf", PDF)
    assert handle(handler, event) == "failed"
    [result] = results(conninfo)
    assert result["eventType"] == "DocumentProcessingFailed"
    assert result["payload"]["reason"] == "No extractable text (scanned image?)"
    assert result["payload"]["retryable"] is False
    assert rows(conninfo, "SELECT count(*) FROM document_chunk")[0][0] == 0


def test_a_new_version_replaces_the_chunks_and_an_old_one_is_ignored(ctx, conninfo):
    _, handler, storage = ctx
    document_id = uuid.uuid4()
    handle(handler, processing_requested(storage, "reglements/reglement-des-examens.pdf", PDF, document_id, 1))
    handle(handler, processing_requested(storage, "inscription-procedures/demande-de-releve-de-notes.txt",
                                         TXT, document_id, 2))
    assert rows(conninfo, "SELECT DISTINCT version_number FROM document_chunk") == [(2,)]
    late = processing_requested(storage, "reglements/reglement-des-examens.pdf", PDF, document_id, 1)
    assert handle(handler, late) == "stale"
    assert rows(conninfo, "SELECT DISTINCT version_number FROM document_chunk") == [(2,)]
    assert len(results(conninfo)) == 2          # no result for the stale request


def test_access_change_updates_every_chunk(ctx, conninfo):
    _, handler, storage = ctx
    event = processing_requested(storage, "reglements/charte-vie-universitaire.docx", DOCX)
    handle(handler, event)
    document_id = event["payload"]["documentId"]
    handle(handler, envelope("DocumentAccessChanged", {
        "documentId": document_id, "visibility": "RESTRICTED", "departmentCode": "info",
        "previousVisibility": "PUBLIC", "previousDepartmentCode": None, "changedBy": str(uuid.uuid4())}))
    assert rows(conninfo, "SELECT DISTINCT visibility, department_code FROM document_chunk") == [("RESTRICTED", "info")]
    assert rows(conninfo, "SELECT visibility, department_code FROM indexed_document") == [("RESTRICTED", "info")]


def test_metadata_update_and_deletion(ctx, conninfo):
    _, handler, storage = ctx
    event = processing_requested(storage, "inscription-procedures/demande-de-releve-de-notes.txt", TXT)
    handle(handler, event)
    document_id = event["payload"]["documentId"]
    handle(handler, envelope("DocumentMetadataUpdated", {
        "documentId": document_id, "title": "Nouveau titre", "description": None,
        "categoryCode": "formulaires", "updatedBy": str(uuid.uuid4())}))
    assert rows(conninfo, "SELECT title, category_code FROM indexed_document") == [("Nouveau titre", "formulaires")]
    assert handle(handler, envelope("DocumentDeleted", {"documentId": document_id,
                                                        "deletedBy": str(uuid.uuid4())})) == "deleted"
    assert rows(conninfo, "SELECT count(*) FROM document_chunk")[0][0] == 0


def test_unknown_event_types_are_ignored(ctx):
    _, handler, _ = ctx
    assert handle(handler, envelope("DocumentUploaded", {"documentId": str(uuid.uuid4())})) == "ignored"


@pytest.mark.parametrize("payload", [
    {"versionNumber": 1},
    {"documentId": "not-a-uuid", "visibility": "PUBLIC"},
])
def test_malformed_payloads_are_rejected(ctx, payload):
    _, handler, _ = ctx
    with pytest.raises(MalformedEvent):
        handle(handler, envelope("DocumentAccessChanged", payload))


def test_malformed_envelopes_are_rejected():
    for raw in (b"not json", b"[]", b'{"eventId": "x", "eventType": "A", "payload": {}}', None):
        with pytest.raises(MalformedEvent):
            parse_envelope(raw)


def test_embedding_runtime_down_is_temporary_then_reported_retryable(conninfo, tmp_path):
    settings = settings_for(conninfo, tmp_path, embedding_provider="ollama", embedding_model="embeddinggemma",
                            embedding_base_url="http://127.0.0.1:9")     # nothing listens there
    prepare_database(settings)
    handler = EventHandler(settings, create_embeddings(settings))
    event = parse_envelope(as_bytes(processing_requested(tmp_path, "reglements/reglement-des-examens.pdf", PDF)))
    with pytest.raises(TemporaryFailure, match="Embedding failed"):
        handler.handle(event)
    handler.give_up(event, TemporaryFailure("x"))
    [result] = results(conninfo)
    assert result["eventType"] == "DocumentProcessingFailed"
    assert result["payload"]["retryable"] is True
    assert "temporarily unavailable" in result["payload"]["reason"]
