# ai-service (AI bounded context: AI Service + Ingestion Worker)

Python 3.13, FastAPI, LangChain, PostgreSQL + pgvector (`ai_db`), Kafka. One code base and one
image, run as two processes (design: main README,
[AI context: RAG design](../../README.md#ai-context-rag-design)).

| Process | Command | Role |
|---|---|---|
| AI Service | `uvicorn app.api.main:app --port 8000` (image default) | Internal REST API: access-filtered retrieval and grounded answers with citations ([contract](../../contracts/openapi/ai-service.yaml)) |
| Ingestion Worker | `python -m app.worker` | Consumes `document.events`, indexes documents, publishes `document.processing.results` ([contracts](../../contracts/events/)) |

Both apply the SQL migrations in `app/db/migrations/` at startup (advisory lock, checksums) and
check the embedding model recorded in `ai_db`.

## Code map

| Package | What |
|---|---|
| `app/config.py` | Settings from environment variables (no defaults for environment-specific values) |
| `app/embeddings/factory.py` | LangChain `Embeddings` from `EMBEDDING_PROVIDER` (registry); vector-size check |
| `app/db/` | Migrator, `V1__ai_schema.sql`, embedding-model guard, connection pool |
| `app/ingestion/` | Loaders (PDF/DOCX/TXT on LangChain `BaseLoader`), cleaning, chunking (`RecursiveCharacterTextSplitter`), pipeline, writes |
| `app/worker/` | Envelope, event handler (idempotent), Kafka loop with retries and dead-letter topic, outbox publisher, metrics |
| `app/security/tokens.py` | RS256 verification of the forwarded user token through the identity-service JWKS |
| `app/retrieval/` | `CallerAccess` (from claims only), access-filtered pgvector query, LangChain `AccessFilteredRetriever` |
| `app/llm/factory.py` | LangChain chat model from `LLM_PROVIDER` (registry, same choices as embeddings) |
| `app/rag/` | Answer prompt (`prompts.py`), `AnswerGenerator` (`answering.py`): score threshold, chain, citations |
| `app/api/` | FastAPI app: `POST /internal/v1/retrieve`, `POST /internal/v1/answers`, health, metrics, uniform errors |

## Ingestion Worker behaviour

| Situation | What happens |
|---|---|
| `DocumentProcessingRequested` | Extract, clean, chunk, embed; then in one transaction replace the chunks, record the event, write `DocumentIndexed` to the outbox |
| No text (scanned PDF), damaged / encrypted file, checksum mismatch | `DocumentProcessingFailed` (`retryable: false`) with a readable reason |
| Model runtime or database unavailable, file not visible yet | Retried `WORKER_MAX_ATTEMPTS` times with doubling back-off; then `DocumentProcessingFailed` (`retryable: true`) so staff can resubmit |
| Request for an older version than the one indexed | Ignored (`stale`), no result |
| `DocumentAccessChanged` / `DocumentMetadataUpdated` / `DocumentDeleted` | Chunks' access rules updated in one statement / citation data updated / chunks deleted |
| Same `eventId` again | Ignored (`processed_event`) |
| Unreadable message | Sent to `document.events.ingestion-worker.dlt` with a `dlt-reason` header |
| Wrong embedding configuration (unknown provider, vector size mismatch) | The process stops: nothing is marked FAILED for a configuration error |

## Configuration (environment variables)

Required (no built-in value; the service stops if one is missing):

| Variable | Example (`.env.example`) |
|---|---|
| `POSTGRES_HOST`, `POSTGRES_PORT` | `postgres`, `5432` |
| `AI_DB_NAME`, `AI_DB_USER`, `AI_DB_PASSWORD` | `ai_db`, `ai_user`, a secret |
| `EMBEDDING_PROVIDER` | `ollama`, `openai-compatible`, `openai` (`fake`: tests only, meaningless vectors) |
| `EMBEDDING_MODEL`, `EMBEDDING_DIMENSIONS` | `embeddinggemma`, `768` |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:9092` |
| `DOCUMENT_STORAGE_PATH` | `/data/documents` (worker: `document-storage` volume, read-only) |
| `JWT_ISSUER`, `JWT_JWKS_URI` | `identity-service`, `http://identity-service:8081/.well-known/jwks.json` |
| `LLM_PROVIDER`, `LLM_MODEL` | `ollama`, `llama3.2` (`fake`: tests only, fixed reply) |

Depending on the provider: `EMBEDDING_BASE_URL` / `LLM_BASE_URL` (`ollama`, `openai-compatible`),
`EMBEDDING_API_KEY` / `LLM_API_KEY` (`openai`, or a local server that checks a key).

Optional tuning: `CHUNK_SIZE` (1000), `CHUNK_OVERLAP` (150), `WORKER_MAX_ATTEMPTS` (5),
`WORKER_RETRY_BACKOFF_SECONDS` (2), `WORKER_METRICS_PORT` (8001), `OUTBOX_POLL_SECONDS` (1),
`LOG_LEVEL` (INFO). Answers: `LLM_TIMEOUT_SECONDS` (120; 90 in `.env.example`), `LLM_TEMPERATURE`
(0.1), `LLM_MAX_TOKENS` (700), `LLM_CONTEXT_TOKENS` (8192, Ollama), `ANSWER_MIN_SCORE` (0.30),
`ANSWER_TOP_K` (5), `ANSWER_HISTORY_MESSAGES` (6).

## Changing the model runtime

The code depends only on LangChain's `Embeddings` interface. `app/embeddings/factory.py` builds it
from `EMBEDDING_PROVIDER`; for a runtime that is neither Ollama nor OpenAI-compatible, add one
function to `PROVIDERS`. In Docker Compose, remove `ollama` from `COMPOSE_PROFILES` and set
`EMBEDDING_BASE_URL` to the other runtime. `ai_db` records which model produced the stored vectors
(`embedding_config`): a different model is accepted while no chunks exist, and refused (re-index
first) once they do. The chat model is chosen the same way in `app/llm/factory.py` (`LLM_PROVIDER`,
`LLM_MODEL`, `LLM_BASE_URL`); changing it needs no re-indexing.

## Metrics

AI Service `:8000/metrics`: `ai_retrieval_requests_total{outcome}`, `ai_retrieval_seconds`,
`ai_answer_requests_total{outcome}` (answered, no_context, forbidden, embedding-unavailable, llm-unavailable, timeout), `ai_answer_seconds`.
Ingestion Worker `:8001/metrics`: `ingestion_events_total{event_type,outcome}`,
`ingestion_documents_total{result}`, `ingestion_chunks_total`, `ingestion_document_seconds`,
`ingestion_retries_total`, `ingestion_dead_letters_total`, `ingestion_results_published_total`.

## Development

```bash
cd services/ai-service
uv venv .venv --python 3.13 && uv pip install --python .venv/bin/python -r requirements-dev.txt
.venv/bin/python -m pytest          # needs Docker (Testcontainers: pgvector, Kafka); fake embeddings

# Optional: the ollama and openai-compatible providers against a real local Ollama
OLLAMA_TEST_URL=http://localhost:11434 .venv/bin/python -m pytest tests/test_local_runtime.py
# (chat model: OLLAMA_TEST_CHAT_MODEL, default llama3.2)
```
