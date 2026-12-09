"""Chat model chosen by configuration, behind LangChain's ``BaseChatModel`` interface.

Same pattern as ``app/embeddings/factory.py``: the rest of the code never knows which runtime
serves the model. To use another runtime:

* OpenAI-style ``/v1/chat/completions`` API (vLLM, llama.cpp server, LM Studio, LocalAI, Ollama):
  ``LLM_PROVIDER=openai-compatible`` + ``LLM_BASE_URL``, no code change;
* otherwise: one builder function added to ``PROVIDERS``.
"""
from collections.abc import Callable

from langchain_core.language_models import BaseChatModel
from langchain_core.language_models.fake_chat_models import FakeListChatModel

from app.config import Settings


class ChatModelConfigurationError(RuntimeError):
    pass


def _base_url(s: Settings) -> str:
    if not s.llm_base_url:
        raise ChatModelConfigurationError(f"LLM_PROVIDER={s.llm_provider} needs LLM_BASE_URL")
    return s.llm_base_url


def _ollama(s: Settings) -> BaseChatModel:
    from langchain_ollama import ChatOllama
    return ChatOllama(model=s.llm_model, base_url=_base_url(s), temperature=s.llm_temperature,
                      num_predict=s.llm_max_tokens, num_ctx=s.llm_context_tokens,
                      client_kwargs={"timeout": s.llm_timeout_seconds})


def _openai_compatible(s: Settings) -> BaseChatModel:
    from langchain_openai import ChatOpenAI
    return ChatOpenAI(model_name=s.llm_model, openai_api_base=_base_url(s),
                      openai_api_key=s.llm_api_key or "unused",   # most local servers ignore it
                      temperature=s.llm_temperature, max_tokens=s.llm_max_tokens,
                      request_timeout=s.llm_timeout_seconds, max_retries=0)


def _openai(s: Settings) -> BaseChatModel:
    from langchain_openai import ChatOpenAI
    if not s.llm_api_key:
        raise ChatModelConfigurationError("LLM_PROVIDER=openai needs LLM_API_KEY")
    return ChatOpenAI(model_name=s.llm_model, openai_api_key=s.llm_api_key, temperature=s.llm_temperature,
                      max_tokens=s.llm_max_tokens, request_timeout=s.llm_timeout_seconds, max_retries=0)


def _fake(s: Settings) -> BaseChatModel:
    # Tests and offline development only: always the same answer, citing the first source.
    return FakeListChatModel(responses=["Réponse de test fondée sur la source [1]."])


PROVIDERS: dict[str, Callable[[Settings], BaseChatModel]] = {
    "ollama": _ollama,
    "openai-compatible": _openai_compatible,
    "openai": _openai,
    "fake": _fake,
}


def create_chat_model(settings: Settings) -> BaseChatModel:
    builder = PROVIDERS.get(settings.llm_provider)
    if builder is None:
        raise ChatModelConfigurationError(
            f"Unknown LLM_PROVIDER {settings.llm_provider!r}; known: {', '.join(sorted(PROVIDERS))}")
    return builder(settings)
