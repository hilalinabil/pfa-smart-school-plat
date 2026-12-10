# Contracts

What services agree on (README §5, §9). Services share **these contracts, not code**: each service
has its own classes matching them. A change here comes first, then the producer and consumers.

| Folder | What |
|---|---|
| [events/](events/README.md) | Kafka topics: envelope, event types, payloads, versioning rules, dead-letter topics |
| [openapi/](openapi/README.md) | REST APIs of every implemented service (OpenAPI 3.1) |

## Coverage (what is implemented so far)

| Service | REST contract | Publishes | Consumes |
|---|---|---|---|
| identity-service | [openapi/identity-service.yaml](openapi/identity-service.yaml) | [`identity.events`](events/identity.events.md), [`notification.commands`](events/notification.commands.md) | [`user.events`](events/user.events.md) (`UserRegistered`) |
| user-service | [openapi/user-service.yaml](openapi/user-service.yaml) | [`user.events`](events/user.events.md) | [`identity.events`](events/identity.events.md) (account status) |
| document-service | [openapi/document-service.yaml](openapi/document-service.yaml) | [`document.events`](events/document.events.md) | [`document.processing.results`](events/document.processing.results.md) |
| ai-service: Ingestion Worker | none | [`document.processing.results`](events/document.processing.results.md) | [`document.events`](events/document.events.md) |
| ai-service: AI Service | [openapi/ai-service.yaml](openapi/ai-service.yaml) (internal: retrieve, answers) | none | none |
| assistant-service | [openapi/assistant-service.yaml](openapi/assistant-service.yaml) (calls ai-service answers) | [`assistant.events`](events/assistant.events.md) | none |

| notification-service | [openapi/notification-service.yaml](openapi/notification-service.yaml) | none | [`notification.commands`](events/notification.commands.md), [`identity.events`](events/identity.events.md), [`document.events`](events/document.events.md), [`document.processing.results`](events/document.processing.results.md), [`request.events`](events/request.events.md) |
| audit-service | [openapi/audit-service.yaml](openapi/audit-service.yaml) | none | `identity.events`, `user.events`, `document.events`, `request.events`, `assistant.events` |
| reporting-service | [openapi/reporting-service.yaml](openapi/reporting-service.yaml) | none | `identity.events`, `user.events`, `document.events`, `document.processing.results`, `request.events`, `assistant.events` |
| request-service | [openapi/request-service.yaml](openapi/request-service.yaml) | [`request.events`](events/request.events.md) | [`user.events`](events/user.events.md), [`identity.events`](events/identity.events.md) (local user directory) |

Phase 9 adds the Reporting contract.

## Shared rules (summary)

- Events: common envelope (`eventId`, `eventType`, `eventVersion`, `occurredAt`, `producer`,
  `correlationId`, `payload`), keyed by aggregate ID, published through a transactional outbox,
  consumed idempotently (`eventId`), failing messages to `<topic>.<consumer-group>.dlt`.
- REST: `/v1/` in the path, uniform error body, permissions from the token's `perms` claim (never
  role names), department limits from `scopes.department`.
- **Access rule for documents** (used identically by document-service and the AI Service):
  `PUBLIC` → `document:read:public` or `document:read:restricted`; `RESTRICTED` →
  `document:read:restricted` and, when the document has a department, that department in
  `scopes.department` (no department scope = not limited).
