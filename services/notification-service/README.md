# notification-service

Spring Boot 4, port 8085, database `notification_db`. Turns events into messages for people
(README §4.5): emails asked for on `notification.commands`, and in-app notifications derived from
domain events. Consumes only; publishes nothing. Design and results:
[docs/phase-7-notifications-audit.md](../../docs/phase-7-notifications-audit.md).

## Consumed

| Topic | Events used | Effect |
|---|---|---|
| `notification.commands` | `NotificationRequested` (channel `EMAIL`) | Renders the template, sends it by SMTP, records the delivery (never the parameters) |
| `identity.events` | `AccountActivated`, `RoleAssigned` (not `initial`), `RoleRevoked` | In-app notification (ACCOUNT) |
| `document.events` | `DocumentProcessingRequested` | Remembers who asked for the indexing |
| `document.processing.results` | `DocumentIndexed`, `DocumentProcessingFailed` | In-app notification to that person (DOCUMENT_INDEXING) |

Other event types are ignored. Every event is processed once (`processed_event`, same
transaction). Failures: 6 attempts from 2 s, doubling (~1 min), then
`<topic>.notification-service.dlt`; malformed messages, unknown templates and missing parameters
go there at once. Replay: `scripts/dlt.py`.

## API (`/api/v1/notifications`, any signed-in user, own data only)

| Method and path | |
|---|---|
| `GET /api/v1/notifications?unreadOnly&page&size` | Newest first |
| `GET /api/v1/notifications/unread-count` | `{unread}` |
| `POST /api/v1/notifications/{id}/read` | Mark read (404 if not the caller's) |
| `POST /api/v1/notifications/read-all` | `{updated}` |
| `GET` / `PUT /api/v1/notifications/preferences` | Categories `ACCOUNT`, `DOCUMENT_INDEXING`, on by default |

Contract: [notification-service.yaml](../../contracts/openapi/notification-service.yaml).

## Email templates

`src/main/resources/mail/<template>.subject`, `.txt`, `.html` with `{{parameter}}`
placeholders (HTML-escaped in the HTML part). Parameters ending in `At` holding an ISO instant are
written as a French date in `MAIL_TIME_ZONE`. Templates: `account-activation`, `password-reset`.
A new template is a new set of three files plus a line in
[notification.commands.md](../../contracts/events/notification.commands.md).

## Configuration

`infrastructure/config-repo/notification-service.yml`; from `.env`: `NOTIFICATION_DB_*`,
`SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`,
`MAIL_FROM`, `MAIL_TIME_ZONE`. Development: Mailpit (profile `mailpit`, UI
<http://127.0.0.1:8025>). Notifications are kept 180 days.

Metrics: `notification_emails_total{template,outcome=sent|smtp_error}`,
`notification_in_app_total{category,outcome=created|muted}`.

## Tests

```bash
./mvnw -pl services/notification-service verify     # Docker needed (Testcontainers)
```
