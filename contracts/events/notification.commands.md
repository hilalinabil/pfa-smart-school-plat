# `notification.commands` (key: recipient userId)

Commands for the Notification Service (Phase 7). Producers: identity-service. Not audited (they
carry one-time secrets).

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
| `password-reset` | `resetLink` (one-time secret, same rule), `expiresAt` |

Parameters ending in `At` that hold an ISO instant are written as a French date in `MAIL_TIME_ZONE`.
Templates live in `services/notification-service/src/main/resources/mail/` (subject, text, HTML).

**Processing:** the email is sent through SMTP, then a delivery record (template, recipient, time;
never the parameters) is stored with the processed `eventId`. An SMTP failure is retried 6 times
over about a minute, then the command goes to `notification.commands.notification-service.dlt`
(replay it with `scripts/dlt.py` once the mail server is back). An unknown template, a channel
other than `EMAIL` or a missing parameter goes to the dead-letter topic at once.

In the `dev` profile identity-service also writes the links to its log
(`identity.activation.log-link`); the e2e scripts use that, and Mailpit shows the emails.
