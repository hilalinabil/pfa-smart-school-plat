# Phase 5: AI context and RAG foundation

> Status: **done** (2026-12-09). 74 automated tests and 33/33 end-to-end checks against the full
> Docker platform. Code: [`services/ai-service`](../services/ai-service/README.md).
> Contracts: [`contracts/openapi/ai-service.yaml`](../contracts/openapi/ai-service.yaml),
> [`contracts/events/`](../contracts/events/README.md).

## 1. Summary

Phase 5 turns uploaded documents into something the assistant can search. It adds the **AI
bounded context**: one Python code base that runs as two processes.

| Process | What it does |
|---|---|
| **Ingestion Worker** | Listens to `document.events` on Kafka. For each uploaded document version it reads the file, extracts the text, splits it into chunks, turns each chunk into a vector (embedding) and stores everything in PostgreSQL + pgvector. It reports `DocumentIndexed` or `DocumentProcessingFailed` back, so the document's status in document-service becomes `INDEXED` or `FAILED`. It also keeps the chunks in step when a document's access rules change or it is deleted. |
| **AI Service** | An internal REST API (`POST /internal/v1/retrieve`). Given a question and the **user's own access token**, it returns the most relevant chunks **that this user is allowed to read**, with what is needed to cite them (title, file, page). |

What Phase 5 does **not** do yet: write answers. Generating an answer with a chat model from these
chunks, conversations and citations in the UI are Phase 6 (Assistant Service). Phase 5 is the
"retrieval" in Retrieval-Augmented Generation.

Three design rules run through everything:

1. **Security first:** a user never receives a chunk of a document they may not read. The
   access filter is part of the database query itself, and it is the same rule as
   document-service.
2. **The model runtime is replaceable:** the code depends on LangChain interfaces, not on
   Ollama. Changing runtime or model is configuration (section 6).
3. **No credentials in code:** every password, key, URL and model name comes from `.env`.

## 2. Architecture

```text
 Staff (Angular, later)                                     Assistant Service (Phase 6)
        │ upload                                                        │ question + user token
        ▼                                                               ▼
 ┌──────────────────┐   document.events    ┌──────────────────┐   ┌──────────────────┐
 │ Document Service │ ───────────────────► │ Ingestion Worker │   │    AI Service    │
 │ (Java)           │ ◄─────────────────── │ (Python)         │   │ (Python/FastAPI) │
 └──────────────────┘  document.processing └──────────────────┘   └──────────────────┘
        │ writes            .results           │ reads (ro)    │ writes     │ reads      │ verifies token
        ▼                                      ▼               ▼            ▼            ▼
  document-storage volume ─────────────────────┘          ai_db (PostgreSQL + pgvector)   identity-service
                                                               ▲                          JWKS
                                   embeddings ┌────────────────┴───┐
                                   (HTTP)     │ Model runtime       │  Ollama by default; any
                                              │ embeddinggemma      │  OpenAI-compatible server
                                              └─────────────────────┘  or hosted API by config
```

- Both processes share `ai_db` (same bounded context) and the same Docker image.
- The AI Service is **internal only**: not routed by Nginx or the API Gateway.
- The worker mounts the `document-storage` volume **read-only**: it can never change a file.

## 3. How it works

### 3.1 Indexing a document

```mermaid
sequenceDiagram
    participant S as Staff
    participant D as Document Service
    participant K as Kafka
    participant W as Ingestion Worker
    participant M as Model runtime
    participant A as ai_db (pgvector)
    S->>D: POST /api/v1/documents (file)
    D->>D: store file, status PENDING, outbox event (one transaction)
    D->>K: DocumentProcessingRequested (key = documentId)
    K->>W: event
    W->>W: already processed? newer version indexed? (skip)
    W->>W: read file (read-only volume), check SHA-256
    W->>W: extract text (PDF per page / DOCX / TXT), clean, split into chunks
    W->>M: embed chunks (batches of 32)
    M-->>W: vectors
    W->>A: one transaction: replace chunks + mark event processed + outbox result
    W->>K: DocumentIndexed (or DocumentProcessingFailed)
    K->>D: result
    D->>D: status INDEXED (or FAILED + reason)
```

Details:

| Step | How |
|---|---|
| Extraction | Three small loaders on LangChain's `BaseLoader`: PDF with `pypdf` (one `Document` per page, page number kept for citations), DOCX with `docx2txt`, TXT decoded as UTF-8, then Windows-1252 (common for French files). |
| Cleaning | Unicode normalisation, control characters removed, `inscrip-\ntion` → `inscription`, spaces (incl. French non-breaking spaces) and blank lines collapsed. |
| Chunking | LangChain `RecursiveCharacterTextSplitter`, about 1,000 characters with 150 of overlap, splitting on paragraphs, then lines, then sentences (French punctuation included). Each page is split separately so every chunk keeps its page. Fragments under 20 characters are dropped. |
| Embedding | The configured model (default `embeddinggemma`, 768 dimensions, multilingual) through LangChain's `Embeddings` interface. Every returned vector's size is checked. |
| Storage | `document_chunk` rows with the text, page, vector **and the document's access rules** (`visibility`, `department_code`). A new version replaces the old chunks atomically. |

What can go wrong, and what happens:

| Situation | Result |
|---|---|
| Image-only (scanned) PDF, damaged or encrypted file, checksum mismatch | `DocumentProcessingFailed` with a readable reason, e.g. `No extractable text (scanned image?)`; staff see it and can resubmit (`POST /{id}/reindex`) |
| Model runtime or database briefly down | Retried 5 times with doubling back-off, then `DocumentProcessingFailed` with `retryable: true` |
| The same event delivered twice | Applied once (`processed_event` table) |
| A request for an older version arrives late | Ignored |
| A message that cannot be read | Sent to `document.events.ingestion-worker.dlt` with the reason in a header |
| Wrong configuration (unknown provider, wrong vector size) | The worker stops: documents are not marked FAILED for a configuration mistake |

Other events: `DocumentAccessChanged` updates the access rules of **all** the document's chunks
in one statement; `DocumentMetadataUpdated` updates the title used in citations;
`DocumentDeleted` removes the chunks. In the end-to-end test these took effect in retrieval within
seconds.

### 3.2 Retrieving chunks for a question

```mermaid
sequenceDiagram
    participant C as Assistant Service (Phase 6)
    participant AI as AI Service
    participant I as identity-service (JWKS)
    participant M as Model runtime
    participant A as ai_db
    C->>AI: POST /internal/v1/retrieve {query, topK} + user's Bearer token
    AI->>I: public keys (cached, refreshed on unknown key id)
    AI->>AI: verify RS256 signature, issuer, expiry
    AI->>AI: access = perms + scopes.department from the token only
    AI->>M: embed the question (same model as the chunks)
    AI->>A: one SQL query: vector search + access filter + optional categories
    A-->>AI: top K chunks the user may read
    AI-->>C: chunks with title, filename, page, score
```

The heart of it is one query (`app/retrieval/search.py`):

```sql
SELECT ... , 1 - (c.embedding <=> :query) AS score
FROM document_chunk c JOIN indexed_document d ON d.document_id = c.document_id
WHERE (   (c.visibility = 'PUBLIC'     AND :reads_public)
       OR (c.visibility = 'RESTRICTED' AND :reads_restricted
           AND (c.department_code IS NULL OR :unscoped OR c.department_code = ANY(:departments))))
  AND (:categories IS NULL OR d.category_code = ANY(:categories))
ORDER BY c.embedding <=> :query          -- cosine distance, HNSW index
LIMIT :top_k
```

- The access values come **only from the verified token**. The request body has no access
  fields (an unknown field is refused with 400).
- pgvector 0.8 **iterative index scans** (`hnsw.iterative_scan = strict_order`) keep reading the
  index until `top_k` rows pass the filter, so a user who may read few documents still gets
  full results.
- The query is wrapped in a LangChain `BaseRetriever` (`AccessFilteredRetriever`): Phase 6 plugs
  it into a chain (prompt + chat model) with the caller's access fixed when it is built.

Responses: `200` with chunks; `401` missing/invalid/expired token; `403` no document-read
permission; `400` invalid body; `503` model runtime unavailable. Same error body as every other
service.

## 4. Technologies

| Technology | Version | Used for |
|---|---|---|
| Python | 3.13 | Both processes (`python:3.13-slim`, non-root user) |
| LangChain | `langchain-core` 1.9, `langchain-text-splitters` 1.2, `langchain-ollama` 1.2, `langchain-openai` 1.8 | `Document` / `BaseLoader` / `Embeddings` / `BaseRetriever` interfaces, text splitter, model integrations |
| pypdf, docx2txt | 7.3, 0.9 | Text extraction (our own loaders; `langchain-community` is being retired upstream, so it is not used) |
| PostgreSQL + pgvector | 17 + 0.8.7 | Chunks and vectors, HNSW index on cosine distance, iterative filtered scans |
| psycopg 3 (+ pool) | 3.3 | Database access; own SQL migrations (`V<n>__name.sql`, checksums, advisory lock) |
| Apache Kafka (`confluent-kafka`) | 4.3 broker, client 2.16 | Events in and out; manual commits, idempotent producer |
| FastAPI + Uvicorn | 0.166, 0.56 | AI Service API |
| PyJWT | 2.15 | RS256 token verification through the identity-service JWKS |
| Ollama | 0.40.21 | Default local model runtime (Docker, profile `ollama`) |
| embeddinggemma | 300M, 768 dims | Default embedding model, multilingual (the documents are in French) |
| prometheus-client | 0.26 | Metrics (`/metrics` on 8000 and 8001) |
| pytest + Testcontainers | 9.2, 4.15 | Tests against real pgvector and Kafka containers |

Data model (`ai_db`):

| Table | Content |
|---|---|
| `indexed_document` | Indexed version, title, filename, category, access rules, chunk count, model used |
| `document_chunk` | Text, page, chunk index, access rules, `embedding vector(n)` (HNSW index) |
| `embedding_config` | The model whose vectors are stored (guard against mixing models) |
| `outbox_event` | Results waiting to be published to `document.processing.results` |
| `processed_event` | Event IDs already applied (idempotency) |
| `schema_migration` | Applied migrations and their checksums |

## 5. Configuration

Everything comes from `.env` (see `.env.example`); environment-specific values have **no default
in the code**, so a missing one stops the service at startup.

| Variable | Default in `.env.example` | Meaning |
|---|---|---|
| `EMBEDDING_PROVIDER` | `ollama` | `ollama`, `openai-compatible`, `openai` |
| `EMBEDDING_MODEL` | `embeddinggemma` | Model name as the runtime knows it |
| `EMBEDDING_DIMENSIONS` | `768` | Size of the vectors the model returns |
| `EMBEDDING_BASE_URL` | `http://ollama:11434` | Runtime URL (`.../v1` for OpenAI-compatible servers) |
| `EMBEDDING_API_KEY` | empty | Only for hosted APIs or servers that check a key |
| `COMPOSE_PROFILES` | `ollama` | Starts the bundled Ollama container; empty it for another runtime |
| `OLLAMA_MEMORY_LIMIT`, `OLLAMA_KEEP_ALIVE` | `2g`, `30m` | Ollama container limits |
| `CHUNK_SIZE`, `CHUNK_OVERLAP` | `1000`, `150` | Chunking (characters) |
| `AI_DB_*`, `POSTGRES_*`, `KAFKA_BOOTSTRAP_SERVERS`, `JWT_*`, `DOCUMENT_STORAGE_PATH` | | Shared platform settings |

## 6. Integrating another model runtime ("agent")

The code never talks to Ollama directly. It asks
[`app/embeddings/factory.py`](../services/ai-service/app/embeddings/factory.py) for a LangChain
`Embeddings` object, chosen by `EMBEDDING_PROVIDER`. There are three cases.

### Case A: the runtime has an OpenAI-compatible API (most do)

vLLM, llama.cpp server, LM Studio, LocalAI, Text Embeddings Inference, Ollama itself. **No code
change.**

1. Run the runtime with an embedding model, on the Docker network or the host. Example with
   llama.cpp in `compose.yaml` (or a separate compose file):
   ```yaml
   llama-embed:
     image: ghcr.io/ggml-org/llama.cpp:server        # pin a tag
     networks: [platform-net]
     command: ["-m", "/models/bge-m3.gguf", "--embeddings", "--host", "0.0.0.0", "--port", "8080"]
     volumes: ["./models:/models:ro"]
   ```
2. In `.env`:
   ```dotenv
   EMBEDDING_PROVIDER=openai-compatible
   EMBEDDING_BASE_URL=http://llama-embed:8080/v1
   EMBEDDING_MODEL=bge-m3
   EMBEDDING_DIMENSIONS=1024
   EMBEDDING_API_KEY=            # only if the server checks one
   COMPOSE_PROFILES=             # stop the bundled Ollama
   ```
3. Restart: `docker compose up -d ai-service ingestion-worker`.

### Case B: a hosted API

`EMBEDDING_PROVIDER=openai`, `EMBEDDING_MODEL=text-embedding-3-small`,
`EMBEDDING_DIMENSIONS=768` (OpenAI can shorten its vectors), `EMBEDDING_API_KEY=<key in .env only>`,
`COMPOSE_PROFILES=`. Documents then leave the platform: decide this consciously.

### Case C: a runtime with its own API

Add one builder function and register it; nothing else changes:

```python
# app/embeddings/factory.py
def _my_runtime(s: Settings) -> Embeddings:
    from langchain_myruntime import MyRuntimeEmbeddings      # or your own Embeddings subclass
    return MyRuntimeEmbeddings(model=s.embedding_model, url=_base_url(s), api_key=s.embedding_api_key)

PROVIDERS["my-runtime"] = _my_runtime
```

A custom `Embeddings` subclass only needs `embed_documents(texts)` and `embed_query(text)`. Add a
test like `tests/test_embeddings_factory.py::test_a_new_provider_is_one_registered_function` and,
if possible, a live test like `tests/test_local_runtime.py`.

### Same model or a different one?

`ai_db` records which model produced the stored vectors (`embedding_config`), because vectors of
two models cannot be compared:

| Change | What happens at startup |
|---|---|
| Same model, other runtime (e.g. `embeddinggemma` moved from Ollama to llama.cpp) | Accepted |
| Other model or size, **no chunks stored yet** | Accepted: the column is resized and the index rebuilt automatically |
| Other model or size **while chunks exist** | Refused with a clear message: re-index first |

Re-indexing today (development): `docker compose down -v` resets every volume; or clear `ai_db`'s
chunk tables and resubmit the documents. A bulk re-index command is a planned upgrade.

Phase 6 will add the **chat model** (answer generation) with exactly the same pattern
(`LLM_PROVIDER`, `LLM_BASE_URL`, `LLM_MODEL`, ...), so the whole AI context stays runtime-agnostic.

## 7. Running and trying it

```bash
cp .env.example .env            # then set real secrets
docker compose up -d --build    # first start downloads the Ollama image and the model
SEED_EMAIL=admin@univ.local scripts/seed-documents.sh     # upload the sample documents
scripts/e2e-rag.py              # 33 end-to-end checks (asks for the admin password)
```

Manual retrieval from inside the Docker network, with a user's access token in `$TOKEN`:
see the command in the main README, section "First sign-in".

Monitoring: Prometheus jobs `ai-service` and `ingestion-worker`. Main metrics:
`ingestion_documents_total{result}`, `ingestion_chunks_total`, `ingestion_document_seconds`,
`ingestion_retries_total`, `ingestion_dead_letters_total`, `ai_retrieval_requests_total{outcome}`,
`ai_retrieval_seconds`.

## 8. Tests

| Level | What | Result |
|---|---|---|
| Unit + integration (pytest, real pgvector and Kafka containers, deterministic fake embeddings) | Migrations; provider factory and size checks; model-change guard; extraction of every sample type, scanned/damaged/encrypted files, path traversal; worker idempotency, versions, access change, metadata, deletion, runtime down; worker against real Kafka incl. dead letters; API: tokens (expired, wrong issuer, wrong key, unknown key id), 403, validation, and the access filter compared with an independent copy of the rule for 5 user profiles | **74 passed** |
| Live runtime (optional) | Both `ollama` and `openai-compatible` providers against a real Ollama | 2 passed |
| End-to-end (`scripts/e2e-rag.py`, full Docker platform) | 17 sample documents INDEXED, scanned PDF FAILED with reason; relevant chunk in the top 3 for a French question; student never gets restricted chunks; info teacher gets info documents but not scolarité ones; admin gets all; access change and deletion propagate; resubmission; AI Service unreachable from outside; Prometheus up; dead-letter topic empty; no errors in logs | **33/33** |

CI (`.github/workflows/ci.yml`, job `ai-service`) runs the pytest suite and builds the image on
every push.

## 9. Known limitations and next steps

- Changing the embedding model once documents are indexed needs a re-index (no bulk command yet).
- Image-only PDFs are not read (no OCR); they are reported as FAILED.
- Retrieval is vector-only; hybrid search (with PostgreSQL full-text) and re-ranking could improve
  exact-term questions.
- Retrieval quality is only checked by a few questions; Phase 6 adds an evaluation set (Ragas).
- The `ollama/ollama` image is large (GPU libraries); a lighter runtime can be swapped in (section 6).

**Next: Phase 6, Assistant Service:** conversations, the chat model through the same pluggable
pattern, prompts that answer only from the retrieved chunks, source references, timeouts, and
answer-quality evaluation.
