# `request.events` (producer: request-service, key: requestId)

Consumers: notification-service (Phase 8, consumer group `notification-service`), audit-service
(Phase 7, group `audit-service`); later Reporting.

Every event repeats what a consumer needs to route it (requester, assignee, department, reference,
type), so no consumer calls the Request Service. **Comment texts and file contents are never
published**: only their IDs (and, for files, name, type and size).

All events are version 1. `status`, `fromStatus`, `toStatus`: `SUBMITTED` | `UNDER_REVIEW` |
`NEED_MORE_INFORMATION` | `APPROVED` | `REJECTED` | `CLOSED` | `CANCELLED` (workflow in
[openapi/request-service.yaml](../openapi/request-service.yaml)). `departmentCode` is the
department that handles the request (user-service code, e.g. `scolarite`, `info`) or `null`.

Fields common to all events:

| Field | Type | Notes |
|---|---|---|
| `requestId` | UUID | Also the message key. |
| `reference` | string | `DEM-<year>-<6 digits>`, shown to people. |
| `typeCode`, `typeLabel` | string | Request type at the time of the event. |
| `requesterId` | UUID | Who submitted it. |
| `departmentCode` | string \| null | |

## How consumers use them

| Event | notification-service (category `REQUEST`, link `/requests/{requestId}`) | audit-service |
|---|---|---|
| `RequestSubmitted` | Requester: "Demande enregistrée" | actor `submittedBy` |
| `RequestAssigned` | New assignee: "Nouvelle demande assignée" (not if they assigned themselves) | actor `assignedBy` |
| `RequestStatusChanged` | Requester, when someone else moved it ("Demande DEM-… <status>", with the reason); assignee, when the requester cancels | actor `changedBy` |
| `RequestCommentAdded` | Not internal: the other side (requester ↔ assignee) | actor `addedBy` |
| `RequestAttachmentAdded` | none | actor `addedBy` |

Nobody is notified of their own action. Each `eventId` is applied once; failing messages go to
`request.events.notification-service.dlt` / `request.events.audit-service.dlt`.

## `RequestSubmitted` v1

A request was submitted (README §7.3 step 2). Its first history entry is `null → SUBMITTED`.
Attachments sent with the submission are published as `RequestAttachmentAdded` too.

| Field | Type | Notes |
|---|---|---|
| common fields | | |
| `subject` | string | Short title written by the requester (≤ 200 characters). |
| `status` | string | Always `SUBMITTED`. |
| `submittedBy` | UUID | Equals `requesterId`. |
| `submittedAt` | ISO-8601 instant | |

```json
{
  "eventId": "7c2e…", "eventType": "RequestSubmitted", "eventVersion": 1,
  "occurredAt": "2026-12-10T09:00:00Z", "producer": "request-service", "correlationId": "c0ffee…",
  "payload": {
    "requestId": "4b1f…", "reference": "DEM-2026-000042", "typeCode": "reclamation-note",
    "typeLabel": "Réclamation de note", "subject": "Note de l'examen d'algorithmique",
    "requesterId": "1d3e…", "departmentCode": "info", "status": "SUBMITTED",
    "submittedBy": "1d3e…", "submittedAt": "2026-12-10T09:00:00Z"
  }
}
```

## `RequestAssigned` v1

The assignee changed (assigned, reassigned or unassigned).

| Field | Type | Notes |
|---|---|---|
| common fields | | |
| `status` | string | Status at the time. |
| `assigneeId` | UUID \| null | `null` = unassigned. |
| `previousAssigneeId` | UUID \| null | |
| `assignedBy` | UUID | |

## `RequestStatusChanged` v1

A status change (README §7.3 step 5), also recorded in the request history.

| Field | Type | Notes |
|---|---|---|
| common fields | | |
| `assigneeId` | UUID \| null | |
| `fromStatus`, `toStatus` | string | |
| `reason` | string \| null | Given for `REJECTED` and `NEED_MORE_INFORMATION`; shown to the requester. |
| `changedBy` | UUID | The requester for their own moves (`CANCELLED`, back to `UNDER_REVIEW`), staff otherwise. |
| `changedAt` | ISO-8601 instant | |

```json
{
  "eventId": "91aa…", "eventType": "RequestStatusChanged", "eventVersion": 1,
  "occurredAt": "2026-12-10T11:30:00Z", "producer": "request-service", "correlationId": "c0ffee…",
  "payload": {
    "requestId": "4b1f…", "reference": "DEM-2026-000042", "typeCode": "reclamation-note",
    "typeLabel": "Réclamation de note", "requesterId": "1d3e…", "departmentCode": "info",
    "assigneeId": "77ab…", "fromStatus": "UNDER_REVIEW", "toStatus": "NEED_MORE_INFORMATION",
    "reason": "Précisez le module et la date de l'examen.", "changedBy": "77ab…",
    "changedAt": "2026-12-10T11:30:00Z"
  }
}
```

## `RequestCommentAdded` v1

| Field | Type | Notes |
|---|---|---|
| common fields | | |
| `assigneeId` | UUID \| null | |
| `status` | string | Status when the comment was added. |
| `commentId` | UUID | The text stays in request_db. |
| `internal` | boolean | Staff-only comment: consumers must not tell the requester about it. |
| `addedBy` | UUID | Author. |

## `RequestAttachmentAdded` v1

| Field | Type | Notes |
|---|---|---|
| common fields | | |
| `assigneeId` | UUID \| null | |
| `status` | string | |
| `attachmentId` | UUID | |
| `filename` | string | Cleaned name, extension matching the real type. |
| `contentType` | string | Detected from the content: `application/pdf`, DOCX, `image/jpeg`, `image/png`. |
| `sizeBytes` | integer | |
| `addedBy` | UUID | |
