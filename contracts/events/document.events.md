# `document.events` (producer: document-service, key: documentId)

Consumers: Ingestion Worker (Phase 5, consumer group `ingestion-worker`); later Notification,
Audit, Reporting.

## How the Ingestion Worker applies these events

| Event | Effect in `ai_db` |
|---|---|
| `DocumentProcessingRequested` | Index `versionNumber`: extract, chunk, embed; replace the document's chunks in one transaction; answer on `document.processing.results`. Ignored if a newer version is already indexed. |
| `DocumentAccessChanged` | Update `visibility` / `departmentCode` on the document and **all its chunks** in one statement. |
| `DocumentMetadataUpdated` | Update the title and category used in citations. |
| `DocumentDeleted` | Delete the document's chunks. |
| `DocumentUploaded` | Ignored (indexing is driven by `DocumentProcessingRequested`). |

Each `eventId` is applied once (`processed_event`). A message that cannot be read goes to
`document.events.ingestion-worker.dlt`.

All events are version 1. Values of `visibility`: `PUBLIC` | `RESTRICTED`. `departmentCode` is a
department code from user-service (e.g. `scolarite`, `info`) or `null` (no department).
Access rule (README §8.1): `PUBLIC` → readable with `document:read:public`; `RESTRICTED` →
`document:read:restricted` and, if `departmentCode` is set, that department in the token's
`scopes.department` (a token without department scopes is not limited).

## `DocumentProcessingRequested` v1

The Ingestion Worker must (re)index one version of a document (README §7.1 step 5). Sent on
upload, on every new version, and when staff resubmit a document whose indexing failed.
The worker answers on [`document.processing.results`](document.processing.results.md).

| Field | Type | Notes |
|---|---|---|
| `documentId` | UUID | |
| `versionNumber` | integer ≥ 1 | The version to index. It replaces any earlier version's chunks. |
| `storageKey` | string | Path of the file relative to the `document-storage` volume root (mounted read-only by the worker), e.g. `2026/12/5b0c…`. No extension. |
| `contentType` | string | Detected from the content: `application/pdf`, `application/vnd.openxmlformats-officedocument.wordprocessingml.document` or `text/plain` (encoding not guaranteed to be UTF-8). |
| `sha256` | string | Hex SHA-256 of the file; the worker may verify it. |
| `filename` | string | Original name, for display and citations only. |
| `title` | string | For citations. |
| `categoryCode` | string | |
| `visibility`, `departmentCode` | | Access rules to attach to every chunk. |
| `reason` | `UPLOAD` \| `NEW_VERSION` \| `RETRY` | |
| `requestedBy` | UUID | User who uploaded or resubmitted. |

```json
{
  "eventId": "0b7e…", "eventType": "DocumentProcessingRequested", "eventVersion": 1,
  "occurredAt": "2026-12-08T10:15:00Z", "producer": "document-service", "correlationId": "c0ffee…",
  "payload": {
    "documentId": "9a1d…", "versionNumber": 1, "storageKey": "2026/12/5b0c2f4e-…",
    "contentType": "application/pdf", "sha256": "3f7a…", "filename": "Règlement des examens.pdf",
    "title": "Règlement des examens", "categoryCode": "reglements",
    "visibility": "PUBLIC", "departmentCode": null, "reason": "UPLOAD", "requestedBy": "1d3e…"
  }
}
```

## `DocumentUploaded` v1

A new document (version 1) was uploaded. Not needed for indexing (see above); for notification,
audit and reporting.

| Field | Type | Notes |
|---|---|---|
| `documentId` | UUID | |
| `title`, `categoryCode`, `visibility`, `departmentCode` | | |
| `versionNumber` | integer | Always `1`. |
| `filename`, `contentType` | string | |
| `sizeBytes` | integer | |
| `uploadedBy` | UUID | |

## `DocumentMetadataUpdated` v1

Title, description or category changed. Snapshot after the change. Consumers that copy titles
(e.g. for citations) refresh them; the file and the access rules did not change.

| Field | Type |
|---|---|
| `documentId` | UUID |
| `title` | string |
| `description` | string, nullable |
| `categoryCode` | string |
| `updatedBy` | UUID |

## `DocumentAccessChanged` v1

Visibility or department changed. The Ingestion Worker must update the access metadata of all
chunks of the document **before** the assistant can return them to users who lost access.

| Field | Type |
|---|---|
| `documentId` | UUID |
| `visibility`, `departmentCode` | after the change |
| `previousVisibility`, `previousDepartmentCode` | before the change |
| `changedBy` | UUID |

## `DocumentDeleted` v1

Logical deletion: the document is hidden everywhere. The Ingestion Worker removes its chunks; the
assistant must no longer cite it. Files and history stay in document-service.

| Field | Type |
|---|---|
| `documentId` | UUID |
| `deletedBy` | UUID |
