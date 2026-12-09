"""Vector search with the access filter inside the query (README §7.2 step 6).

pgvector 0.8 iterative index scans keep scanning the HNSW index until enough rows pass the
filter, so a user who may read few documents still gets ``top_k`` results when they exist.
"""
from dataclasses import dataclass
from uuid import UUID

from pgvector import Vector
from psycopg_pool import ConnectionPool

from app.retrieval.access import CallerAccess

_SEARCH = """
SELECT c.id, c.document_id, c.version_number, c.chunk_index, c.content, c.page_number,
       d.title, d.filename, d.category_code, 1 - (c.embedding <=> %(query)s) AS score
FROM document_chunk c
JOIN indexed_document d ON d.document_id = c.document_id
WHERE (
        (c.visibility = 'PUBLIC' AND %(reads_public)s)
     OR (c.visibility = 'RESTRICTED' AND %(reads_restricted)s
         AND (c.department_code IS NULL OR %(unscoped)s OR c.department_code = ANY(%(departments)s::text[])))
      )
  AND (%(categories)s::text[] IS NULL OR d.category_code = ANY(%(categories)s::text[]))
ORDER BY c.embedding <=> %(query)s
LIMIT %(top_k)s
"""


@dataclass(frozen=True)
class RetrievedChunk:
    chunk_id: UUID
    document_id: UUID
    version_number: int
    chunk_index: int
    content: str
    page_number: int | None
    title: str
    filename: str
    category_code: str
    score: float


class ChunkSearch:
    def __init__(self, pool: ConnectionPool, ef_search: int = 100):
        self.pool = pool
        self.ef_search = int(ef_search)

    def search(self, query_vector: list[float], access: CallerAccess, top_k: int,
               categories: list[str] | None = None) -> list[RetrievedChunk]:
        if not access.reads_anything:
            return []
        params = access.sql_parameters() | {
            "query": Vector(query_vector), "top_k": top_k, "categories": categories or None}
        with self.pool.connection() as conn, conn.transaction():
            conn.execute("SET LOCAL hnsw.iterative_scan = strict_order")
            conn.execute(f"SET LOCAL hnsw.ef_search = {self.ef_search}")
            rows = conn.execute(_SEARCH, params).fetchall()
        return [RetrievedChunk(*row[:9], score=float(row[9])) for row in rows]
