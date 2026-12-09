"""AI Service HTTP API (FastAPI). Internal only: called by the Assistant Service, never routed by
Nginx or the API Gateway (README §5). Contract: contracts/openapi/ai-service.yaml.
"""
import logging
import re
import time
import uuid
from contextlib import asynccontextmanager
from typing import Annotated, Literal

from fastapi import Depends, FastAPI, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from prometheus_client import CONTENT_TYPE_LATEST, Counter, Histogram, generate_latest
from pydantic import BaseModel, ConfigDict, Field
from starlette.concurrency import run_in_threadpool
from starlette.exceptions import HTTPException as StarletteHTTPException

from app.api.errors import ApiError, error_response
from app.config import Settings, get_settings
from app.db.connection import create_pool
from app.db.startup import prepare_database
from app.embeddings.factory import EmbeddingConfigurationError, create_embeddings
from app.llm.factory import ChatModelConfigurationError, create_chat_model
from app.logging_setup import setup_logging
from app.rag.answering import AnswerGenerator, HistoryMessage, retrieval_query
from app.retrieval.access import CallerAccess
from app.retrieval.retriever import AccessFilteredRetriever
from app.retrieval.search import ChunkSearch
from app.security.tokens import InvalidToken, TokenVerifier

log = logging.getLogger("app.api")

RETRIEVALS = Counter("ai_retrieval_requests_total", "Retrieval requests", ["outcome"])
RETRIEVAL_SECONDS = Histogram("ai_retrieval_seconds", "Embedding + search time",
                              buckets=(0.05, 0.1, 0.25, 0.5, 1, 2, 5, 10, 30))
ANSWERS = Counter("ai_answer_requests_total", "Answer requests", ["outcome"])
ANSWER_SECONDS = Histogram("ai_answer_seconds", "Retrieval + generation time",
                           buckets=(1, 2, 5, 10, 20, 30, 60, 90, 120, 180))
_REQUEST_ID = re.compile(r"^[A-Za-z0-9._-]{1,100}$")
_CATEGORY = r"^[a-z0-9][a-z0-9_-]{0,99}$"


# ---------------------------------------------------------------------------- API models

class RetrieveRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    query: Annotated[str, Field(min_length=1, max_length=2000)]
    topK: Annotated[int, Field(ge=1, le=20)] = 5
    categoryCodes: Annotated[list[Annotated[str, Field(pattern=_CATEGORY)]] | None, Field(max_length=20)] = None


class HistoryMessageDto(BaseModel):
    model_config = ConfigDict(extra="forbid")
    role: Literal["user", "assistant"]
    content: Annotated[str, Field(min_length=1, max_length=8000)]


class AnswerRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    question: Annotated[str, Field(min_length=1, max_length=2000)]
    history: Annotated[list[HistoryMessageDto], Field(max_length=20)] = []
    topK: Annotated[int, Field(ge=1, le=20)] | None = None
    categoryCodes: Annotated[list[Annotated[str, Field(pattern=_CATEGORY)]] | None, Field(max_length=20)] = None


class CitationDto(BaseModel):
    index: int
    chunkId: str
    documentId: str
    versionNumber: int
    title: str
    filename: str
    pageNumber: int | None
    excerpt: str
    score: float


class AnswerResponse(BaseModel):
    status: Literal["ANSWERED", "NO_CONTEXT"]
    answer: str
    citations: list[CitationDto]
    model: str
    embeddingModel: str


class RetrievedChunkDto(BaseModel):
    chunkId: str
    documentId: str
    versionNumber: int
    chunkIndex: int
    title: str
    filename: str
    categoryCode: str
    pageNumber: int | None
    content: str
    score: float


class RetrieveResponse(BaseModel):
    chunks: list[RetrievedChunkDto]
    embeddingModel: str


# ---------------------------------------------------------------------------- application

@asynccontextmanager
async def lifespan(app: FastAPI):
    setup_logging()
    settings: Settings = get_settings()
    app.state.settings = settings
    app.state.embeddings = create_embeddings(settings)       # fail fast on a bad configuration
    prepare_database(settings)
    app.state.pool = create_pool(settings.database_url())
    app.state.search = ChunkSearch(app.state.pool)
    app.state.verifier = TokenVerifier(settings.jwt_jwks_uri, settings.jwt_issuer)
    app.state.answers = AnswerGenerator(create_chat_model(settings), settings.answer_min_score,
                                        settings.answer_history_messages)
    log.info("AI Service ready; embedding model %s (%s), chat model %s (%s)", settings.embedding_model,
             settings.embedding_provider, settings.llm_model, settings.llm_provider)
    yield
    app.state.pool.close()


def caller_access(request: Request) -> CallerAccess:
    header = request.headers.get("authorization", "")
    scheme, _, token = header.partition(" ")
    if scheme.lower() != "bearer" or not token:
        raise ApiError(401, "Missing bearer token", {"WWW-Authenticate": "Bearer"})
    try:
        claims = request.app.state.verifier.verify(token.strip())
    except InvalidToken as e:
        raise ApiError(401, str(e), {"WWW-Authenticate": 'Bearer error="invalid_token"'}) from e
    return CallerAccess.from_claims(claims)


def create_app() -> FastAPI:
    app = FastAPI(title="AI Service", version="1.0.0", lifespan=lifespan,
                  docs_url=None, redoc_url=None, openapi_url=None)   # contract: contracts/openapi/

    @app.middleware("http")
    async def request_id(request: Request, call_next):
        incoming = request.headers.get("x-request-id", "")
        request.state.request_id = incoming if _REQUEST_ID.match(incoming) else str(uuid.uuid4())
        response = await call_next(request)
        response.headers["X-Request-Id"] = request.state.request_id
        return response

    @app.exception_handler(ApiError)
    async def api_error(request: Request, e: ApiError):
        return error_response(request, e.status, e.message, headers=e.headers)

    @app.exception_handler(RequestValidationError)
    async def validation_error(request: Request, e: RequestValidationError):
        fields = [{"field": ".".join(str(p) for p in err["loc"][1:]) or "body", "message": err["msg"]}
                  for err in e.errors()]
        return error_response(request, 400, "Invalid request", fields)

    @app.exception_handler(StarletteHTTPException)
    async def http_error(request: Request, e: StarletteHTTPException):
        return error_response(request, e.status_code, str(e.detail))

    @app.exception_handler(Exception)
    async def unexpected(request: Request, e: Exception):
        log.exception("Unexpected error [%s]", getattr(request.state, "request_id", None))
        return error_response(request, 500, "Internal error")

    @app.post("/internal/v1/retrieve", response_model=RetrieveResponse)
    async def retrieve(body: RetrieveRequest, request: Request,
                       access: Annotated[CallerAccess, Depends(caller_access)]):
        if not access.reads_anything:
            RETRIEVALS.labels("forbidden").inc()
            raise ApiError(403, "The token grants no document read permission")
        retriever = AccessFilteredRetriever(
            embeddings=request.app.state.embeddings, search=request.app.state.search, access=access,
            top_k=body.topK, categories=body.categoryCodes)
        started = time.monotonic()
        try:
            documents = await run_in_threadpool(retriever.invoke, body.query)
        except EmbeddingConfigurationError:
            raise
        except Exception as e:
            if _is_database_error(e):
                raise
            log.warning("Embedding runtime unavailable [%s]: %s", request.state.request_id, type(e).__name__)
            RETRIEVALS.labels("unavailable").inc()
            raise ApiError(503, "The embedding service is unavailable; retry later") from e
        RETRIEVAL_SECONDS.observe(time.monotonic() - started)
        RETRIEVALS.labels("ok").inc()
        return RetrieveResponse(
            chunks=[RetrievedChunkDto(**{k: v for k, v in d.metadata.items() if k != "score"},
                                      content=d.page_content, score=d.metadata["score"]) for d in documents],
            embeddingModel=request.app.state.settings.embedding_model)

    @app.post("/internal/v1/answers", response_model=AnswerResponse)
    async def answer(body: AnswerRequest, request: Request,
                     access: Annotated[CallerAccess, Depends(caller_access)]):
        if not access.reads_anything:
            ANSWERS.labels("forbidden").inc()
            raise ApiError(403, "The token grants no document read permission")
        state = request.app.state
        history = [HistoryMessage(m.role, m.content) for m in body.history]
        retriever = AccessFilteredRetriever(
            embeddings=state.embeddings, search=state.search, access=access,
            top_k=body.topK or state.settings.answer_top_k, categories=body.categoryCodes)
        started = time.monotonic()
        try:
            documents = await run_in_threadpool(retriever.invoke, retrieval_query(body.question, history))
        except EmbeddingConfigurationError:
            raise
        except Exception as e:
            if _is_database_error(e):
                raise
            ANSWERS.labels("embedding-unavailable").inc()
            raise ApiError(503, "The embedding service is unavailable; retry later") from e
        try:
            result = await run_in_threadpool(state.answers.answer, body.question, history, documents)
        except ChatModelConfigurationError:
            raise
        except Exception as e:
            if _is_timeout(e):
                log.warning("Chat model timed out [%s]", request.state.request_id)
                ANSWERS.labels("timeout").inc()
                raise ApiError(504, "The language model did not answer in time; retry later") from e
            log.warning("Chat model unavailable [%s]: %s", request.state.request_id, type(e).__name__)
            ANSWERS.labels("llm-unavailable").inc()
            raise ApiError(503, "The language model is unavailable; retry later") from e
        ANSWER_SECONDS.observe(time.monotonic() - started)
        ANSWERS.labels(result.status.lower()).inc()
        return AnswerResponse(
            status=result.status, answer=result.text,
            citations=[CitationDto(index=c.index, chunkId=c.chunk_id, documentId=c.document_id,
                                   versionNumber=c.version_number, title=c.title, filename=c.filename,
                                   pageNumber=c.page_number, excerpt=c.excerpt, score=c.score)
                       for c in result.citations],
            model=state.settings.llm_model, embeddingModel=state.settings.embedding_model)

    @app.get("/health/live", include_in_schema=False)
    def live():
        return {"status": "UP"}

    @app.get("/health/ready", include_in_schema=False)
    def ready(request: Request):
        try:
            with request.app.state.pool.connection(timeout=3) as conn:
                conn.execute("SELECT 1")
        except Exception:
            log.warning("Readiness check: ai_db unreachable")
            return JSONResponse({"status": "DOWN"}, status_code=503)
        return {"status": "UP"}

    @app.get("/metrics", include_in_schema=False)
    def metrics():
        return Response(generate_latest(), media_type=CONTENT_TYPE_LATEST)

    return app


def _is_timeout(e: BaseException | None) -> bool:
    """True if the error, or one it was raised from, is a timeout (httpx, openai, asyncio)."""
    seen = 0
    while e is not None and seen < 10:
        if isinstance(e, TimeoutError) or "timeout" in type(e).__name__.lower():
            return True
        e, seen = e.__cause__ or e.__context__, seen + 1
    return False


def _is_database_error(e: Exception) -> bool:
    import psycopg
    import psycopg_pool
    return isinstance(e, psycopg.Error | psycopg_pool.PoolTimeout)


app = create_app()
