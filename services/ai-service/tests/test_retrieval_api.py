"""POST /internal/v1/retrieve: token verification, access filter in the query, contract shape."""
import uuid

import pytest
from cryptography.hazmat.primitives.asymmetric import rsa
from fastapi.testclient import TestClient

from app.api.main import create_app
from app.config import get_settings
from app.db.startup import prepare_database
from app.embeddings.factory import create_embeddings
from app.retrieval.access import CallerAccess
from app.worker.envelope import parse_envelope
from app.worker.handler import EventHandler
from tests.support import DOCX, PDF, TXT, as_bytes, processing_requested, settings_for
from tests.tokens import IdentityIssuerStub

PUBLIC = ["document:read:public"]
RESTRICTED = ["document:read:public", "document:read:restricted"]

# (sample, type, visibility, department, category) - mirrors samples/documents/manifest.csv
CORPUS = [
    ("reglements/reglement-des-examens.pdf", PDF, "PUBLIC", None, "reglements"),
    ("vie-etudiante/guide-de-la-bibliotheque.txt", TXT, "PUBLIC", None, "vie-etudiante"),
    ("examens-calendrier/planning-surveillances-departement-info.txt", TXT, "RESTRICTED", "info", "examens-calendrier"),
    ("formations/guide-enseignant-departement-info.txt", TXT, "RESTRICTED", "info", "formations"),
    ("inscription-procedures/procedure-interne-traitement-des-dossiers.docx", DOCX, "RESTRICTED", "scolarite",
     "inscription-procedures"),
    ("inscription-procedures/demande-de-releve-de-notes.txt", TXT, "RESTRICTED", None, "inscription-procedures"),
]


@pytest.fixture(scope="module")
def issuer():
    issuer = IdentityIssuerStub()
    yield issuer
    issuer.close()


@pytest.fixture
def api(conninfo, tmp_path, issuer, monkeypatch):
    settings = settings_for(conninfo, tmp_path, chunk_size=400, chunk_overlap=50)
    prepare_database(settings)
    handler = EventHandler(settings, create_embeddings(settings))
    corpus = {}
    for sample, kind, visibility, department, category in CORPUS:
        event = processing_requested(tmp_path, sample, kind, visibility=visibility, department=department,
                                     category=category, title=sample)
        assert handler.handle(parse_envelope(as_bytes(event))) == "indexed"
        corpus[event["payload"]["documentId"]] = (visibility, department)
    env = {"POSTGRES_HOST": settings.postgres_host, "POSTGRES_PORT": str(settings.postgres_port),
           "AI_DB_NAME": settings.ai_db_name, "AI_DB_USER": settings.ai_db_user,
           "AI_DB_PASSWORD": settings.ai_db_password, "EMBEDDING_PROVIDER": "fake",
           "EMBEDDING_MODEL": "fake-test-model", "EMBEDDING_DIMENSIONS": "768",
           "JWT_JWKS_URI": issuer.jwks_uri, "JWT_ISSUER": "identity-service",
           "KAFKA_BOOTSTRAP_SERVERS": "unused:9092", "DOCUMENT_STORAGE_PATH": str(tmp_path),
           "LLM_PROVIDER": "fake", "LLM_MODEL": "fake-chat-model"}
    for name, value in env.items():
        monkeypatch.setenv(name, value)
    get_settings.cache_clear()
    with TestClient(create_app()) as client:
        yield client, corpus, conninfo
    get_settings.cache_clear()


def retrieve(client, token, **body):
    return client.post("/internal/v1/retrieve", json={"query": "inscription examens", "topK": 20} | body,
                       headers={"Authorization": f"Bearer {token}"} if token else {})


def readable_chunk_documents(conninfo, access):
    import psycopg
    with psycopg.connect(conninfo) as conn:
        rows = conn.execute("SELECT document_id, visibility, department_code FROM document_chunk").fetchall()
    return {str(d) for d, v, dep in rows if access.can_read(v, dep)}


@pytest.mark.parametrize("perms,departments", [
    (PUBLIC, None),                       # student
    (RESTRICTED, ["info"]),               # teacher of the info department
    (RESTRICTED, ["scolarite"]),          # agent of the registrar's office
    (RESTRICTED, None),                   # administrator: no department limit
    (["document:read:restricted"], ["math"]),
])
def test_returns_exactly_what_the_caller_may_read(api, issuer, perms, departments):
    client, corpus, conninfo = api
    access = CallerAccess("x", frozenset(perms), frozenset(departments or []))
    seen = set()
    for category in sorted({c[4] for c in CORPUS}):     # per category, so topK never hides a document
        response = retrieve(client, issuer.token(perms, departments), categoryCodes=[category])
        assert response.status_code == 200, response.text
        for chunk in response.json()["chunks"]:
            visibility, department = corpus[chunk["documentId"]]
            assert access.can_read(visibility, department), chunk["title"]
            seen.add(chunk["documentId"])
    assert seen == readable_chunk_documents(conninfo, access)


def test_student_never_sees_restricted_content(api, issuer):
    client, corpus, _ = api
    chunks = retrieve(client, issuer.token(PUBLIC)).json()["chunks"]
    assert chunks and all(corpus[c["documentId"]][0] == "PUBLIC" for c in chunks)


def test_response_follows_the_contract_and_ranks_the_exact_text_first(api, issuer):
    client, _, conninfo = api
    import psycopg
    with psycopg.connect(conninfo) as conn:
        content = conn.execute("""SELECT content FROM document_chunk WHERE visibility = 'PUBLIC'
                                  ORDER BY chunk_index LIMIT 1""").fetchone()[0]
    response = retrieve(client, issuer.token(PUBLIC), query=content, topK=3)
    body = response.json()
    assert body["embeddingModel"] == "fake-test-model"
    assert len(body["chunks"]) == 3
    first = body["chunks"][0]
    assert first["content"] == content and first["score"] == pytest.approx(1.0, abs=1e-5)
    assert set(first) == {"chunkId", "documentId", "versionNumber", "chunkIndex", "title", "filename",
                          "categoryCode", "pageNumber", "content", "score"}
    scores = [c["score"] for c in body["chunks"]]
    assert scores == sorted(scores, reverse=True)


@pytest.mark.parametrize("make_token,message", [
    (lambda i: None, "Missing bearer token"),
    (lambda i: "not-a-jwt", "Invalid or expired token"),
    (lambda i: i.token(PUBLIC, expires_in=-120), "Invalid or expired token"),
    (lambda i: i.token(PUBLIC, issuer="someone-else"), "Invalid or expired token"),
    (lambda i: i.token(PUBLIC, key=rsa.generate_private_key(public_exponent=65537, key_size=2048)),
     "Invalid or expired token"),
    (lambda i: i.token(PUBLIC, kid=str(uuid.uuid4())), "Invalid or expired token"),
])
def test_rejects_invalid_tokens(api, issuer, make_token, message):
    client, _, _ = api
    response = retrieve(client, make_token(issuer), )
    assert response.status_code == 401
    assert response.json()["message"] == message
    assert response.headers["WWW-Authenticate"].startswith("Bearer")


def test_forbidden_without_any_read_permission(api, issuer):
    client, _, _ = api
    response = retrieve(client, issuer.token(["request:create"]))
    assert response.status_code == 403
    body = response.json()
    assert body["error"] == "Forbidden" and body["path"] == "/internal/v1/retrieve"


def test_body_cannot_widen_access(api, issuer):
    client, _, _ = api
    response = retrieve(client, issuer.token(PUBLIC), departments=["info"])
    assert response.status_code == 400                      # unknown field refused


@pytest.mark.parametrize("body", [{"query": ""}, {"topK": 0}, {"topK": 21}, {"query": "x" * 2001},
                                  {"categoryCodes": ["Bad Code"]}])
def test_validation_errors_use_the_uniform_body(api, issuer, body):
    client, _, _ = api
    response = retrieve(client, issuer.token(PUBLIC), **body)
    assert response.status_code == 400
    assert response.json()["fieldErrors"]


def test_request_id_is_echoed(api, issuer):
    client, _, _ = api
    response = client.post("/internal/v1/retrieve", json={"query": "x"},
                           headers={"X-Request-Id": "req-123"})
    assert response.headers["X-Request-Id"] == "req-123"
    assert response.json()["requestId"] == "req-123"


def test_health_and_metrics(api):
    client, _, _ = api
    assert client.get("/health/ready").json() == {"status": "UP"}
    assert client.get("/docs").status_code == 404
    assert "ai_retrieval_requests_total" in client.get("/metrics").text


def test_embedding_runtime_down_gives_503(api, issuer):
    client, _, _ = api
    from langchain_ollama import OllamaEmbeddings

    from app.embeddings.factory import DimensionCheckedEmbeddings
    client.app.state.embeddings = DimensionCheckedEmbeddings(
        OllamaEmbeddings(model="embeddinggemma", base_url="http://127.0.0.1:9"), 768, "embeddinggemma")
    response = retrieve(client, issuer.token(PUBLIC))
    assert response.status_code == 503
    assert "unavailable" in response.json()["message"]


# ---------------------------------------------------------------------------- /internal/v1/answers

def answer(client, token, **body):
    return client.post("/internal/v1/answers", json={"question": "inscription"} | body,
                       headers={"Authorization": f"Bearer {token}"} if token else {})


def a_chunk(conninfo, visibility="PUBLIC"):
    import psycopg
    with psycopg.connect(conninfo) as conn:
        return conn.execute("""SELECT content, document_id FROM document_chunk WHERE visibility = %s
                               ORDER BY document_id, chunk_index LIMIT 1""", (visibility,)).fetchone()


def test_answer_is_grounded_and_cites_a_readable_chunk(api, issuer):
    client, corpus, conninfo = api
    content, document_id = a_chunk(conninfo)
    response = answer(client, issuer.token(PUBLIC), question=content)   # fake embeddings: exact text = score 1
    assert response.status_code == 200, response.text
    body = response.json()
    assert body["status"] == "ANSWERED" and body["model"] == "fake-chat-model"
    assert body["answer"] == "Réponse de test fondée sur la source [1]."
    [citation] = body["citations"]
    assert citation["documentId"] == str(document_id) and citation["index"] == 1
    assert set(citation) == {"index", "chunkId", "documentId", "versionNumber", "title", "filename",
                             "pageNumber", "excerpt", "score"}


def test_unrelated_question_gets_the_not_found_answer(api, issuer):
    client, _, _ = api
    body = answer(client, issuer.token(PUBLIC), question="Quelle est la recette de la pizza ?").json()
    assert body["status"] == "NO_CONTEXT" and body["citations"] == []
    assert body["answer"].startswith("Je ne trouve pas cette information")


def test_restricted_text_is_never_used_for_a_student(api, issuer):
    client, _, conninfo = api
    content, _ = a_chunk(conninfo, "RESTRICTED")
    student = answer(client, issuer.token(PUBLIC), question=content).json()
    assert all(c["documentId"] not in student.get("answer", "") for c in student["citations"])
    assert all(c["score"] < 0.99 for c in student["citations"])        # the exact chunk was not retrieved
    admin = answer(client, issuer.token(RESTRICTED), question=content).json()
    assert admin["status"] == "ANSWERED" and admin["citations"][0]["score"] > 0.99


def test_history_and_validation(api, issuer):
    client, _, _ = api
    ok = answer(client, issuer.token(PUBLIC), history=[{"role": "user", "content": "Bonjour"},
                                                        {"role": "assistant", "content": "Bonjour !"}])
    assert ok.status_code == 200
    for bad in ({"history": [{"role": "system", "content": "x"}]}, {"question": ""}, {"history": [{"role": "user"}]},
                {"visibility": "RESTRICTED"}):
        assert answer(client, issuer.token(PUBLIC), **bad).status_code == 400


def test_answers_need_a_valid_token_and_a_read_permission(api, issuer):
    client, _, _ = api
    assert answer(client, None).status_code == 401
    assert answer(client, issuer.token(["assistant:use"])).status_code == 403


def test_model_timeout_gives_504_and_failure_gives_503(api, issuer):
    client, _, conninfo = api
    from app.rag.answering import AnswerGenerator
    from tests.support import RecordingChatModel
    content, _ = a_chunk(conninfo)
    original = client.app.state.answers
    try:
        client.app.state.answers = AnswerGenerator(RecordingChatModel.create(error=TimeoutError("slow")), 0.3, 6)
        response = answer(client, issuer.token(PUBLIC), question=content)
        assert response.status_code == 504 and "in time" in response.json()["message"]
        client.app.state.answers = AnswerGenerator(RecordingChatModel.create(error=ConnectionError("down")), 0.3, 6)
        response = answer(client, issuer.token(PUBLIC), question=content)
        assert response.status_code == 503 and "language model" in response.json()["message"]
    finally:
        client.app.state.answers = original
    assert "ai_answer_requests_total" in client.get("/metrics").text
