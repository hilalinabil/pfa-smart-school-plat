"""Grounded answer generation with LangChain (README §7.2 steps 7-8).

retrieved chunks (already access-filtered) -> keep the relevant ones -> prompt -> chat model ->
answer + citations. When no chunk is relevant enough the model is not called at all: the answer
is the fixed "not found" message (status NO_CONTEXT), so nothing can be invented.
"""
import re
from dataclasses import dataclass

from langchain_core.documents import Document
from langchain_core.language_models import BaseChatModel
from langchain_core.messages import AIMessage, BaseMessage, HumanMessage
from langchain_core.output_parsers import StrOutputParser

from app.rag.prompts import ANSWER_PROMPT, NOT_FOUND, format_context

ANSWERED = "ANSWERED"
NO_CONTEXT = "NO_CONTEXT"
_CITATION = re.compile(r"\[(\d{1,2})\]")
EXCERPT_CHARACTERS = 300
FALLBACK_SOURCES = 3
FALLBACK_MARGIN = 0.10


@dataclass(frozen=True)
class HistoryMessage:
    role: str        # "user" or "assistant"
    content: str


@dataclass(frozen=True)
class Citation:
    index: int
    chunk_id: str
    document_id: str
    version_number: int
    title: str
    filename: str
    page_number: int | None
    excerpt: str
    score: float


@dataclass(frozen=True)
class Answer:
    status: str
    text: str
    citations: list[Citation]
    context_chunks: int


def retrieval_query(question: str, history: list[HistoryMessage]) -> str:
    """Follow-up questions ("et pour le master ?") need the previous question to find anything."""
    previous = next((m.content for m in reversed(history) if m.role == "user"), None)
    return f"{previous}\n{question}" if previous else question


def _messages(history: list[HistoryMessage]) -> list[BaseMessage]:
    return [HumanMessage(m.content) if m.role == "user" else AIMessage(m.content) for m in history]


def _citation(index: int, doc: Document) -> Citation:
    m = doc.metadata
    text = " ".join(doc.page_content.split())
    excerpt = text if len(text) <= EXCERPT_CHARACTERS else text[:EXCERPT_CHARACTERS].rsplit(" ", 1)[0] + "…"
    return Citation(index, m["chunkId"], m["documentId"], m["versionNumber"], m["title"], m["filename"],
                    m.get("pageNumber"), excerpt, m["score"])


def _closest(documents: list[Document]) -> list[int]:
    best = max(d.metadata["score"] for d in documents)
    ranked = sorted(range(1, len(documents) + 1), key=lambda i: -documents[i - 1].metadata["score"])
    return sorted(i for i in ranked[:FALLBACK_SOURCES] if documents[i - 1].metadata["score"] >= best - FALLBACK_MARGIN)


class AnswerGenerator:
    def __init__(self, chat_model: BaseChatModel, min_score: float, history_messages: int):
        self.chain = ANSWER_PROMPT | chat_model | StrOutputParser()
        self.min_score = min_score
        self.history_messages = history_messages

    def answer(self, question: str, history: list[HistoryMessage], documents: list[Document]) -> Answer:
        relevant = [d for d in documents if d.metadata["score"] >= self.min_score]
        if not relevant:
            return Answer(NO_CONTEXT, NOT_FOUND, [], 0)
        text = self.chain.invoke({
            "context": format_context(relevant),
            "question": question,
            "history": _messages(history[-self.history_messages:] if self.history_messages else []),
        }).strip()
        if not text or NOT_FOUND[:40] in text:
            return Answer(NO_CONTEXT, NOT_FOUND, [], len(relevant))
        cited = sorted({int(n) for n in _CITATION.findall(text) if 1 <= int(n) <= len(relevant)})
        # A model that forgot the [n] markers still answered from these extracts only: list the
        # closest ones (at most FALLBACK_SOURCES, within FALLBACK_MARGIN of the best score).
        indexes = cited or _closest(relevant)
        return Answer(ANSWERED, text, [_citation(i, relevant[i - 1]) for i in indexes], len(relevant))
