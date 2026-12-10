# reporting-service

Spring Boot 4, port 8087, database `reporting_db`. Dashboard statistics (README §4.6) built only
from the platform's domain events: it never reads another service's database and is never called
by another service. Design and results: [docs/phase-9-frontend.md](../../docs/phase-9-frontend.md#reporting-service).

## Read models (built from events)

| Table | One row per | From |
|---|---|---|
| `request_fact` | request: type, department, status, assignee, submitted / decided / finished times | `request.events` |
| `user_fact` | user: type, department, account status | `user.events`, `identity.events` |
| `document_fact` | document: category, visibility, department, indexing status of the current version | `document.events`, `document.processing.results` |
| `assistant_answer` | assistant answer: status (`ANSWERED` / `NO_CONTEXT`), latency, citations (no text) | `assistant.events` |

- Each event is applied once (`processed_event`, same transaction).
- Events of different topics may arrive in any order (e.g. on a rebuild): rows are upserted, and
  an older event never overwrites a newer state (time and version checks).
- First start reads every topic from the beginning, so the figures include what happened before
  the service was deployed. To rebuild: empty the tables and reset the consumer group offsets.
- Failures: 5 attempts from 1 s, doubling, then `<topic>.reporting-service.dlt`; malformed
  messages go there at once. Replay: `scripts/dlt.py`.

## API

| Method and path | Permission |
|---|---|
| `GET /api/v1/reports/overview?days=30` (7–365) | `report:read:all` (everything) or `report:read:department` (requests, documents and users of the departments in `scopes.department`; no assistant figures) |

Returns requests (total, open, unassigned, decided, average decision time, by status / type /
department, submitted per day), documents (total, by indexing status, by category), users (by
type, by account status) and assistant figures (questions, answers without context, latency, per
day). Contract: [reporting-service.yaml](../../contracts/openapi/reporting-service.yaml).

## Configuration and metrics

`infrastructure/config-repo/reporting-service.yml`; from `.env`: `REPORTING_DB_*`,
`REPORTING_TIME_ZONE` (calendar of the per-day series), `JWT_*`.
Metric: `reporting_events_total{topic,outcome=applied|duplicate}`.

## Tests

```bash
./mvnw -pl services/reporting-service verify   # Docker needed (Testcontainers), 8 tests
```
