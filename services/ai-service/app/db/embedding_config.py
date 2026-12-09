"""Keeps the stored vectors and the configured embedding model consistent.

Called at startup by both processes, after the migrations. Rules:

* first start: record the configured provider, model and size;
* same model and size: nothing to do (the provider may change, e.g. the same model served by
  another runtime);
* other model or size **and no chunks stored**: follow the configuration (resize the column
  and rebuild the index if needed);
* other model or size **with chunks stored**: refuse to start. Mixing vectors of two models
  gives meaningless search results; the documents must be re-indexed with the new model first.
"""
import logging
from dataclasses import dataclass

import psycopg

log = logging.getLogger(__name__)

_LOCK_ID = 0x5F_A1_DB_02


class EmbeddingModelMismatch(RuntimeError):
    pass


@dataclass(frozen=True)
class EmbeddingConfig:
    provider: str
    model: str
    dimensions: int


def ensure_embedding_config(conninfo: str, wanted: EmbeddingConfig) -> None:
    with psycopg.connect(conninfo) as conn:
        conn.execute("SELECT pg_advisory_xact_lock(%s)", (_LOCK_ID,))
        row = conn.execute("SELECT provider, model, dimensions FROM embedding_config").fetchone()
        if row is None:
            _resize_if_needed(conn, wanted.dimensions)
            conn.execute("""INSERT INTO embedding_config (provider, model, dimensions, updated_at)
                            VALUES (%s, %s, %s, now())""",
                         (wanted.provider, wanted.model, wanted.dimensions))
            log.info("Embedding model recorded: %s (%s, %d dimensions)",
                     wanted.model, wanted.provider, wanted.dimensions)
            return
        stored = EmbeddingConfig(*row)
        if (stored.model, stored.dimensions) == (wanted.model, wanted.dimensions):
            if stored.provider != wanted.provider:
                conn.execute("UPDATE embedding_config SET provider = %s, updated_at = now()",
                             (wanted.provider,))
            return
        chunks = conn.execute("SELECT count(*) FROM document_chunk").fetchone()[0]
        if chunks:
            raise EmbeddingModelMismatch(
                f"ai_db holds {chunks} chunks embedded with {stored.model!r} "
                f"({stored.dimensions} dimensions), but the configuration asks for "
                f"{wanted.model!r} ({wanted.dimensions} dimensions). Re-index the documents with "
                "the new model, or set the previous model back.")
        _resize_if_needed(conn, wanted.dimensions)
        conn.execute("""UPDATE embedding_config
                        SET provider = %s, model = %s, dimensions = %s, updated_at = now()""",
                     (wanted.provider, wanted.model, wanted.dimensions))
        log.info("Embedding model changed (no chunks stored): %s -> %s", stored.model, wanted.model)


def _resize_if_needed(conn: psycopg.Connection, dimensions: int) -> None:
    current = conn.execute("""
        SELECT atttypmod FROM pg_attribute
        WHERE attrelid = 'document_chunk'::regclass AND attname = 'embedding'""").fetchone()[0]
    if current == dimensions:
        return
    # Only reached with an empty document_chunk table.
    conn.execute("DROP INDEX IF EXISTS ix_document_chunk_embedding")
    conn.execute(f"ALTER TABLE document_chunk ALTER COLUMN embedding TYPE vector({int(dimensions)})")
    conn.execute("""CREATE INDEX ix_document_chunk_embedding
                    ON document_chunk USING hnsw (embedding vector_cosine_ops)""")
    log.info("Embedding column resized from %d to %d dimensions", current, dimensions)
