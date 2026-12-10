# request-service

Spring Boot 4, port 8083, database `request_db`. Administrative requests (README §4.4): students
submit them with attachments, staff review, assign and process them through a fixed status
workflow, with comments and a full history. Design and results:
[docs/phase-8-requests.md](../../docs/phase-8-requests.md).

## API (`/api/v1/requests`)

| Method and path | Permission |
|---|---|
| `GET /types` | signed in (inactive types only with `platform:configure`) |
| `POST /types`, `PUT /types/{code}` | `platform:configure` |
| `POST /` (multipart: `request` JSON + `files`) | `request:create` |
| `GET /?view=MINE\|ASSIGNED_TO_ME\|ALL&status&type&unassigned&page&size` | any `request:read:*` (ALL = department or all, by scope) |
| `GET /{id}` | can read this request, else 404 |
| `POST /{id}/transitions` `{status, reason}` | staff `request:process`, or the requester for their own moves |
| `PUT /{id}/assignee` `{userId}` | `request:assign` |
| `GET /staff` | `request:assign` (staff who can be assigned, from the user directory) |
| `POST /{id}/comments` `{body, internal}` | `request:comment` (`internal` = staff only) |
| `POST /{id}/attachments`, `GET /{id}/attachments/{aid}/content` | can read this request |

The detail answer carries an `actions` block (allowed moves, can comment / assign / attach), so
clients never re-implement the rules. Contract:
[request-service.yaml](../../contracts/openapi/request-service.yaml).

## Rules

- Workflow: see `service/StatusWorkflow.java` and the doc. `REJECTED` and
  `NEED_MORE_INFORMATION` need a reason; a requester's comment while information is requested
  moves the request back to `UNDER_REVIEW`.
- Read access: requester, assignee, `request:read:department` for the handling department,
  `request:read:all`. Anything else answers 404 (no existence leak).
- Attachments: PDF, DOCX, JPEG, PNG detected from the content (415 otherwise, 400 if the name
  disagrees), 10 MB each, 10 per request, stored under `REQUEST_ATTACHMENTS_STORAGE_PATH`.
- Events: `request.events` through a transactional outbox
  ([request.events](../../contracts/events/request.events.md)). Consumes `user.events` and
  `identity.events` to keep a small user directory (names, department, staff flag).
- Failures: 5 attempts with back-off, then `<topic>.request-service.dlt`; replay with
  `scripts/dlt.py`.

## Configuration and metrics

`infrastructure/config-repo/request-service.yml`; from `.env`: `REQUEST_DB_*`,
`REQUEST_ATTACHMENTS_STORAGE_PATH`, `JWT_*`. Metrics: `requests_submitted_total{type}`,
`requests_status_changes_total{to}`.

## Tests

```bash
./mvnw -pl services/request-service verify   # Docker needed (Testcontainers), 12 tests
E2E_ADMIN_PASSWORD=... python3 scripts/e2e-phase8.py   # live platform, 64 checks
```
