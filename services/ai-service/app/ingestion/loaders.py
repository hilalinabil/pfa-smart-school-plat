"""Text extraction for the three accepted types (document-service accepts PDF, DOCX, TXT only).

Each loader implements LangChain's ``BaseLoader`` and yields ``Document`` objects. They are our own
small classes on ``pypdf`` and ``docx2txt`` because ``langchain-community`` (which had them) is
being retired upstream. Metadata: ``page`` (1-based) for PDF pages.
"""
import logging
from collections.abc import Iterator
from pathlib import Path

from langchain_core.document_loaders import BaseLoader
from langchain_core.documents import Document

from app.ingestion.errors import IngestionError

log = logging.getLogger(__name__)

PDF = "application/pdf"
DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
TXT = "text/plain"


class PdfLoader(BaseLoader):
    def __init__(self, path: Path):
        self.path = path

    def lazy_load(self) -> Iterator[Document]:
        from pypdf import PdfReader
        from pypdf.errors import PdfReadError
        try:
            reader = PdfReader(self.path)
            if reader.is_encrypted:
                raise IngestionError("The PDF is password-protected")
            for number, page in enumerate(reader.pages, start=1):
                yield Document(page_content=page.extract_text() or "", metadata={"page": number})
        except PdfReadError as e:
            raise IngestionError("The PDF file is damaged or unreadable") from e


class DocxLoader(BaseLoader):
    def __init__(self, path: Path):
        self.path = path

    def lazy_load(self) -> Iterator[Document]:
        import zipfile

        import docx2txt
        try:
            text = docx2txt.process(str(self.path))
        except (zipfile.BadZipFile, KeyError) as e:
            raise IngestionError("The DOCX file is damaged or unreadable") from e
        yield Document(page_content=text or "", metadata={})


class TextLoader(BaseLoader):
    """UTF-8 first, then Windows-1252 (document-service accepts any 8-bit encoding; French
    documents written on Windows are common). Latin-1 is the last resort: it never fails."""

    def __init__(self, path: Path):
        self.path = path

    def lazy_load(self) -> Iterator[Document]:
        raw = self.path.read_bytes()
        for encoding in ("utf-8-sig", "cp1252", "latin-1"):
            try:
                text = raw.decode(encoding)
                break
            except UnicodeDecodeError:
                continue
        yield Document(page_content=text, metadata={})


LOADERS: dict[str, type[BaseLoader]] = {PDF: PdfLoader, DOCX: DocxLoader, TXT: TextLoader}


def loader_for(path: Path, content_type: str) -> BaseLoader:
    loader = LOADERS.get(content_type)
    if loader is None:
        raise IngestionError(f"Unsupported content type {content_type}")
    return loader(path)
