# audit-service

Spring Boot 4, port 8086, database `audit_db`. Append-only log of the platform's domain events
(README §8), searchable by authorized users. Consumes only; publishes nothing. Design and
results: [docs/phase-7-notifications-audit.md](../../docs/phase-7-notifications-audit.md).

## What it records

Every event of `identity.events`, `user.events`, `document.events`, `request.events` and
`assistant.events`, one row per event ID: event type and version, topic, producer, **actor**
(who did it), **subject** (the message key and its type), **department** (when the event has
one), correlation ID, occurrence time, and the payload without secret-looking fields.
`notification.commands` is not audited (one-time secrets).

- A database trigger refuses `UPDATE`, `DELETE` and `TRUNCATE` on `audit_log`.
- A redelivered event is skipped (unique `event_id`).
- First start reads the topics from the beginning, so earlier events still kept by Kafka are
  recorded too.
- Failures: 5 attempts from 1 s, doubling, then `<topic>.audit-service.dlt`; malformed messages
  go there at once. Replay: `scripts/dlt.py`.

## API

| Method and path | Permission |
|---|---|
| `GET /api/v1/audit/events?actorId&subjectId&eventType&departmentCode&from&to&page&size` | `audit:read:all` (everything) or `audit:read:department` (only the departments in the token's `scopes.department`) |
| `GET /api/v1/audit/events/{id}` | same; 404 outside the caller's scope |

Contract: [audit-service.yaml](../../contracts/openapi/audit-service.yaml).

## Configuration and metrics

`infrastructure/config-repo/audit-service.yml`; from `.env`: `AUDIT_DB_*`, `JWT_*`.
Metric: `audit_events_total{topic,outcome=recorded|duplicate}`.

## Tests

```bash
./mvnw -pl services/audit-service verify     # Docker needed (Testcontainers)
```
