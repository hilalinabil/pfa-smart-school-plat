# document-service

Document Service (README §4.2, §5, §7.1): the institutional document repository. Port **8082**,
database **`document_db`**, files in the **`document-storage`** volume (`DOCUMENT_STORAGE_PATH`).

Generic: it handles any accepted file the same way. Sample documents live outside the service, in
`samples/documents/`, and are uploaded through the API (`scripts/seed-documents.sh`).

## What it does

- Documents with title, description, category, **visibility** (`PUBLIC` / `RESTRICTED`) and an
  optional **department**; logical deletion.
- **Versions:** every upload is kept; the latest is current.
- **Files:** PDF, DOCX, TXT up to 20 MB. The type is detected from the content (not the name or
  the browser); the extension must match. Stored under random keys (`yyyy/MM/<uuid>`) through
  `DocumentStorage` (`LocalFileStorage` today). SHA-256 recorded.
- **Indexing status** `PENDING` → `INDEXED` / `FAILED`, from the Ingestion Worker's results; failed
  documents can be resubmitted.
- **Events** through a transactional outbox: see `contracts/events/document.events.md` and
  `contracts/events/document.processing.results.md`.

## Access rules (README §8.1)

Permissions come from the token (`perms`), departments from `scopes.department`. No role names.
- Read `PUBLIC`: `document:read:public` (or `:restricted`).
- Read `RESTRICTED`: `document:read:restricted`, and the document's department in the caller's
  departments when it has one. A token without departments is not limited (e.g. Administrateur).
- Manage (upload, update, delete, manage-access): the permission **and**, for callers limited to
  departments, a document of one of their departments.
- A document the caller cannot read answers **404** (its existence is not revealed).

## API (`/api/v1/documents`, through the gateway)

| Method and path | Permission | |
|---|---|---|
| `GET /categories` | read | Categories |
| `POST /categories` | `document:update` | `{code, name, description}` |
| `POST /` | `document:upload` | Multipart: `file` + `title`, `description`, `categoryCode`, `visibility`, `departmentCode` |
| `GET /` | read | Search: `q`, `category`, `department`, `visibility`, `indexingStatus`, `page`, `size` (≤ 100) |
| `GET /{id}` | read | Metadata + current version |
| `GET /{id}/content` | read | Current file (attachment) |
| `PUT /{id}` | `document:update` | `{title, description, categoryCode}` |
| `POST /{id}/versions` | `document:update` | Multipart `file`: new current version, indexing restarts |
| `GET /{id}/versions` | read | History |
| `GET /{id}/versions/{n}/content` | read | A given version's file |
| `PUT /{id}/access` | `document:manage-access` | `{visibility, departmentCode}` (both departments must be managed) |
| `POST /{id}/reindex` | `document:update` | Only when `FAILED` (409 otherwise) |
| `DELETE /{id}` | `document:delete` | Logical deletion (204) |

Errors use the platform's JSON format. `413` file too large, `415` unsupported type, `409`
concurrent change or reindex of a non-failed document.

## Configuration (`infrastructure/config-repo/document-service.yml`)

| Property | Default | |
|---|---|---|
| `documents.storage.path` | `${DOCUMENT_STORAGE_PATH}` | Storage directory (Docker volume) |
| `documents.upload.max-size` | `20MB` | Keep `spring.servlet.multipart.*` and Nginx `client_max_body_size` (25m) above it |
| `documents.outbox.poll-interval` / `cleanup-cron` | `500ms` / `0 30 3 * * *` | Outbox publisher |

One replica only while storage is a local volume (README §5 "File storage").

## Tests

`../../mvnw verify` (Testcontainers PostgreSQL + Kafka). The tests play the Identity & Access
Service (test-signed tokens) and the Ingestion Worker (results sent to Kafka).
