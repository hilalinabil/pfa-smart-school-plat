# Event contracts

Kafka events exchanged between services (README §5 "Event contracts"). Services share
**these contracts, not code**: each service has its own classes matching them.

## Envelope (all topics)

Every message value is a JSON object:

| Field | Type | Description |
|---|---|---|
| `eventId` | UUID | Unique per event. Consumers deduplicate on it (idempotent consumers). |
| `eventType` | string | E.g. `UserRegistered`. Consumers ignore types they do not use. |
| `eventVersion` | integer | Version of the payload schema of this `eventType`. Currently `1`. |
| `occurredAt` | ISO-8601 instant | When the change was committed (UTC). |
| `producer` | string | Service ID of the publisher, e.g. `user-service`, `document-service`, `ingestion-worker`, `assistant-service`. |
| `correlationId` | string, nullable | `X-Request-Id` of the HTTP request that caused the event. |
| `payload` | object | Event-specific data, see the topic files. |

The message **key** is the aggregate ID (see each topic), so all events of one aggregate are
processed in order. A Kafka header `eventType` repeats the event type.

## Rules

- **Publishing:** through the producer's transactional outbox: an event exists if and only if
  the change it describes was committed. Delivery is at-least-once.
- **Consuming:** record `eventId` in the same transaction as the change (processed-event table);
  skip events already recorded.
- **Tolerant reader:** ignore unknown fields and unknown event types.
- **Evolution:** adding an optional field is compatible and keeps the version. Removing or
  renaming a field, or changing its meaning, requires a new `eventVersion`, published
  alongside the old one until every consumer has moved.
- **Failures:** a consumer retries a failing message with exponential back-off (platform default:
  5 attempts, 1 s doubling; notification-service: 6 attempts from 2 s, ~1 min, to ride out SMTP
  hiccups), then publishes it to its dead-letter topic `<topic>.<consumer-group>.dlt` so the
  partition keeps moving. Messages that can never succeed (malformed JSON, missing field) go
  there at once. `scripts/dlt.py` lists, shows and replays them; replay is safe because every
  consumer is idempotent.

## Topics

| Topic | Producer | Key | Contract |
|---|---|---|---|
| `identity.events` | identity-service | userId (account and assignment events), roleId (role events) | [identity.events.md](identity.events.md) |
| `notification.commands` | identity-service (more later) | recipient userId | [notification.commands.md](notification.commands.md) (consumer: notification-service) |
| `user.events` | user-service | userId | [user.events.md](user.events.md) |
| `document.events` | document-service | documentId | [document.events.md](document.events.md) |
| `document.processing.results` | ingestion-worker (Phase 5) | documentId | [document.processing.results.md](document.processing.results.md) |
| `assistant.events` | assistant-service (Phase 6) | conversationId | [assistant.events.md](assistant.events.md) |
| `request.events` | request-service (Phase 8) | requestId | [request.events.md](request.events.md) |

## Dead-letter topics (created by `infrastructure/kafka/create-topics.sh`)

| Topic | Consumer group |
|---|---|
| `user.events.identity-service.dlt` | identity-service |
| `identity.events.user-service.dlt` | user-service |
| `user.events.request-service.dlt`, `identity.events.request-service.dlt` | request-service |
| `document.processing.results.document-service.dlt` | document-service |
| `document.events.ingestion-worker.dlt` | ingestion-worker (header `dlt-reason`) |
| `notification.commands.notification-service.dlt`, `identity.events.notification-service.dlt`, `document.events.notification-service.dlt`, `document.processing.results.notification-service.dlt`, `request.events.notification-service.dlt` | notification-service |
| `identity.events.audit-service.dlt`, `user.events.audit-service.dlt`, `document.events.audit-service.dlt`, `request.events.audit-service.dlt`, `assistant.events.audit-service.dlt` | audit-service |
| `identity.events.reporting-service.dlt`, `user.events.reporting-service.dlt`, `document.events.reporting-service.dlt`, `document.processing.results.reporting-service.dlt`, `request.events.reporting-service.dlt`, `assistant.events.reporting-service.dlt` | reporting-service |

Spring consumers add the headers `kafka_dlt-original-topic` and `kafka_dlt-exception-message`; the
worker adds `dlt-reason`. `scripts/dlt.py show` prints the reason.
