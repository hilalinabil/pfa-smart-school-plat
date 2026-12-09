"""Embedding model chosen by configuration, behind LangChain's ``Embeddings`` interface.

Nothing else in the code knows which runtime serves the model. To use another runtime:

* if it speaks the OpenAI embeddings API (most local servers do: vLLM, llama.cpp server,
  LM Studio, LocalAI): ``EMBEDDING_PROVIDER=openai-compatible`` + ``EMBEDDING_BASE_URL``,
  no code change;
* otherwise: write one builder function below and add it to ``PROVIDERS``.

Every returned vector is checked against ``EMBEDDING_DIMENSIONS`` (:class:`DimensionCheckedEmbeddings`),
so a misconfigured model fails loudly instead of storing vectors of the wrong size. Which model
produced the stored vectors is recorded in ai_db (``app/db/embedding_config.py``).
"""
from collections.abc import Callable

from langchain_core.embeddings import DeterministicFakeEmbedding, Embeddings

from app.config import Settings


class EmbeddingConfigurationError(RuntimeError):
    pass


def _base_url(s: Settings) -> str:
    if not s.embedding_base_url:
        raise EmbeddingConfigurationError(f"EMBEDDING_PROVIDER={s.embedding_provider} needs EMBEDDING_BASE_URL")
    return s.embedding_base_url


def _ollama(s: Settings) -> Embeddings:
    from langchain_ollama import OllamaEmbeddings
    return OllamaEmbeddings(model=s.embedding_model, base_url=_base_url(s))


def _openai_compatible(s: Settings) -> Embeddings:
    from langchain_openai import OpenAIEmbeddings
    return OpenAIEmbeddings(
        model=s.embedding_model,
        openai_api_base=_base_url(s),
        # The OpenAI client insists on a key; local servers usually ignore it. Set
        # EMBEDDING_API_KEY when the server checks one.
        openai_api_key=s.embedding_api_key or "unused",
        # Send plain text: OpenAI's tokenizer (tiktoken) does not match local models.
        check_embedding_ctx_length=False,
        tiktoken_enabled=False,
    )


def _openai(s: Settings) -> Embeddings:
    from langchain_openai import OpenAIEmbeddings
    if not s.embedding_api_key:
        raise EmbeddingConfigurationError("EMBEDDING_PROVIDER=openai needs EMBEDDING_API_KEY")
    return OpenAIEmbeddings(model=s.embedding_model, openai_api_key=s.embedding_api_key,
                            dimensions=s.embedding_dimensions)   # text-embedding-3-* can shorten


def _fake(s: Settings) -> Embeddings:
    return DeterministicFakeEmbedding(size=s.embedding_dimensions)


PROVIDERS: dict[str, Callable[[Settings], Embeddings]] = {
    "ollama": _ollama,
    "openai-compatible": _openai_compatible,
    "openai": _openai,
    "fake": _fake,
}


class DimensionCheckedEmbeddings(Embeddings):
    """Wraps any LangChain ``Embeddings`` and rejects vectors of an unexpected size."""

    def __init__(self, inner: Embeddings, dimensions: int, model_name: str):
        self.inner = inner
        self.dimensions = dimensions
        self.model_name = model_name

    def _check(self, vectors: list[list[float]]) -> list[list[float]]:
        for vector in vectors:
            if len(vector) != self.dimensions:
                raise EmbeddingConfigurationError(
                    f"Embedding model {self.model_name!r} returned {len(vector)} dimensions; "
                    f"EMBEDDING_DIMENSIONS is {self.dimensions}")
        return vectors

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        return self._check(self.inner.embed_documents(texts))

    def embed_query(self, text: str) -> list[float]:
        return self._check([self.inner.embed_query(text)])[0]


def create_embeddings(settings: Settings) -> DimensionCheckedEmbeddings:
    builder = PROVIDERS.get(settings.embedding_provider)
    if builder is None:
        raise EmbeddingConfigurationError(
            f"Unknown EMBEDDING_PROVIDER {settings.embedding_provider!r}; "
            f"known: {', '.join(sorted(PROVIDERS))}")
    if settings.embedding_dimensions < 1 or settings.embedding_dimensions > 2000:
        # pgvector's HNSW index supports up to 2000 dimensions for the vector type.
        raise EmbeddingConfigurationError("EMBEDDING_DIMENSIONS must be between 1 and 2000")
    return DimensionCheckedEmbeddings(builder(settings), settings.embedding_dimensions,
                                      settings.embedding_model)
