# `identity.events` (producer: identity-service)

Consumers: user-service (account status copy); later Request, Notification, Audit, Reporting.
Key: `userId` for account and assignment events, `roleId` for role events.

All events are version 1.

## Account events

| Event | Payload | When |
|---|---|---|
| `AccountCreated` | `userId`, `email`, `status` (`PENDING_ACTIVATION`) | Account created from `UserRegistered`. |
| `AccountActivated` | `userId`, `activatedAt` | The user set their first password. |
| `AccountDeactivated` | `userId`, `deactivatedBy`, `deactivatedAt` | Sign-in blocked, refresh tokens revoked (README §7.4 step 5). |
| `AccountReactivated` | `userId`, `status` (`ACTIVE`, or `PENDING_ACTIVATION` if no password was ever set), `reactivatedBy` | |

## Role assignment events

| Event | Payload |
|---|---|
| `RoleAssigned` | `userId`, `assignmentId`, `roleId`, `roleName`, `scope` (`{ type: "department", value }` or `null`), `assignedBy` (`null` when assigned from `UserRegistered` by the bootstrap) |
| `RoleRevoked` | `userId`, `assignmentId`, `roleId`, `roleName`, `scope`, `revokedBy` |

## Role events (key: roleId)

| Event | Payload |
|---|---|
| `RoleCreated` | `roleId`, `name`, `permissions` (sorted), `createdBy` |
| `RolePermissionsChanged` | `roleId`, `name`, `permissions` (after), `added`, `removed`, `changedBy` (README §7.5) |
| `RoleDeleted` | `roleId`, `name`, `deletedBy` |

Permission changes reach users in their next access token (at most one access-token lifetime,
15 minutes by default). Consumers never need role names for authorization.
