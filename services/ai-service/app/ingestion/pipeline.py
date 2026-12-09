"""File -> clean chunks -> vectors (README "AI context: RAG design", ingestion steps 1-4).

Storing is separate (``app/ingestion/store.py``) so that the slow part (extraction, embedding)
runs outside any database transaction.
"""
import hashlib
import logging
from dataclasses import dataclass
from pathlib import Path

from langchain_core.embeddings import Embeddings

from app.ingestion.chunking import Chunk, split_into_chunks
from app.ingestion.cleaning import clean_text
from app.ingestion.errors import IngestionError
from app.ingestion.loaders import loader_for

log = logging.getLogger(__name__)

EMBEDDING_BATCH = 32
_STORAGE_KEY_CHARS = set("abcdefghijklmnopqrstuvwxyz0123456789-/")


@dataclass(frozen=True)
class PreparedDocument:
    chunks: list[Chunk]
    vectors: list[list[float]]


def resolve_storage_key(storage_root: Path, storage_key: str) -> Path:
    """The key comes from an event: never let it leave the storage directory."""
    if (not storage_key or not set(storage_key) <= _STORAGE_KEY_CHARS or ".." in storage_key
            or storage_key.startswith("/")):
        raise IngestionError("Invalid storage key")
    root = storage_root.resolve()
    path = (root / storage_key).resolve()
    if root not in path.parents:
        raise IngestionError("Invalid storage key")
    return path


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as file:
        for block in iter(lambda: file.read(1 << 16), b""):
            digest.update(block)
    return digest.hexdigest()


def extract_chunks(path: Path, content_type: str, expected_sha256: str | None,
                   chunk_size: int, chunk_overlap: int) -> list[Chunk]:
    if not path.is_file():
        # Retryable: the volume may not be mounted yet, or the file is still being moved.
        raise IngestionError("The file was not found in document storage", retryable=True)
    if expected_sha256 and sha256_of(path) != expected_sha256.lower():
        raise IngestionError("The stored file does not match its checksum")
    pages = []
    for page in loader_for(path, content_type).lazy_load():
        page.page_content = clean_text(page.page_content)
        if page.page_content:
            pages.append(page)
    chunks = split_into_chunks(pages, chunk_size, chunk_overlap)
    if not chunks:
        raise IngestionError("No extractable text (scanned image?)")
    return chunks


def embed_chunks(embeddings: Embeddings, chunks: list[Chunk]) -> list[list[float]]:
    vectors: list[list[float]] = []
    for start in range(0, len(chunks), EMBEDDING_BATCH):
        batch = chunks[start:start + EMBEDDING_BATCH]
        vectors.extend(embeddings.embed_documents([c.content for c in batch]))
    return vectors


def prepare_document(storage_root: Path, storage_key: str, content_type: str,
                     expected_sha256: str | None, embeddings: Embeddings,
                     chunk_size: int, chunk_overlap: int) -> PreparedDocument:
    path = resolve_storage_key(storage_root, storage_key)
    chunks = extract_chunks(path, content_type, expected_sha256, chunk_size, chunk_overlap)
    return PreparedDocument(chunks, embed_chunks(embeddings, chunks))
