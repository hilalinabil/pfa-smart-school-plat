# user-service: User Profile Service

Answers *"who is this person in the university?"* (README §5). Port **8088**, database
`user_db`, publishes `user.events`, consumes `identity.events`.

## Responsibilities

- Registration of users by administrators: generates the user ID and publishes
  `UserRegistered` with the requested initial roles (README §7.4). There is no
  self-registration.
- User directory (search by name, email or student number; filter by type and department).
- Profiles: administrators edit everything except the email; users edit their own phone number.
- Organisation reference data: departments and programmes (seeded by migrations). Department
  codes are also the scope values of role assignments.
- Local copy of the account status, updated from `identity.events`.
- Bootstrap: registers the first administrator from `BOOTSTRAP_ADMIN_EMAIL` at startup.

Tokens are verified locally with the identity-service JWKS (cached); this service never calls
identity-service per request.

## API

| Method and path | Permission | Description |
|---|---|---|
| `POST /api/v1/users` | `user:create` | Register a user (+ `initialRoles: [{roleId, departmentScope?}]`) |
| `GET /api/v1/users?q=&type=&department=&page=&size=` | `user:read:all` | Search the directory (size ≤ 100) |
| `GET /api/v1/users/{id}` | `user:read:all`, or `user:read:own` for one's own ID | Profile |
| `PUT /api/v1/users/{id}` | `user:update:all` | Replace editable attributes (not the email) |
| `GET /api/v1/users/me` | `user:read:own` | Own profile |
| `PATCH /api/v1/users/me` | `user:update:own` | `{phone}` |
| `GET /api/v1/users/departments` | signed in | Departments with their programmes |

Rules: a student belongs to a programme (the department is derived from it); teachers and
staff have no programme or student number; emails and student numbers are unique.

## Build and test

```bash
./mvnw verify      # needs Docker: integration tests use PostgreSQL and Kafka containers
```
