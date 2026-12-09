"""Prometheus metrics of the Ingestion Worker (README §14: document-processing metrics)."""
from prometheus_client import Counter, Histogram

EVENTS = Counter("ingestion_events_total", "document.events messages handled", ["event_type", "outcome"])
DOCUMENTS = Counter("ingestion_documents_total", "Indexing results", ["result"])   # indexed / failed
CHUNKS = Counter("ingestion_chunks_total", "Chunks stored")
DURATION = Histogram("ingestion_document_seconds", "Time to extract, embed and store one document",
                     buckets=(0.5, 1, 2, 5, 10, 30, 60, 120, 300, 600))
RETRIES = Counter("ingestion_retries_total", "Temporary failures retried")
DEAD_LETTERS = Counter("ingestion_dead_letters_total", "Messages sent to the dead-letter topic")
RESULTS_PUBLISHED = Counter("ingestion_results_published_total", "Results published from the outbox", ["event_type"])
