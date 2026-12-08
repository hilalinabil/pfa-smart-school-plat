# identity-service: Identity & Access Service

Answers *"who is this and what may they do?"* (README §5, §8). Port **8081**, database
`identity_db`, publishes `identity.events` and `notification.commands`, consumes `user.events`.

## Responsibilities

- Accounts (ID = user ID from user-service), credentials (BCrypt), activation links.
- Sign-in, token refresh with rotation and reuse detection, sign-out, password change.
- Temporary lock after 5 failed sign-ins in a row: 1 min, doubling per further failure, max 30 min
  (`identity.login-lockout.*`). A locked account gets the same 401 as a wrong password.
- Nightly cleanup of refresh tokens and activation links dead for more than 7 days
  (`identity.token-cleanup.cron`).
- Access tokens: RS256 JWT with `sub`, `email`, `roles` (display only), `perms`, `scopes`
  (README §8.1). Signing key stored in `identity_db`, shared by all replicas.
- JWKS endpoint for every other service and the gateway.
- Permission catalogue (seeded), dynamic roles, role assignments with department scope.
- Safeguard: no change may leave zero active accounts with `role:manage` or `account:manage`.

## API

| Method and path | Permission | Description |
|---|---|---|
| `POST /api/v1/auth/login` | public | `{email, password}` → access + refresh token |
| `POST /api/v1/auth/refresh` | public | `{refreshToken}` → new pair; the old refresh token stops working |
| `POST /api/v1/auth/logout` | public | `{refreshToken}` → ends that session |
| `POST /api/v1/auth/activate` | public | `{token, password}` → first password; account becomes ACTIVE |
| `GET /api/v1/auth/me` | signed in | Current account, roles, permissions, scopes (fresh from the database) |
| `POST /api/v1/auth/password` | signed in | `{currentPassword, newPassword}`; signs out every session |
| `GET /api/v1/access/permissions` | `role:read` | Permission catalogue |
| `GET /api/v1/access/roles`, `GET …/roles/{id}` | `role:read` | Roles with their permissions |
| `POST /api/v1/access/roles` | `role:manage` | `{name, description, permissions[]}` |
| `PUT /api/v1/access/roles/{id}` | `role:manage` | Rename / replace permissions |
| `DELETE /api/v1/access/roles/{id}` | `role:manage` | Only when nobody holds the role |
| `GET /api/v1/access/accounts/{userId}` | `account:manage` or `role:assign` | Status and role assignments |
| `POST /api/v1/access/accounts/{userId}/roles` | `role:assign` | `{roleId, departmentScope?}` |
| `DELETE /api/v1/access/accounts/{userId}/roles/{assignmentId}` | `role:assign` | Revoke an assignment |
| `POST /api/v1/access/accounts/{userId}/deactivate` | `account:manage` | Block sign-in, revoke sessions |
| `POST /api/v1/access/accounts/{userId}/reactivate` | `account:manage` | |
| `POST /api/v1/access/accounts/{userId}/activation-link` | `account:manage` | New activation link (pending accounts) |
| `GET /.well-known/jwks.json` | internal only | Public signing keys (not routed by the gateway) |

Passwords: 10 to 128 characters. Errors use the platform format
`{timestamp, status, error, message, path, requestId, fieldErrors?}`.

## Seeded roles (editable)

| Role | ID |
|---|---|
| Étudiant | `a0000000-0000-4000-8000-000000000001` |
| Agent administratif | `a0000000-0000-4000-8000-000000000002` |
| Responsable pédagogique | `a0000000-0000-4000-8000-000000000003` |
| Administrateur | `a0000000-0000-4000-8000-000000000004` |

## Build and test

```bash
./mvnw verify      # needs Docker: integration tests use PostgreSQL and Kafka containers
```
