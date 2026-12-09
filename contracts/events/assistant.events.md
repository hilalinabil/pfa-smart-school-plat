# `assistant.events` (producer: assistant-service, key: conversationId)

Consumers (later phases): Reporting (assistant usage, unanswered-question rate), Audit.

Events carry **no question or answer text**: conversations are private to their owner. Consumers
that need content must not get it from here.

## `AssistantQuestionAnswered` v1

A question was answered (or answered "not found") and stored with its sources (README §7.2 step 9).
Not published when the AI Service fails: nothing is stored then.

| Field | Type | Notes |
|---|---|---|
| `conversationId` | UUID | Also the message key. |
| `questionMessageId`, `answerMessageId` | UUID | Messages in assistant_db. |
| `userId` | UUID | Owner of the conversation (who asked). |
| `answerStatus` | `ANSWERED` \| `NO_CONTEXT` | `NO_CONTEXT` = the user's documents do not contain the answer (useful to find missing documents). |
| `model` | string | Chat model that wrote the answer, e.g. `llama3.2`. |
| `latencyMs` | integer | Time the AI Service took. |
| `citationCount` | integer | Sources cited by the answer. |
| `citedDocumentIds` | array of UUID | Distinct documents cited, in citation order. |
| `answeredAt` | ISO-8601 instant | |

```json
{
  "eventId": "5e1c…", "eventType": "AssistantQuestionAnswered", "eventVersion": 1,
  "occurredAt": "2026-12-09T10:00:02Z", "producer": "assistant-service", "correlationId": "c0ffee…",
  "payload": {
    "conversationId": "3f1e…", "questionMessageId": "9c…", "answerMessageId": "0d…",
    "userId": "8f2c…", "answerStatus": "ANSWERED", "model": "llama3.2", "latencyMs": 2140,
    "citationCount": 1, "citedDocumentIds": ["7a…"], "answeredAt": "2026-12-09T10:00:02Z"
  }
}
```
