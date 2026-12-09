"""Optional: the two local-runtime providers against a real Ollama on this machine.

Skipped unless OLLAMA_TEST_URL is set, e.g.:
    OLLAMA_TEST_URL=http://localhost:11434 .venv/bin/python -m pytest tests/test_local_runtime.py
Ollama serves both its own API and an OpenAI-compatible one (/v1), so it exercises both paths.
"""
import os

import pytest

from tests.support import make_settings
from app.embeddings.factory import create_embeddings

URL = os.environ.get("OLLAMA_TEST_URL")
MODEL = os.environ.get("OLLAMA_TEST_EMBEDDING_MODEL", "embeddinggemma")
pytestmark = pytest.mark.skipif(not URL, reason="OLLAMA_TEST_URL not set")


@pytest.mark.parametrize("provider,base_url", [("ollama", URL), ("openai-compatible", f"{URL}/v1")])
def test_real_runtime(provider, base_url):
    embeddings = create_embeddings(make_settings(embedding_provider=provider, embedding_model=MODEL,
                                            embedding_base_url=base_url))
    question, close, unrelated = embeddings.embed_documents([
        "Quelle est la date limite d'inscription ?",
        "Les inscriptions administratives sont ouvertes jusqu'au 30 septembre.",
        "La cafétéria propose un menu végétarien le mardi.",
    ])
    assert len(question) == 768

    def cosine(a, b):
        return sum(x * y for x, y in zip(a, b)) / (sum(x * x for x in a) ** .5 * sum(y * y for y in b) ** .5)
    assert cosine(question, close) > cosine(question, unrelated)


CHAT_MODEL = os.environ.get("OLLAMA_TEST_CHAT_MODEL", "llama3.2")


@pytest.mark.parametrize("provider,base_url", [("ollama", URL), ("openai-compatible", f"{URL}/v1")])
def test_real_chat_model_answers_from_the_extract_and_cites_it(provider, base_url):
    from langchain_core.documents import Document

    from app.llm.factory import create_chat_model
    from app.rag.answering import ANSWERED, AnswerGenerator

    model = create_chat_model(make_settings(llm_provider=provider, llm_model=CHAT_MODEL, llm_base_url=base_url))
    extract = Document(page_content="La session de rattrapage se déroule du 5 au 16 juillet 2027.", metadata={
        "chunkId": "c1", "documentId": "d1", "versionNumber": 1, "title": "Calendrier", "filename": "c.pdf",
        "pageNumber": 1, "score": 0.8})
    result = AnswerGenerator(model, 0.3, 6).answer("Quand a lieu le rattrapage ?", [], [extract])
    assert result.status == ANSWERED
    assert "16 juillet" in result.text
    assert [c.chunk_id for c in result.citations] == ["c1"]
