"""Ingestion pipeline on the repository's sample documents (samples/documents) and edge cases."""
import hashlib
import shutil
from pathlib import Path

import pytest
from langchain_core.embeddings import DeterministicFakeEmbedding

from app.ingestion.chunking import split_into_chunks
from app.ingestion.cleaning import clean_text
from app.ingestion.errors import IngestionError
from app.ingestion.loaders import DOCX, PDF, TXT
from app.ingestion.pipeline import extract_chunks, prepare_document, resolve_storage_key

SAMPLES = Path(__file__).resolve().parents[3] / "samples" / "documents"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


@pytest.mark.parametrize("file,content_type,expected", [
    ("reglements/reglement-des-examens.pdf", PDF, "rattrapage"),
    ("reglements/charte-vie-universitaire.docx", DOCX, "étudiant"),
    ("inscription-procedures/demande-de-releve-de-notes.txt", TXT, "relevé de notes"),
    ("vie-etudiante/guide-de-la-bibliotheque.txt", TXT, "bibliothèque"),   # Windows-1252
])
def test_extracts_french_text_from_every_type(file, content_type, expected):
    path = SAMPLES / file
    chunks = extract_chunks(path, content_type, sha(path), 1000, 150)
    text = " ".join(c.content for c in chunks).lower()
    assert expected in text
    assert "�" not in text                      # no decoding garbage
    assert [c.index for c in chunks] == list(range(len(chunks)))


def test_pdf_chunks_keep_their_page_number():
    path = SAMPLES / "examens-calendrier/calendrier-universitaire-2026-2027.pdf"
    chunks = extract_chunks(path, PDF, None, 1000, 150)
    assert all(c.page_number is not None and c.page_number >= 1 for c in chunks)


def test_scanned_pdf_has_no_extractable_text():
    path = SAMPLES / "formulaires/attestation-scannee.pdf"
    with pytest.raises(IngestionError, match="No extractable text") as error:
        extract_chunks(path, PDF, sha(path), 1000, 150)
    assert error.value.retryable is False


def test_checksum_mismatch_is_refused():
    path = SAMPLES / "reglements/reglement-des-examens.pdf"
    with pytest.raises(IngestionError, match="checksum"):
        extract_chunks(path, PDF, "0" * 64, 1000, 150)


def test_damaged_files_give_a_readable_reason(tmp_path):
    pdf = tmp_path / "bad.pdf"
    pdf.write_bytes(b"%PDF-1.7\nnot really a pdf")
    with pytest.raises(IngestionError, match="damaged"):
        extract_chunks(pdf, PDF, None, 1000, 150)
    docx = tmp_path / "bad.docx"
    docx.write_bytes(b"PK\x03\x04 broken zip")
    with pytest.raises(IngestionError, match="damaged"):
        extract_chunks(docx, DOCX, None, 1000, 150)


def test_encrypted_pdf_is_refused(tmp_path):
    from pypdf import PdfReader, PdfWriter
    writer = PdfWriter()
    for page in PdfReader(SAMPLES / "reglements/reglement-des-examens.pdf").pages:
        writer.add_page(page)
    writer.encrypt("secret-for-test")
    path = tmp_path / "locked.pdf"
    with path.open("wb") as f:
        writer.write(f)
    with pytest.raises(IngestionError, match="password"):
        extract_chunks(path, PDF, None, 1000, 150)


def test_missing_file_is_retryable(tmp_path):
    with pytest.raises(IngestionError) as error:
        extract_chunks(tmp_path / "nope", TXT, None, 1000, 150)
    assert error.value.retryable is True


@pytest.mark.parametrize("key", ["../etc/passwd", "/etc/passwd", "2026/12/../../x", "2026/12/A B", ""])
def test_storage_keys_cannot_leave_the_storage_root(tmp_path, key):
    with pytest.raises(IngestionError, match="Invalid storage key"):
        resolve_storage_key(tmp_path, key)


def test_cleaning():
    assert clean_text("inscrip-\ntion  du  dossier\x00\r\n\n\n\nSuite") == "inscription du dossier\n\nSuite"


def test_long_text_is_split_with_overlap():
    from langchain_core.documents import Document
    text = " ".join(f"Phrase numéro {i} du règlement." for i in range(200))
    chunks = split_into_chunks([Document(page_content=text, metadata={"page": 3})], 300, 50)
    assert len(chunks) > 5
    assert all(len(c.content) <= 300 for c in chunks)
    assert all(c.page_number == 3 for c in chunks)
    assert chunks[0].content[-20:] in chunks[1].content or chunks[1].content[:20] in chunks[0].content


def test_prepare_document_embeds_every_chunk(tmp_path):
    key = "2026/12/0b7e2a40-1111-4222-8333-944455556666"
    target = tmp_path / key
    target.parent.mkdir(parents=True)
    shutil.copy(SAMPLES / "reglements/reglement-des-examens.pdf", target)
    prepared = prepare_document(tmp_path, key, PDF, sha(target), DeterministicFakeEmbedding(size=8), 400, 50)
    assert len(prepared.vectors) == len(prepared.chunks) > 1
    assert all(len(v) == 8 for v in prepared.vectors)
