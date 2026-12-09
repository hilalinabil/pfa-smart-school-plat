# `document.processing.results` (producer: Ingestion Worker, key: documentId)

Consumer: document-service (indexing status, README §7.1 step 10); later Notification, Reporting.
The Ingestion Worker (`services/ai-service`, Phase 5) sends one result for each
`DocumentProcessingRequested` it handles. The result is written to the worker's outbox in the same
transaction as the chunks, so a result exists if and only if the chunks were stored (or the
failure recorded).

All events are version 1. Envelope as in [README.md](README.md), with `producer: "ingestion-worker"`.

## How document-service applies a result

- Recorded once per `eventId` (redeliveries ignored).
- Ignored if the document is unknown or deleted, or if `versionNumber` is not the document's
  current version (a newer version was uploaded meanwhile and has its own request).
- Otherwise the document becomes `INDEXED`, or `FAILED` with `reason` (first 1000 characters
  shown to staff, who can resubmit it: `POST /api/v1/documents/{id}/reindex`).
- A message that cannot be read (bad JSON, missing `documentId` / `versionNumber`) goes to
  `document.processing.results.document-service.dlt`.

## `DocumentIndexed` v1

| Field | Type | Notes |
|---|---|---|
| `documentId` | UUID | |
| `versionNumber` | integer | From the request. |
| `chunkCount` | integer, optional | Informational. |

## `DocumentProcessingFailed` v1

| Field | Type | Notes |
|---|---|---|
| `documentId` | UUID | |
| `versionNumber` | integer | From the request. |
| `reason` | string | Human-readable, shown to staff (e.g. `No extractable text (scanned image?)`). No stack traces. |
| `retryable` | boolean, optional | Informational: whether a resubmission may succeed. |

```json
{
  "eventId": "44c1…", "eventType": "DocumentProcessingFailed", "eventVersion": 1,
  "occurredAt": "2026-12-08T10:16:30Z", "producer": "ingestion-worker", "correlationId": "c0ffee…",
  "payload": { "documentId": "9a1d…", "versionNumber": 1,
               "reason": "No extractable text (scanned image?)", "retryable": false }
}
```
