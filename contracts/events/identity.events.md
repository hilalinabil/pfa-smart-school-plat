# `identity.events` (producer: identity-service)

Consumers: user-service (account status copy), notification-service (in-app notifications),
audit-service (audit log); later Request, Reporting.
Key: `userId` for account and assignment events, `roleId` for role events.

All events are version 1.

## Account events

| Event | Payload | When |
|---|---|---|
| `AccountCreated` | `userId`, `email`, `status` (`PENDING_ACTIVATION`) | Account created from `UserRegistered`. |
| `AccountActivated` | `userId`, `activatedAt` | The user set their first password. |
| `AccountDeactivated` | `userId`, `deactivatedBy`, `deactivatedAt` | Sign-in blocked, refresh tokens revoked (README §7.4 step 5). |
| `AccountReactivated` | `userId`, `status` (`ACTIVE`, or `PENDING_ACTIVATION` if no password was ever set), `reactivatedBy` | |
| `PasswordChanged` | `userId`, `method` (`CHANGE`: signed in with the current password; `RESET`: emailed link), `changedAt` | Every session was signed out. No password data. (Phase 7) |

## Role assignment events

| Event | Payload |
|---|---|
| `RoleAssigned` | `userId`, `assignmentId`, `roleId`, `roleName`, `scope` (`{ type: "department", value }` or `null`), `assignedBy` (the administrator; for initial roles the one who registered the user, `null` for the bootstrap), `initial` (boolean, since Phase 7: `true` for the roles requested in `UserRegistered`; absent = `false`) |
| `RoleRevoked` | `userId`, `assignmentId`, `roleId`, `roleName`, `scope`, `revokedBy` |

## Role events (key: roleId)

| Event | Payload |
|---|---|
| `RoleCreated` | `roleId`, `name`, `permissions` (sorted), `createdBy` |
| `RolePermissionsChanged` | `roleId`, `name`, `permissions` (after), `added`, `removed`, `changedBy` (README §7.5) |
| `RoleDeleted` | `roleId`, `name`, `deletedBy` |

Permission changes reach users in their next access token (at most one access-token lifetime,
15 minutes by default). Consumers never need role names for authorization.
