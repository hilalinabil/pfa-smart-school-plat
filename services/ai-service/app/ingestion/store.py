"""Writes to ai_db for the Ingestion Worker. Every function runs inside the caller's transaction."""
from dataclasses import dataclass
from uuid import UUID, uuid4

import psycopg
from pgvector import Vector

from app.ingestion.pipeline import PreparedDocument


@dataclass(frozen=True)
class DocumentFacts:
    """What the worker copies from DocumentProcessingRequested (contracts/events/document.events.md)."""
    document_id: UUID
    version_number: int
    title: str
    filename: str
    category_code: str
    visibility: str
    department_code: str | None
    sha256: str


def indexed_version(conn: psycopg.Connection, document_id: UUID) -> int | None:
    row = conn.execute("SELECT version_number FROM indexed_document WHERE document_id = %s FOR UPDATE",
                       (document_id,)).fetchone()
    return row[0] if row else None


def replace_document(conn: psycopg.Connection, facts: DocumentFacts, prepared: PreparedDocument,
                     embedding_model: str) -> None:
    """The new version's chunks replace all earlier ones, atomically (readers never see a mix)."""
    conn.execute("DELETE FROM document_chunk WHERE document_id = %s", (facts.document_id,))
    conn.execute("""
        INSERT INTO indexed_document (document_id, version_number, title, filename, category_code,
            visibility, department_code, sha256, chunk_count, embedding_model, indexed_at, updated_at)
        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, now(), now())
        ON CONFLICT (document_id) DO UPDATE SET
            version_number = EXCLUDED.version_number, title = EXCLUDED.title,
            filename = EXCLUDED.filename, category_code = EXCLUDED.category_code,
            visibility = EXCLUDED.visibility, department_code = EXCLUDED.department_code,
            sha256 = EXCLUDED.sha256, chunk_count = EXCLUDED.chunk_count,
            embedding_model = EXCLUDED.embedding_model, indexed_at = now(), updated_at = now()""",
        (facts.document_id, facts.version_number, facts.title, facts.filename, facts.category_code,
         facts.visibility, facts.department_code, facts.sha256, len(prepared.chunks), embedding_model))
    with conn.cursor() as cur:
        cur.executemany("""
            INSERT INTO document_chunk (id, document_id, version_number, chunk_index, content,
                page_number, visibility, department_code, embedding)
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)""",
            [(uuid4(), facts.document_id, facts.version_number, chunk.index, chunk.content,
              chunk.page_number, facts.visibility, facts.department_code, Vector(vector))
             for chunk, vector in zip(prepared.chunks, prepared.vectors, strict=True)])


def update_access(conn: psycopg.Connection, document_id: UUID, visibility: str,
                  department_code: str | None) -> int:
    """Returns the number of chunks updated. One statement: no window with mixed rules."""
    conn.execute("""UPDATE indexed_document SET visibility = %s, department_code = %s, updated_at = now()
                    WHERE document_id = %s""", (visibility, department_code, document_id))
    return conn.execute("""UPDATE document_chunk SET visibility = %s, department_code = %s
                           WHERE document_id = %s""",
                        (visibility, department_code, document_id)).rowcount


def update_metadata(conn: psycopg.Connection, document_id: UUID, title: str, category_code: str) -> None:
    conn.execute("""UPDATE indexed_document SET title = %s, category_code = %s, updated_at = now()
                    WHERE document_id = %s""", (title, category_code, document_id))


def delete_document(conn: psycopg.Connection, document_id: UUID) -> int:
    """Removes the document and (cascade) its chunks. Returns the number of documents removed."""
    return conn.execute("DELETE FROM indexed_document WHERE document_id = %s", (document_id,)).rowcount
