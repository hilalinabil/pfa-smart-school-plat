"""Settings of the AI bounded context, read from environment variables only.

The Python services do not use the Spring Config Server (README §11): every value comes from the
environment (``.env`` in Docker Compose). Names match ``.env.example``.

Nothing environment-specific has a default here: database, Kafka, token issuer, model runtime and
storage settings are **required**, so a missing variable stops the service at startup instead of
silently using a built-in value. Credentials are never logged (``repr=False``). Only tuning values
(chunk size, retries) have defaults.
"""
from functools import lru_cache
from typing import Literal

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=None, extra="ignore", case_sensitive=False)

    # PostgreSQL (ai_db, owned by the AI Service and the Ingestion Worker together)
    postgres_host: str
    postgres_port: int
    ai_db_name: str
    ai_db_user: str
    ai_db_password: str = Field(repr=False, min_length=1)

    # Embedding model (LangChain). The rest of the code only sees the LangChain ``Embeddings``
    # interface: changing the runtime or the model is configuration (app/embeddings/factory.py).
    #   ollama            Ollama (default; local)
    #   openai-compatible any server with an OpenAI-style /v1/embeddings API (vLLM, llama.cpp
    #                     server, LM Studio, LocalAI, ...): set EMBEDDING_BASE_URL
    #   openai            OpenAI's hosted API (needs EMBEDDING_API_KEY)
    #   fake              deterministic meaningless vectors: tests and offline development only
    embedding_provider: str
    embedding_model: str
    embedding_dimensions: int             # vector size the model returns; checked on every call
    embedding_base_url: str = ""          # not used by every provider (e.g. openai, fake)
    embedding_api_key: str = Field(default="", repr=False)

    # Chat model for answer generation (LangChain), same pattern as the embedding model
    # (app/llm/factory.py): ollama | openai-compatible | openai | fake (tests only).
    llm_provider: str
    llm_model: str
    llm_base_url: str = ""
    llm_api_key: str = Field(default="", repr=False)
    llm_temperature: float = 0.1          # factual answers: little creativity
    llm_max_tokens: int = 700             # answer length limit
    llm_context_tokens: int = 8192        # model context window (Ollama num_ctx)
    llm_timeout_seconds: float = 120.0    # one generation; the caller's timeout must be longer

    # Answering (RAG): below this cosine similarity of the best chunk, the documents are
    # considered not to contain the answer and the model is not called. Model-specific.
    answer_min_score: float = 0.30
    answer_top_k: int = 5
    answer_history_messages: int = 6      # earlier messages given to the model

    # Chunking
    chunk_size: int = 1000          # characters
    chunk_overlap: int = 150

    # Kafka (Ingestion Worker)
    kafka_bootstrap_servers: str
    worker_max_attempts: int = 5            # per event, for temporary failures (model runtime down)
    worker_retry_backoff_seconds: float = 2.0   # doubled after each attempt
    worker_metrics_port: int = 8001
    outbox_poll_seconds: float = 1.0

    # Document files: the document-storage volume, mounted read-only (README §5 "File storage")
    document_storage_path: str

    # Token verification (AI Service): same issuer and JWKS as the Spring services
    jwt_issuer: str
    jwt_jwks_uri: str

    def database_url(self) -> str:
        return (f"host={self.postgres_host} port={self.postgres_port} dbname={self.ai_db_name} "
                f"user={self.ai_db_user} password={self.ai_db_password}")


@lru_cache
def get_settings() -> Settings:
    return Settings()
