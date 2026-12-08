# `notification.commands` (key: recipient userId)

Commands for the Notification Service (Phase 7). Producers: identity-service.

## `NotificationRequested` v1

| Field | Type | Notes |
|---|---|---|
| `recipientUserId` | UUID | |
| `recipientEmail` | string | The account may not be active yet, so the address is included. |
| `channel` | `EMAIL` | |
| `template` | string | See below. |
| `parameters` | object of string | Template-specific. |

| Template | Parameters |
|---|---|
| `account-activation` | `activationLink` (contains a one-time secret: never log or store it in clear), `expiresAt` |

Until the Notification Service exists, identity-service writes the activation link to its log
in the `dev` profile (`identity.activation.log-link`).
