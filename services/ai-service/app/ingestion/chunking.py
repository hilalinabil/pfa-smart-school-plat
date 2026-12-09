"""Splits cleaned pages into overlapping chunks with LangChain's RecursiveCharacterTextSplitter.

Pages are split separately so every chunk keeps its page number (for citations); a sentence
crossing a page break is the accepted cost.
"""
from dataclasses import dataclass

from langchain_core.documents import Document
from langchain_text_splitters import RecursiveCharacterTextSplitter

# Paragraph, line, sentence, then word boundaries; French punctuation included.
_SEPARATORS = ["\n\n", "\n", ". ", "? ", "! ", "; ", ": ", ", ", " ", ""]
MIN_CHUNK_CHARACTERS = 20   # shorter fragments (page numbers, stray headers) carry no meaning


@dataclass(frozen=True)
class Chunk:
    index: int
    content: str
    page_number: int | None


def split_into_chunks(pages: list[Document], chunk_size: int, chunk_overlap: int) -> list[Chunk]:
    splitter = RecursiveCharacterTextSplitter(
        chunk_size=chunk_size, chunk_overlap=chunk_overlap, separators=_SEPARATORS,
        keep_separator="end", strip_whitespace=True)
    chunks: list[Chunk] = []
    for piece in splitter.split_documents(pages):
        if len(piece.page_content) < MIN_CHUNK_CHARACTERS:
            continue
        chunks.append(Chunk(len(chunks), piece.page_content, piece.metadata.get("page")))
    return chunks
