import pytest
from langchain_core.embeddings import DeterministicFakeEmbedding

from tests.support import make_settings
from app.embeddings.factory import (PROVIDERS, DimensionCheckedEmbeddings,
                                    EmbeddingConfigurationError, create_embeddings)


def test_fake_embeddings_are_deterministic():
    embeddings = create_embeddings(make_settings())
    assert embeddings.embed_query("Règlement des examens") == embeddings.embed_query("Règlement des examens")
    assert len(embeddings.embed_documents(["a", "b"])[1]) == 768


def test_ollama_with_embeddinggemma():
    from langchain_ollama import OllamaEmbeddings
    embeddings = create_embeddings(make_settings(embedding_provider="ollama", embedding_model="embeddinggemma",
                                                 embedding_base_url="http://ollama:11434"))
    assert isinstance(embeddings.inner, OllamaEmbeddings)
    assert embeddings.inner.model == "embeddinggemma"
    assert embeddings.inner.base_url == "http://ollama:11434"


def test_openai_compatible_server_takes_any_base_url():
    from langchain_openai import OpenAIEmbeddings
    embeddings = create_embeddings(make_settings(
        embedding_provider="openai-compatible", embedding_model="bge-m3",
        embedding_base_url="http://llama-server:8080/v1", embedding_dimensions=1024))
    assert isinstance(embeddings.inner, OpenAIEmbeddings)
    assert embeddings.inner.openai_api_base == "http://llama-server:8080/v1"
    assert embeddings.inner.check_embedding_ctx_length is False
    assert embeddings.dimensions == 1024


def test_hosted_openai_needs_a_key():
    with pytest.raises(EmbeddingConfigurationError, match="EMBEDDING_API_KEY"):
        create_embeddings(make_settings(embedding_provider="openai", embedding_model="text-embedding-3-small"))


def test_unknown_provider_lists_the_known_ones():
    with pytest.raises(EmbeddingConfigurationError, match="known: fake, ollama, openai, openai-compatible"):
        create_embeddings(make_settings(embedding_provider="nope"))


def test_a_new_provider_is_one_registered_function(monkeypatch):
    monkeypatch.setitem(PROVIDERS, "my-runtime", lambda s: DeterministicFakeEmbedding(size=s.embedding_dimensions))
    embeddings = create_embeddings(make_settings(embedding_provider="my-runtime", embedding_dimensions=16))
    assert len(embeddings.embed_query("x")) == 16


def test_vectors_of_the_wrong_size_are_rejected():
    checked = DimensionCheckedEmbeddings(DeterministicFakeEmbedding(size=1024), 768, "m")
    with pytest.raises(EmbeddingConfigurationError, match="returned 1024 dimensions"):
        checked.embed_query("x")
    with pytest.raises(EmbeddingConfigurationError):
        checked.embed_documents(["x"])


def test_dimensions_must_fit_the_hnsw_index():
    with pytest.raises(EmbeddingConfigurationError, match="between 1 and 2000"):
        create_embeddings(make_settings(embedding_provider="fake", embedding_dimensions=3072))


@pytest.mark.parametrize("provider", ["ollama", "openai-compatible"])
def test_local_runtimes_need_a_base_url(provider):
    with pytest.raises(EmbeddingConfigurationError, match="EMBEDDING_BASE_URL"):
        create_embeddings(make_settings(embedding_provider=provider))


def test_settings_have_no_built_in_environment_values(monkeypatch):
    import pydantic

    from app.config import Settings
    for name in ("POSTGRES_HOST", "AI_DB_PASSWORD", "KAFKA_BOOTSTRAP_SERVERS", "JWT_JWKS_URI", "EMBEDDING_MODEL"):
        monkeypatch.delenv(name, raising=False)
    with pytest.raises(pydantic.ValidationError) as error:
        Settings()
    missing = {e["loc"][0] for e in error.value.errors()}
    assert {"postgres_host", "ai_db_password", "kafka_bootstrap_servers", "jwt_jwks_uri",
            "embedding_model", "embedding_provider", "document_storage_path"} <= missing


def test_the_password_is_never_printed():
    assert "test-only" not in repr(make_settings())
