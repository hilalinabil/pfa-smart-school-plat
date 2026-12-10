# Phase 7: Notifications, audit and event reliability

Phase 7 adds the two services that only listen to events, and makes the handling of failed
events the same across the platform:

- the **Notification Service** sends emails (account activation, and a new "forgot password"
  flow) and keeps each user's in-app notifications;
- the **Audit Service** records every domain event in a log that cannot be changed, and lets
  authorized people search it;
- every consumer **retries, then parks** what it cannot process on a dead-letter topic, and a
  tool **replays** it once the cause is fixed.

Related: [notification-service](../services/notification-service/README.md),
[audit-service](../services/audit-service/README.md), contracts
[notification-service.yaml](../contracts/openapi/notification-service.yaml),
[audit-service.yaml](../contracts/openapi/audit-service.yaml),
[identity-service.yaml](../contracts/openapi/identity-service.yaml) (password reset),
[notification.commands](../contracts/events/notification.commands.md),
[events README](../contracts/events/README.md) (failure rules).

## 1. Summary

| Part | Result |
|---|---|
| Notification Service (Spring Boot, 8085, `notification_db`) | Emails from `notification.commands` through SMTP (text + HTML, French). In-app notifications from domain events, with read state and per-category preferences. |
| Forgotten password (identity-service) | `POST /api/v1/auth/password-reset/request` and `/confirm`: one-time link by email, valid 30 minutes; the answer never reveals whether an account exists; every session is signed out. |
| Audit Service (Spring Boot, 8086, `audit_db`) | Append-only log of the events of 5 topics: who (actor), on what (subject), which department, when. Search limited by `audit:read:all` / `audit:read:department`. |
| Reliability | Same rule in every consumer: retries with back-off, then `<topic>.<group>.dlt`; `scripts/dlt.py` lists, shows and replays. |
| Development SMTP | Mailpit (profile `mailpit`): catches every email, web UI on <http://127.0.0.1:8025>. |

## 2. Architecture

```
identity-service ──NotificationRequested──▶ notification.commands ─┐
identity-service ──AccountActivated, RoleAssigned...─▶ identity.events ─┤
document-service ──DocumentProcessingRequested──▶ document.events ──────┼─▶ notification-service ──SMTP──▶ Mailpit / mail server
ingestion-worker ──DocumentIndexed / Failed──▶ document.processing.results ┘        │
                                                                                     └─▶ notification_db (in-app, preferences, deliveries)
identity.events, user.events, document.events,
request.events, assistant.events ─────────────────────────────▶ audit-service ──▶ audit_db (append-only)

Angular ─▶ Nginx ─▶ Gateway ─▶ /api/v1/notifications/** (own notifications), /api/v1/audit/** (search)
```

Both services only consume: they publish nothing, own no data of other services, and work on
copies of what the events tell them. Neither is called synchronously by another service, so if
one is down, nothing else is affected: its events wait in Kafka.

## 3. Notification Service

**Emails** are commands: identity-service asks for one with `NotificationRequested` (template +
parameters) and the Notification Service sends it. Templates are files
(`src/main/resources/mail/<template>.subject|.txt|.html`) with `{{parameter}}` placeholders,
escaped in the HTML part; dates (`...At` parameters) are written in French in `MAIL_TIME_ZONE`.

| Template | Sent when | Parameters |
|---|---|---|
| `account-activation` | an account is created (README §7.4) | `activationLink`, `expiresAt` |
| `password-reset` | a password reset is requested | `resetLink`, `expiresAt` |

The links hold one-time secrets. They are never logged and never stored: the delivery record
keeps only the template, the address and the time.

**In-app notifications** are derived from domain events (texts in French):

| Event | Notification (category) |
|---|---|
| `AccountActivated` | "Bienvenue sur la plateforme" (ACCOUNT) |
| `RoleAssigned` (not `initial`) / `RoleRevoked` | "Nouveau rôle : …" / "Rôle retiré : …" (ACCOUNT) |
| `DocumentProcessingRequested`, then `DocumentIndexed` / `DocumentProcessingFailed` | to the person who uploaded: "Document prêt pour l'assistant" / "Échec de l'indexation" with the reason (DOCUMENT_INDEXING) |

`document.processing.results` does not say who uploaded, so the service remembers it from
`DocumentProcessingRequested` (table `indexing_request`, deleted once notified). Roles given at
registration are not notified: identity-service now marks them `initial: true` on `RoleAssigned`
(an optional field, compatible with the contract rules).

Users read their own notifications (`/api/v1/notifications`: list, unread count, mark read,
mark all read) and can switch a category off (`/preferences`). Account emails cannot be switched
off. Notifications older than 180 days are deleted nightly.

**First start:** the consumer group starts at the end of the topics (`latest`): sending old
activation links to people when the service is first deployed would be wrong. Afterwards, Kafka
offsets cover any downtime.

## 4. Forgotten password

1. `POST /api/v1/auth/password-reset/request {email}` always answers **202**, whether the account
   exists or not, so the endpoint cannot be used to find out who has an account.
2. Only an ACTIVE account gets a link, at most one per minute (more requests are ignored
   silently, so nobody can flood a mailbox); Nginx also rate-limits the endpoint like sign-in.
3. The token is random (256 bits), stored as a SHA-256 hash in the same table as activation
   links with `purpose = PASSWORD_RESET` (Flyway V4), and expires after 30 minutes. A new link
   replaces the previous one. An activation token cannot reset a password, and the reverse.
4. `POST /api/v1/auth/password-reset/confirm {token, newPassword}` sets the password, revokes every
   refresh token (all sessions signed out), clears a sign-in lockout, and publishes
   `PasswordChanged {method: RESET}`. Changing the password while signed in now publishes
   `PasswordChanged {method: CHANGE}` too, so both are audited.

## 5. Audit Service

Every event of `identity.events`, `user.events`, `document.events`, `request.events` and
`assistant.events` becomes one row of `audit_log`:

| Column | From |
|---|---|
| `actor_id` | the payload's `registeredBy`, `assignedBy`, `uploadedBy`, `deletedBy`, … (first present); the user for `AccountActivated` and `AssistantQuestionAnswered`; null for system actions |
| `subject_type`, `subject_id` | the topic and the message key (USER, ROLE, DOCUMENT, REQUEST, CONVERSATION) |
| `department_code` | `departmentCode` or the department scope of a role assignment |
| `details` | the payload (JSONB) without fields that look like secrets (`token`, `password`, `*Link`, `parameters`, …) |

- **Not audited:** `notification.commands` (one-time secrets) and `document.processing.results`
  (system work, visible in the document status). Assistant events carry no question or answer
  text, so the log holds none either.
- **Cannot be changed:** a database trigger refuses `UPDATE`, `DELETE` and `TRUNCATE` on
  `audit_log`, for every database user. The application maps it as immutable too.
- **Idempotent:** `event_id` is unique; a redelivered event is skipped.
- **History:** the consumer group starts at the beginning of the topics (`earliest`), so the log
  also covers what Kafka still retains from before the service was deployed.
- **Search:** `GET /api/v1/audit/events?actorId&subjectId&eventType&departmentCode&from&to`,
  newest first. `audit:read:all` sees everything; `audit:read:department` sees only entries of the
  departments in the token (`scopes.department`), and entries without a department are not
  visible to it. The scope is part of the database query, not a filter applied afterwards.

## 6. Failed events: retry, dead-letter, replay

Every consumer of the platform follows one rule (contracts/events/README.md):

| Situation | What happens |
|---|---|
| Temporary failure (database, SMTP, network) | Retried with exponential back-off: 5 attempts from 1 s (~15 s). The Notification Service uses 6 attempts from 2 s (~1 min), so a short SMTP outage costs no email. |
| Still failing after the retries | The message goes to `<topic>.<consumer-group>.dlt`, with the reason in its headers; the partition keeps moving. |
| Cannot ever succeed (malformed JSON, missing field, unknown template) | Straight to the dead-letter topic, no retry. |
| Delivered twice (at-least-once) | Skipped: the event ID is already recorded in the consumer's database. |

`scripts/dlt.py` (runs inside the ingestion-worker container, nothing to install):

```bash
scripts/dlt.py                       # every dead-letter topic: total, replayed, pending
scripts/dlt.py show TOPIC            # pending messages: event type and ID, reason (--full: whole value)
scripts/dlt.py replay TOPIC          # re-publish them to the original topic (--dry-run first if unsure)
```

The replay position is kept by the consumer group `dlt-replay` and committed only after the
messages were re-published, so each message is replayed once. Replaying is safe because of the
idempotent consumers: a message already processed is skipped, and one that still fails is parked
again.

## 7. Running and trying it

`COMPOSE_PROFILES=ollama,mailpit` in `.env` starts Mailpit. Read the emails on
<http://127.0.0.1:8025>; they are kept on the `mailpit-data` volume. For real emails, remove
`mailpit` from `COMPOSE_PROFILES` and set `SMTP_HOST`, `SMTP_PORT=587`, `SMTP_AUTH=true`,
`SMTP_STARTTLS=true`, `SMTP_USERNAME`, `SMTP_PASSWORD` and `MAIL_FROM` in `.env`: no code changes.
Example requests: README §10 "First sign-in".

## 8. Tests and results

| Test | Result |
|---|---|
| notification-service (Testcontainers PostgreSQL + Kafka, recording mail sender) | 13 passed: email with link and French date, link never stored, redelivery = one email, SMTP failing twice then succeeding, unknown template to the dead-letter topic without retry, in-app notifications per event, ownership (404), preferences, initial roles not notified, malformed events skipped, retention, HTML escaping |
| audit-service | 6 passed: actor / subject / department, secrets removed, idempotency, UPDATE / DELETE / TRUNCATE refused by the database, department scope and filters, 401 / 403 / 400, malformed messages |
| identity-service | 27 passed (7 new: reset flow, same answer for unknown / pending / active, throttling, link replaced, expired link, reset vs activation tokens, lockout cleared, `PasswordChanged`) |
| Whole repository `./mvnw verify` | 128 tests across all modules, 0 failures |
| Regression on the same deployment | `scripts/e2e-rag.py` (Phase 5) 33/33, `scripts/e2e-assistant.py` (Phase 6, outage step skipped) 25/25 |
| `scripts/e2e-phase7.py` (whole stack, Mailpit) | **33/33**, including an SMTP outage of ~10 s absorbed by retries, and one of over a minute: parked on the dead-letter topic, replayed with `scripts/dlt.py`, then delivered |

Found and fixed during the live check:

- the API Gateway rejected the new public endpoints (401): they were missing from its list of
  paths that need no token;
- a new user got a "new role" notification for the role given at registration: `RoleAssigned`
  carries the registering administrator as `assignedBy`, so the event now says `initial: true`;
- Mailpit lost its emails on restart (temporary database): it now uses a volume.

A replay of an already-delivered command was checked by hand: no second email.

## 9. Known limitations and next steps

- **Email delivery is at-least-once.** If the service stops after the SMTP server accepted an
  email but before its database commit, the email is sent again on restart. Rare, and harmless for
  these templates (a second, identical link).
- **The audit log is protected by a trigger, not by separate database users.** The service's own
  user owns the table (it runs Flyway), so a database administrator could still drop the trigger.
  Production: run migrations with a separate owner and grant the service only `INSERT` and
  `SELECT`, and archive the log off the database.
- **Department audit readers** only see events that carry a department (role assignments,
  profiles, documents with a department). Events without one need `audit:read:all`.
- **Request events** (Phase 8) will be audited as soon as request-service publishes them; their
  notifications ("your request was processed", "a request was assigned to you") come with Phase 8.
- The web screens (bell with unread count, audit search) come with the Angular application
  (Phase 9).
