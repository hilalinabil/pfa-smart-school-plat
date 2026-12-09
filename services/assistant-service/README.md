# assistant-service

Spring Boot 4, port 8084, database `assistant_db`. The user's conversations with the AI
assistant (README §4.3, §7.2): conversations, chat messages and the sources each answer cited.
Answers come from the internal AI Service ([ai-service](../ai-service/README.md)); this service
never reads documents itself.

## What it does

1.  Checks the token (RS256, identity-service JWKS) and `assistant:use`.
2.  Loads the conversation **by ID and owner** (token `sub`): someone else's conversation is 404.
3.  Calls `POST /internal/v1/answers` on the AI Service with the **user's own token**, the question,
    the last 10 messages and optional category filters. The AI Service derives the user's access
    rights from that token: an answer can only use documents the user may read.
4.  In **one transaction**: stores the question, the answer (status, model, latency) and its
    citations, and writes `AssistantQuestionAnswered` to the outbox (published on
    `assistant.events`).

No database connection is held while the model writes (read transaction, AI call, write
transaction). Two questions sent at the same time in one conversation are stored one after the
other (optimistic locking, retried).

| Situation | Answer to the user | Stored |
|---|---|---|
| Answer found in the user's documents | 201, `answerStatus: ANSWERED`, text with `[n]`, citations | yes |
| Not in the user's documents | 201, `NO_CONTEXT`, fixed "not found" sentence, no citations | yes |
| AI Service, embedding runtime or model down | 503 "temporarily unavailable" | no |
| No answer within `AI_SERVICE_TIMEOUT` (or the AI Service's LLM timeout) | 504 "took too long" | no |
| Unexpected AI Service response | 502 | no |
| Conversation full (200 messages) | 409 "start a new conversation" (AI not called) | no |

**Timeout chain:** `LLM_TIMEOUT_SECONDS` (90s, AI Service) < `AI_SERVICE_TIMEOUT` (100s) < gateway
assistant route (110s) < Nginx `/api/v1/assistant/` (120s): the innermost layer always answers
first, with a clear message.

**Retention:** every night (03:15) conversations without activity for `ASSISTANT_RETENTION_DAYS`
are deleted with their messages and citations.

## API (`/api/v1/assistant`, through the gateway)

Contract: [contracts/openapi/assistant-service.yaml](../../contracts/openapi/assistant-service.yaml).
Event: [contracts/events/assistant.events.md](../../contracts/events/assistant.events.md).

| Method and path | What |
|---|---|
| `POST /conversations` | Start a conversation (title optional: the first question becomes it) |
| `GET /conversations?page&size` | Own conversations, most recently active first |
| `GET /conversations/{id}` | Messages in order, with cited sources |
| `PATCH /conversations/{id}` | Rename |
| `DELETE /conversations/{id}` | Delete with messages and sources |
| `POST /conversations/{id}/messages` | Ask: `{question, categoryCodes?}` → stored question and answer |

## Schema (`assistant_db`, Flyway `V1__assistant_schema.sql`)

`conversation` (owner, title, message count, `version` for optimistic locking), `chat_message`
(seq, role USER/ASSISTANT, content, answer status, model, latency), `message_citation` (copied from
the answer: document, version, title, file, page, excerpt, score; kept even if the document changes
later), `outbox_event`.

## Configuration (`infrastructure/config-repo/assistant-service.yml`)

Environment (`.env`): `ASSISTANT_DB_NAME`, `ASSISTANT_DB_USER`, `ASSISTANT_DB_PASSWORD`,
`AI_SERVICE_URL`, `AI_SERVICE_TIMEOUT`, `ASSISTANT_RETENTION_DAYS`, `JWT_ISSUER`, `JWT_JWKS_URI`,
`KAFKA_BOOTSTRAP_SERVERS`. In the config file: `assistant.conversation.history-messages` (10),
`assistant.conversation.max-messages` (200), `assistant.retention.cron`.

## Metrics (`/actuator/prometheus`)

`assistant_questions_total{outcome}` (answered, no_context, unavailable, timeout, forbidden, failed),
`assistant_ai_calls_seconds{outcome}` (time of each AI Service call), plus the Spring defaults.

## Tests

```bash
cd services/assistant-service && ./mvnw verify     # needs Docker (Testcontainers)
```

Real PostgreSQL and Kafka (Testcontainers), tokens signed by a test key, and a stub AI Service
(JDK HTTP server) that can answer, refuse, fail or be slow. Covered: ownership (404 for others),
permissions, validation, stored exchange and citations, history sent for follow-ups, category
filter forwarded, event published to Kafka without conversation text, 503/504/403/502 mapping with
nothing stored, the timeout really cutting a slow call, full conversation, retention.
End-to-end with the real model: `scripts/e2e-assistant.py`; answer quality:
`scripts/eval-assistant.py` (see [docs/phase-6-assistant.md](../../docs/phase-6-assistant.md)).
