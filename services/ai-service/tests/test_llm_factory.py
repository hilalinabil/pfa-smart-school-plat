import pytest
from langchain_core.language_models.fake_chat_models import FakeListChatModel

from app.llm.factory import PROVIDERS, ChatModelConfigurationError, create_chat_model
from tests.support import make_settings


def test_ollama_chat_model():
    from langchain_ollama import ChatOllama
    model = create_chat_model(make_settings(llm_provider="ollama", llm_model="llama3.2",
                                            llm_base_url="http://ollama:11434", llm_max_tokens=500))
    assert isinstance(model, ChatOllama)
    assert (model.model, model.base_url, model.num_predict, model.temperature) == ("llama3.2", "http://ollama:11434", 500, 0.1)


def test_openai_compatible_server_takes_any_base_url():
    from langchain_openai import ChatOpenAI
    model = create_chat_model(make_settings(llm_provider="openai-compatible", llm_model="qwen2.5-7b-instruct",
                                            llm_base_url="http://vllm:8000/v1", llm_timeout_seconds=60))
    assert isinstance(model, ChatOpenAI)
    assert model.openai_api_base == "http://vllm:8000/v1"
    assert model.request_timeout == 60 and model.max_retries == 0


def test_hosted_openai_needs_a_key():
    with pytest.raises(ChatModelConfigurationError, match="LLM_API_KEY"):
        create_chat_model(make_settings(llm_provider="openai", llm_model="gpt-4o-mini"))


@pytest.mark.parametrize("provider", ["ollama", "openai-compatible"])
def test_local_runtimes_need_a_base_url(provider):
    with pytest.raises(ChatModelConfigurationError, match="LLM_BASE_URL"):
        create_chat_model(make_settings(llm_provider=provider))


def test_unknown_provider_lists_the_known_ones():
    with pytest.raises(ChatModelConfigurationError, match="known: fake, ollama, openai, openai-compatible"):
        create_chat_model(make_settings(llm_provider="nope"))


def test_a_new_provider_is_one_registered_function(monkeypatch):
    monkeypatch.setitem(PROVIDERS, "my-runtime", lambda s: FakeListChatModel(responses=[s.llm_model]))
    assert create_chat_model(make_settings(llm_provider="my-runtime", llm_model="m")).invoke("x").content == "m"
