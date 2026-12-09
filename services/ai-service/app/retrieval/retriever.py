"""LangChain ``BaseRetriever`` over :class:`ChunkSearch`, for use in chains (Phase 6: prompts,
chat model). The caller's access is fixed when the retriever is built, from the verified token:
a chain cannot widen it.
"""
from langchain_core.callbacks import CallbackManagerForRetrieverRun
from langchain_core.documents import Document
from langchain_core.embeddings import Embeddings
from langchain_core.retrievers import BaseRetriever
from pydantic import ConfigDict

from app.retrieval.access import CallerAccess
from app.retrieval.search import ChunkSearch


class AccessFilteredRetriever(BaseRetriever):
    model_config = ConfigDict(arbitrary_types_allowed=True)

    embeddings: Embeddings
    search: ChunkSearch
    access: CallerAccess
    top_k: int = 5
    categories: list[str] | None = None

    def _get_relevant_documents(self, query: str, *,
                                run_manager: CallbackManagerForRetrieverRun) -> list[Document]:
        vector = self.embeddings.embed_query(query)
        return [
            Document(id=str(c.chunk_id), page_content=c.content, metadata={
                "chunkId": str(c.chunk_id), "documentId": str(c.document_id),
                "versionNumber": c.version_number, "chunkIndex": c.chunk_index, "title": c.title,
                "filename": c.filename, "categoryCode": c.category_code, "pageNumber": c.page_number,
                "score": c.score})
            for c in self.search.search(vector, self.access, self.top_k, self.categories)
        ]
