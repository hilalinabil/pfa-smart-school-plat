# Phase 8: Request Service

Phase 8 adds the administrative request workflow (README §4.4): a student asks for a
certificate, a transcript, a grade review or an internship agreement; staff take it, ask for
more information if needed, approve or reject it, and both sides follow every step.

Related: [request-service](../services/request-service/README.md), contracts
[request-service.yaml](../contracts/openapi/request-service.yaml),
[request.events](../contracts/events/request.events.md).

## 1. Summary

| Part | Result |
|---|---|
| Request Service (Spring Boot, 8083, `request_db`) | Request types, submission with attachments, scoped access, status workflow, assignment, comments (public and internal), history |
| Events | `request.events` (5 event types) through a transactional outbox |
| Notification Service | In-app notifications for the requester and the assignee |
| Audit Service | Every request event recorded, searchable by department |
| Platform | compose service + attachments volume, gateway route, Prometheus job, DLT topics |

## 2. Architecture

```
Angular ─▶ Nginx ─▶ Gateway ─▶ request-service ──▶ request_db (requests, history, outbox, directory)
                                    │      └────▶ attachments volume
                                    └─outbox─▶ request.events ─┬─▶ notification-service (in-app)
                                                               └─▶ audit-service
user.events, identity.events ─▶ request-service (user directory: names, department, staff)
```

Request-service never calls another service synchronously: names and departments come from its
own copy of the user directory, built from events (read from the beginning, so users created
before the service existed are known).

## 3. Request types

Seeded types (admins with `platform:configure` add, edit or deactivate them):

| Code | Label | Handled by | Attachment required |
|---|---|---|---|
| `attestation-scolarite` | Attestation de scolarité | scolarite | no |
| `releve-notes` | Relevé de notes | scolarite | no |
| `reclamation-note` | Réclamation de note | the student's department | no |
| `convention-stage` | Convention de stage | the student's department | yes |

The handling department decides who sees the request in a department queue
(`request:read:department`).

## 4. Status workflow

| From | Staff (`request:process`) | Requester |
|---|---|---|
| SUBMITTED | UNDER_REVIEW, REJECTED | CANCELLED |
| UNDER_REVIEW | NEED_MORE_INFORMATION, APPROVED, REJECTED | CANCELLED |
| NEED_MORE_INFORMATION | UNDER_REVIEW, REJECTED | UNDER_REVIEW (also automatic when they comment), CANCELLED |
| APPROVED | CLOSED | |
| REJECTED, CLOSED, CANCELLED | final | final |

- `REJECTED` and `NEED_MORE_INFORMATION` need a reason, shown to the requester.
- An invalid move answers 409; every move is written to the history with who, when and why.
- Internal comments are visible to staff only and never notified to the requester.

## 5. Access

| Who | Sees |
|---|---|
| Requester | their own requests |
| Assignee | requests assigned to them (`request:read:assigned`) |
| Department manager | requests handled by their departments (`request:read:department`, token `scopes.department`) |
| Administrator | everything (`request:read:all`) |

A request outside the caller's access answers **404**, not 403, so its existence is not leaked.

## 6. Attachments

PDF, DOCX, JPEG and PNG only, detected from the file content (415 otherwise; 400 when the file
name says something else). 10 MB per file, 10 per request. Files are stored on the
`request-attachments-storage` volume, never in the database, under a generated name.

## 7. Tests

| Test | Result (2026-12-10) |
|---|---|
| `./mvnw -pl services/request-service verify` (Testcontainers: PostgreSQL, Kafka) | 12/12 |
| notification-service and audit-service tests for the new events | 15/15, 6/6 |
| `scripts/e2e-phase8.py` on the running platform: types, validation, submission, scoped access, workflow, assignment, comments, attachments, notifications, audit, metrics | 64/64 |

Bug found by the live test and fixed: the image did not create the attachments folder, so the
volume belonged to root and every upload failed (500). The Dockerfile now creates it for the
service user, as document-service does.
