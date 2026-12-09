import uuid

import psycopg
import pytest

from app.db.embedding_config import EmbeddingConfig, EmbeddingModelMismatch, ensure_embedding_config
from app.db.migrate import migrate

GEMMA = EmbeddingConfig("ollama", "embeddinggemma", 768)


def _column_size(conninfo):
    with psycopg.connect(conninfo) as conn:
        return conn.execute("""SELECT atttypmod FROM pg_attribute
            WHERE attrelid = 'document_chunk'::regclass AND attname = 'embedding'""").fetchone()[0]


def _stored(conninfo):
    with psycopg.connect(conninfo) as conn:
        return EmbeddingConfig(*conn.execute(
            "SELECT provider, model, dimensions FROM embedding_config").fetchone())


def _add_chunk(conninfo, dims):
    doc = uuid.uuid4()
    with psycopg.connect(conninfo) as conn:
        conn.execute("""INSERT INTO indexed_document VALUES (%s, 1, 't', 'f.txt', 'c', 'PUBLIC', NULL,
                        'x', 1, 'embeddinggemma', now(), now())""", (doc,))
        conn.execute("""INSERT INTO document_chunk (id, document_id, version_number, chunk_index, content,
                        visibility, embedding) VALUES (%s, %s, 1, 0, 'x', 'PUBLIC', %s)""",
                     (uuid.uuid4(), doc, "[" + ",".join(["0.1"] * dims) + "]"))


@pytest.fixture
def db(conninfo):
    migrate(conninfo, placeholders={"embedding_dimensions": 768})
    return conninfo


def test_first_start_records_the_model(db):
    ensure_embedding_config(db, GEMMA)
    assert _stored(db) == GEMMA


def test_same_model_served_by_another_runtime_is_accepted(db):
    ensure_embedding_config(db, GEMMA)
    _add_chunk(db, 768)
    ensure_embedding_config(db, EmbeddingConfig("openai-compatible", "embeddinggemma", 768))
    assert _stored(db).provider == "openai-compatible"


def test_another_model_with_no_chunks_resizes_the_column(db):
    ensure_embedding_config(db, GEMMA)
    ensure_embedding_config(db, EmbeddingConfig("openai-compatible", "bge-m3", 1024))
    assert _stored(db).model == "bge-m3"
    assert _column_size(db) == 1024
    _add_chunk(db, 1024)        # the rebuilt index accepts the new size


def test_another_model_with_chunks_refuses_to_start(db):
    ensure_embedding_config(db, GEMMA)
    _add_chunk(db, 768)
    with pytest.raises(EmbeddingModelMismatch, match="Re-index"):
        ensure_embedding_config(db, EmbeddingConfig("openai-compatible", "bge-m3", 1024))
    assert _stored(db) == GEMMA
